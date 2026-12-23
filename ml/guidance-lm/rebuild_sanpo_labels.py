"""Audit all SANPO masks, quarantine ambiguous frames and build a versioned dataset."""
import argparse
import collections
import hashlib
import json
import shutil
import urllib.request
from pathlib import Path

import numpy as np
from PIL import Image
from sanpo_boxes import AmbiguousInstanceError, mask_boxes, yolo_lines

POLICY = "sanpo-six-v2-exclude-zero-id-pole-tree"


def sha256(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def rebuild(source, output, reference=None):
    source, output = Path(source).resolve(), Path(output).resolve()
    if source == output or source in output.parents:
        raise ValueError("Output must be separate from the source dataset")
    original = json.loads((source / "manifest.json").read_text(encoding="utf-8"))
    output.mkdir(parents=True, exist_ok=False)
    audits, kept, excluded = [], [], []
    for split in ("train", "val", "test"):
        (output / "images" / split).mkdir(parents=True)
        (output / "labels" / split).mkdir(parents=True)
    official = output / "audit" / "official"
    official.mkdir(parents=True)
    source_metadata = {}
    for name in ("labelmap.json", "labeltype.json", "tensorflow_dataset.py"):
        url = "https://raw.githubusercontent.com/google-research-datasets/sanpo_dataset/main/sanpo_dataset/lib/" + name
        target = official / name
        target.write_bytes(urllib.request.urlopen(url, timeout=40).read())
        source_metadata[name] = {"url": url, "sha256": sha256(target)}
    labelmap = json.loads((official / "labelmap.json").read_text())
    labeltype = json.loads((official / "labeltype.json").read_text())
    assert labelmap["pole"] == 24 and labelmap["tree"] == 28
    assert labeltype["pole"] == labeltype["tree"] == "panoptic"
    annotations = {}
    hashes = {}
    counts = collections.Counter()
    for row in original["provenance"]:
        split, identifier = row["split"], row["id"]
        name = Path(identifier).name
        if not Path(name).suffix:
            name += ".png"
        image = source / "images" / split / name
        label = source / "labels" / split / (Path(name).stem + ".txt")
        image_hash = sha256(image)
        if image_hash in hashes and hashes[image_hash] != split:
            raise ValueError("Image hash crosses splits: " + name)
        hashes[image_hash] = split
        report = {"id": identifier, "split": split, "source": row["source"],
                  "image_sha256": image_hash, "old_label_sha256": sha256(label)}
        new_lines = label.read_text(encoding="utf-8").splitlines()
        if row["source"] == "SANPO-Real":
            mask_path = source / "source-masks" / (Path(name).stem + ".png")
            with Image.open(mask_path) as mask_image:
                mask = np.asarray(mask_image.convert("RGB"))
            with Image.open(image) as rgb_image:
                image_size = rgb_image.size
            if image_size != (mask.shape[1], mask.shape[0]):
                raise ValueError("Image/mask dimensions differ: " + name)
            report["mask_sha256"] = sha256(mask_path)
            key = (row["session"], row["camera"])
            if key not in annotations:
                url = row["mask_url"].split("/segmentation_masks/")[0] + "/frame_segmentation_annotation_type.json"
                target = official / (row["session"] + "-" + row["camera"] + ".json")
                target.write_bytes(urllib.request.urlopen(url, timeout=40).read())
                annotations[key] = json.loads(target.read_text())
                source_metadata[str(key)] = {"url": url, "sha256": sha256(target)}
            frame = str(int(Path(name).stem.rsplit("_", 1)[1]))
            report["annotation_type"] = annotations[key].get(frame, annotations[key].get(frame.zfill(6), "UNKNOWN"))
            try:
                boxes = mask_boxes(mask)
                regenerated = yolo_lines(mask, boxes)
                # Do not introduce unrelated changes to valid instances.
                if regenerated != new_lines:
                    raise ValueError("Unexpected valid-instance label difference: " + name)
                report["pole_instances"] = sum(b["class_id"] == 2 for b in boxes)
                report["tree_instances"] = sum(b["class_id"] == 3 for b in boxes)
                report["action"] = "retained_source_instances"
            except AmbiguousInstanceError as error:
                report["action"] = "excluded_entire_frame"
                report["reason"] = str(error)
                excluded.append({**row, "reason": "ambiguous_zero_id_pole_or_tree", "details": str(error)})
                audits.append(report)
                continue
            target = output / "source-masks" / mask_path.name
            target.parent.mkdir(exist_ok=True)
            shutil.copy2(mask_path, target)
        else:
            report["action"] = "unchanged_non_sanpo"
        shutil.copy2(image, output / "images" / split / name)
        shutil.copy2(label, output / "labels" / split / label.name)
        report["new_label_sha256"] = sha256(output / "labels" / split / label.name)
        kept.append(row)
        counts[split] += 1
        audits.append(report)
    groups = {s: {r["session"] for r in kept if r["source"] == "SANPO-Real" and r["split"] == s} for s in ("train", "val", "test")}
    assert not groups["train"] & groups["val"] and not groups["test"]
    assert all(r["split"] != "test" for r in excluded)
    manifest = {**original, "provenance": kept, "excluded": excluded,
                "label_policy": POLICY, "parent_manifest_sha256": sha256(source / "manifest.json"),
                "note": "Ambiguous zero-ID pole/tree frames excluded entirely; other labels preserved. Machine annotations and source coverage remain limitations."}
    (output / "manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    shutil.copy2(source / "base-source-manifest.json", output / "base-source-manifest.json")
    classes = original["classes"]
    (output / "dataset.yaml").write_text("path: .\ntrain: images/train\nval: images/val\ntest: images/test\nnames:\n" + "".join(f"  {i}: {json.dumps(c)}\n" for i, c in enumerate(classes)), encoding="utf-8")
    summary = {"policy": POLICY, "counts": dict(counts), "excluded_by_split": dict(collections.Counter(r["split"] for r in excluded)),
               "excluded_frames": len(excluded), "all_frames": audits, "official_sources": source_metadata,
               "sanpo_annotation_types_kept": dict(collections.Counter(r.get("annotation_type") for r in audits if r["source"] == "SANPO-Real" and r["action"] != "excluded_entire_frame")),
               "status": "deterministic label audit; not exhaustive human annotation or performance validation"}
    (output / "audit" / "label-audit.json").write_text(json.dumps(summary, indent=2), encoding="utf-8")
    (output / "audit" / "label-audit-summary.json").write_text(json.dumps({k:v for k,v in summary.items() if k not in ("all_frames", "official_sources")}, indent=2), encoding="utf-8")
    if reference:
        target = output / "reference"
        target.mkdir()
        shutil.copy2(reference, target / "previous-best.pt")
        (target / "reference.json").write_text(json.dumps({"sha256": sha256(reference), "role": "Previous model for evaluation on the same revised val split; never resume changed labels."}, indent=2), encoding="utf-8")
    (output / "README.txt").write_text("SANPO six-class label-cleaning v2.\n" + json.dumps({k:v for k,v in summary.items() if k not in ("all_frames", "official_sources")}, indent=2) + "\nSANPO data: CC BY 4.0, https://github.com/google-research-datasets/sanpo_dataset . Official code metadata: Apache-2.0. Other data source licenses remain in base-source-manifest.json.\nStart a NEW run from yolo26n.pt with the same 20 epochs / 640 / batch 8 / seed 42. Do not resume a v1 checkpoint on changed labels. Evaluate reference/previous-best.pt and new best.pt on the SAME revised val split. Original test images/labels unchanged; keep final test closed during selection.\n", encoding="utf-8")
    print(json.dumps({k:v for k,v in summary.items() if k not in ("all_frames", "official_sources")}, indent=2))
    return summary


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--reference", type=Path)
    args = parser.parse_args()
    rebuild(args.source, args.output, args.reference)
