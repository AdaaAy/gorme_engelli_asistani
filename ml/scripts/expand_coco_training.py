"""Expand approved COCO train split, preserving the exact existing validation set."""
import argparse
import json
import random
import shutil
from collections import Counter
from pathlib import Path
from urllib.request import urlopen

from PIL import Image
import yaml

import prepare_coco as coco
from audit_training_data import TARGET_COCO

MAX_DOWNLOAD = 500 * 1024**2
MAX_IMAGE = 4 * 1024**2


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("original", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--additional", type=int, default=600)
    args = parser.parse_args()
    source = args.original.resolve()
    target = args.output.resolve()
    if target.exists():
        raise SystemExit("Output already exists")
    shutil.copytree(source, target, ignore=shutil.ignore_patterns("*.cache"))
    manifest = json.loads((source / "manifest.json").read_text(encoding="utf-8"))
    data, digest = coco.load_annotations(source.parent / "coco-cache", "train2017")
    selected_ids = {record["id"] for record in manifest["splits"]["train2017"]["images"]}
    candidates, annotations = coco.select_images(data, len(data["images"]) // 2, 42)
    classes = {coco.CATEGORY_IDS[i] for i in TARGET_COCO}
    by_class = {cls: [] for cls in classes}
    for image in candidates:
        if image["id"] not in selected_ids:
            for cls in {a["category_id"] for a in annotations[image["id"]]} & classes:
                by_class[cls].append(image)
    rng = random.Random(42)
    for pool in by_class.values():
        rng.shuffle(pool)
    counts = Counter(manifest["splits"]["train2017"]["boxes_per_class"])
    added, downloaded = 0, 0
    failures = []
    while added < args.additional:
        available = [cls for cls in classes if by_class[cls]]
        if not available:
            break
        cls = min(available, key=lambda c: (counts[coco.NAMES[coco.CLASS_MAP[c]]], c))
        image = by_class[cls].pop()
        idx = image["id"]
        if idx in selected_ids:
            continue
        name = f"{idx:012d}.jpg"
        path = target / "images/train2017" / name
        try:
            lines = [coco.yolo_box(a, image) for a in annotations[idx]]
            if shutil.disk_usage(target).free < 15*1024**3 or downloaded + MAX_IMAGE > MAX_DOWNLOAD:
                break
            with urlopen(f"{coco.SOURCE}/train2017/{name}", timeout=25) as response:
                payload = response.read(MAX_IMAGE + 1)
            downloaded += len(payload)
            if len(payload) > MAX_IMAGE:
                raise ValueError("image exceeds limit")
            from io import BytesIO
            with Image.open(BytesIO(payload)) as decoded:
                decoded.load()
                if decoded.size != (image["width"], image["height"]):
                    raise ValueError("source dimensions differ")
            path.write_bytes(payload)
            (target / "labels/train2017" / f"{idx:012d}.txt").write_text("\n".join(lines) + "\n")
        except Exception as exc:
            failures.append({"id": idx, "error": repr(exc)})
            if len(failures) >= 10:
                break
            continue
        selected_ids.add(idx)
        added += 1
        counts.update(coco.NAMES[coco.CLASS_MAP[a["category_id"]]] for a in annotations[idx])
        manifest["splits"]["train2017"]["images"].append({
            "id": idx, "file": name, "license": image.get("license"),
            "coco_url": image.get("coco_url"), "flickr_url": image.get("flickr_url")})
        if added % 25 == 0:
            print(f"Added {added}; downloaded {downloaded} bytes", flush=True)
    manifest["splits"]["train2017"]["boxes_per_class"] = dict(counts)
    manifest["expansion"] = {"added": added, "downloaded_bytes": downloaded, "failures": failures,
                              "source_annotation_sha256": digest, "selection": "target class inverse object count"}
    (target / "manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    config = yaml.safe_load((source / "dataset.yaml").read_text(encoding="utf-8"))
    config["path"] = target.as_posix()
    (target / "dataset.yaml").write_text(yaml.safe_dump(config), encoding="utf-8")
    print(json.dumps(manifest["expansion"]), flush=True)


if __name__ == "__main__":
    main()
