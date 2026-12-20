"""Build a held-out COCO test set using disjoint official val2017 source IDs."""
import argparse
import hashlib
import json
import random
import shutil
from collections import Counter
from io import BytesIO
from pathlib import Path
from urllib.request import urlopen

from PIL import Image
import yaml

import prepare_coco as coco
from audit_training_data import TARGET_COCO


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("pilot", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--count", type=int, default=150)
    parser.add_argument("--role", choices=("test","validation"), default="test")
    parser.add_argument("--exclude-source", nargs="*", type=Path, default=[])
    args = parser.parse_args()
    original = args.pilot.resolve()
    target = args.output.resolve()
    if target.exists():
        raise ValueError("Output exists")
    manifest = json.loads((original/"manifest.json").read_text(encoding="utf-8"))
    excluded = {row["id"] for split in manifest["splits"].values() for row in split["images"]}
    known_hashes = {hashlib.sha256(path.read_bytes()).hexdigest() for path in original.glob("images/*/*.jpg")}
    for dataset in args.exclude_source:
        excluded.update(int(path.stem) for path in dataset.glob("images/*/*.jpg"))
        known_hashes.update(hashlib.sha256(path.read_bytes()).hexdigest() for path in dataset.glob("images/*/*.jpg"))
    is_test=args.role=="test"
    seed=2026 if is_test else 2027
    split="test2017" if is_test else "val2017"
    source, digest = coco.load_annotations(original.parent/"coco-cache", "val2017")
    eligible, annotations = coco.select_images(source, len(source["images"])//2, seed)
    target_classes = {coco.CATEGORY_IDS[index] for index in TARGET_COCO}
    pools = {cls: [] for cls in target_classes}
    for image in eligible:
        if image["id"] not in excluded:
            for cls in {a["category_id"] for a in annotations[image["id"]]} & target_classes:
                pools[cls].append(image)
    rng = random.Random(seed)
    for pool in pools.values():
        rng.shuffle(pool)
    (target/"images"/split).mkdir(parents=True)
    (target/"labels"/split).mkdir(parents=True)
    records, failures, counts = [], [], Counter()
    if not is_test:
        for record in manifest["splits"]["val2017"]["images"]:
            shutil.copy2(original/"images/val2017"/record["file"],target/"images"/split/record["file"])
            name=Path(record["file"]).stem
            shutil.copy2(original/"labels/val2017"/f"{name}.txt",target/"labels"/split/f"{name}.txt")
            records.append(record)
        counts.update({coco.CATEGORY_IDS[i]:count for i,name in enumerate(coco.NAMES)
                       if (count:=manifest["splits"]["val2017"]["boxes_per_class"].get(name,0))})
    initial_count=len(records)
    downloaded = 0
    while len(records) < initial_count+args.count:
        available = [cls for cls in target_classes if pools[cls]]
        if not available or len(failures) >= 10 or shutil.disk_usage(target).free < 15*1024**3:
            break
        cls = min(available, key=lambda c:(counts[c],c))
        image = pools[cls].pop()
        idx = image["id"]
        if idx in excluded:
            continue
        excluded.add(idx)
        name = f"{idx:012d}.jpg"
        try:
            labels = [coco.yolo_box(a,image) for a in annotations[idx]]
            if downloaded + 4*1024**2 > 250*1024**2:
                break
            with urlopen(f"{coco.SOURCE}/val2017/{name}",timeout=25) as response:
                payload=response.read(4*1024**2+1)
            downloaded += len(payload)
            if len(payload)>4*1024**2:
                raise ValueError("Image size limit")
            with Image.open(BytesIO(payload)) as decoded:
                decoded.load()
                if decoded.size != (image["width"], image["height"]):
                    raise ValueError("Invalid source dimensions")
            image_hash=hashlib.sha256(payload).hexdigest()
            if image_hash in known_hashes:
                raise ValueError("Duplicate source image")
            known_hashes.add(image_hash)
            (target/"images"/split/name).write_bytes(payload)
            (target/"labels"/split/f"{idx:012d}.txt").write_text("\n".join(labels)+"\n")
        except Exception as exc:
            failures.append({"id":idx,"error":repr(exc)})
            continue
        counts.update(a["category_id"] for a in annotations[idx])
        records.append({"id":idx,"file":name,"license":image.get("license"),
                        "coco_url":image.get("coco_url"),"sha256":image_hash})
        if len(records)%25==0:
            print(f"{args.role} images: {len(records)}; bytes: {downloaded}",flush=True)
    config = yaml.safe_load((original/"dataset.yaml").read_text(encoding="utf-8"))
    config["path"] = target.as_posix()
    config["train"] = str(original/"images/train2017")
    config["val"] = str(original/"images/val2017") if is_test else "images/val2017"
    if is_test:
        config["test"] = "images/test2017"
    (target/"dataset.yaml").write_text(yaml.safe_dump(config),encoding="utf-8")
    report={"source":"official COCO val2017","seed":seed,"annotation_sha256":digest,"license_terms":manifest["terms"],
            "records":records,"licenses":source["licenses"],"downloaded_bytes":downloaded,"failures":failures,
            "class_counts":{coco.NAMES[coco.CLASS_MAP[c]]:counts[c] for c in coco.CATEGORY_IDS},
            "purpose":"final comparison only, never tuning" if is_test else "fixed supplemental validation for candidate selection",
            "role":args.role,"original_validation_count":initial_count}
    (target/"manifest.json").write_text(json.dumps(report,indent=2),encoding="utf-8")
    print(f"Completed {len(records)} {args.role} images",flush=True)


if __name__=="__main__":
    main()
