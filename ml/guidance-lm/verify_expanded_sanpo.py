"""Independently verify expanded labels, immutable parent splits and session isolation."""
import argparse
from collections import Counter, defaultdict
import hashlib
import json
import math
from pathlib import Path
import platform
from importlib.metadata import version

import numpy as np
from PIL import Image

from expand_sanpo import CLASSES, POLICY, strict_boxes, write_json, MAX_UNLABELED
from rebuild_sanpo_labels import sha256
from sanpo_boxes import yolo_lines


def verify(data, parent, cache):
    manifest = json.loads((data / "manifest.json").read_text())
    original = json.loads((parent / "manifest.json").read_text())
    if manifest["classes"] != CLASSES or manifest["label_policy"] != POLICY:
        raise ValueError("Unexpected dataset contract")
    if manifest["parent_manifest_sha256"] != sha256(parent / "manifest.json"):
        raise ValueError("Parent manifest changed")
    official = data / "audit/official"
    train_sessions = set((official / "train_session_ids.txt").read_text().splitlines())
    test_sessions = set((official / "test_session_ids.txt").read_text().splitlines())
    if train_sessions & test_sessions:
        raise ValueError("Official split overlap")
    parent_files = 0
    for split in ("train", "val", "test"):
        for folder in ("images", "labels"):
            for source in (parent / folder / split).iterdir():
                if source.suffix == ".cache":
                    continue
                if sha256(source) != sha256(data / folder / split / source.name):
                    raise ValueError("Parent file changed: " + str(source))
                parent_files += 1
        if split == "test":
            for folder in ("images", "labels"):
                if {p.name for p in (parent / folder / split).iterdir()} != {p.name for p in (data / folder / split).iterdir()}:
                    raise ValueError("Test file set changed")
    counts, boxes, source_counts = Counter(), defaultdict(Counter), defaultdict(Counter)
    empty_labels = Counter()
    groups = defaultdict(set)
    per_session = Counter()
    cameras = defaultdict(set)
    hashes = {}
    files = defaultdict(set)
    new_frames = 0
    for row in manifest["provenance"]:
        split = row["split"]
        name = row.get("image_file", Path(row["id"]).name)
        if not Path(name).suffix:
            name += ".png"
        image = data / "images" / split / name
        label = data / "labels" / split / (Path(name).stem + ".txt")
        if name in files[split]:
            raise ValueError("Duplicate provenance ID: " + name)
        files[split].add(name)
        with Image.open(image) as im:
            im.load()
            size = im.size
            pixel_hash = hashlib.sha256(im.convert("RGB").tobytes()).hexdigest()
        if pixel_hash in hashes and hashes[pixel_hash] != split:
            raise ValueError("Decoded image crosses splits: " + name)
        hashes[pixel_hash] = split
        lines = label.read_text().splitlines()
        if not lines:
            empty_labels[split] += 1
        for line in lines:
            fields = list(map(float, line.split()))
            if len(fields) != 5 or not all(math.isfinite(v) for v in fields):
                raise ValueError("Invalid label fields: " + name)
            c,x,y,w,h = fields
            if c != int(c) or not 0 <= c < 6 or not (w > 0 and h > 0 and x-w/2 >= -1e-7 and y-h/2 >= -1e-7 and x+w/2 <= 1+1e-7 and y+h/2 <= 1+1e-7):
                raise ValueError("Label outside image: " + name)
            boxes[split][int(c)] += 1
        counts[split] += 1
        source_counts[split][row["source"]] += 1
        if row["source"] == "SANPO-Real":
            groups[split].add(row["session"])
            if row["session"] not in train_sessions or row["session"] in test_sessions:
                raise ValueError("SANPO source test entered dataset")
        if row.get("action") == "included":
            new_frames += 1
            per_session[row["session"]] += 1
            cameras[row["session"]].add(row["camera"])
            if sha256(image) != row["image_sha256"] or sha256(label) != row["label_sha256"]:
                raise ValueError("Image/label checksum changed")
            source_mask = cache / row["mask_url"].split("/sanpo-real/")[1]
            if sha256(source_mask) != row["mask_sha256"]:
                raise ValueError("Mask checksum changed")
            with Image.open(source_mask) as im:
                mask = np.asarray(im.convert("RGB"))
            if float(np.mean(mask[:,:,0] == 0)) > MAX_UNLABELED:
                raise ValueError("Excessive unlabeled source region")
            if row["session"] in manifest["selection"]["excluded_sessions"]:
                raise ValueError("Manually excluded session included")
            if size != (mask.shape[1], mask.shape[0]):
                raise ValueError("Image/mask shape mismatch")
            if label.read_text().splitlines() != yolo_lines(mask, strict_boxes(mask)):
                raise ValueError("Regenerated labels differ")
            metadata = json.loads((official / row["session"] / (row["camera"] + "-annotation-types.json")).read_text())
            if metadata[str(row["frame"])] != "HUMAN_ANNOTATED":
                raise ValueError("New frame is not human annotated")
        if sum(counts.values()) % 250 == 0:
            print(f"verified images={sum(counts.values())} regenerated_new_labels={new_frames}", flush=True)
    if groups["train"] & groups["val"] or groups["test"]:
        raise ValueError("SANPO session leakage")
    if max(per_session.values()) > manifest["selection"]["per_session"] or any(len(v) != 1 for v in cameras.values()):
        raise ValueError("Session cap/camera policy broken")
    for split in ("train", "val", "test"):
        if files[split] != {p.name for p in (data / "images" / split).iterdir()}:
            raise ValueError("Manifest/image file set mismatch")
        if {Path(n).stem + ".txt" for n in files[split]} != {p.name for p in (data / "labels" / split).iterdir()}:
            raise ValueError("Manifest/label file set mismatch")
    for session in per_session:
        frames = sorted(r["frame"] for r in manifest["provenance"] if r.get("action") == "included" and r["session"] == session)
        if any(b-a < manifest["selection"]["min_gap_frames"] for a,b in zip(frames, frames[1:])):
            raise ValueError("Temporal spacing violated")
    source_metadata = {p.relative_to(official).as_posix():sha256(p) for p in sorted(official.rglob("*")) if p.is_file()}
    write_json(data / "audit/source-metadata.json", source_metadata)
    write_json(data / "audit/preparation-environment.json", dict(
        python=platform.python_version(), platform=platform.platform(),
        packages={name:version(name) for name in ("numpy", "Pillow", "requests")},
        scripts={name:sha256(Path(__file__).with_name(name)) for name in
                 ("expand_sanpo.py", "sanpo_boxes.py", "verify_expanded_sanpo.py", "prepare_kaggle_expanded.py")}))
    report = dict(status="passed", counts=dict(counts), sources={k:dict(v) for k,v in source_counts.items()},
                  background_images=dict(empty_labels),
                  boxes={k:{CLASSES[c]:v[c] for c in range(6)} for k,v in boxes.items()},
                  parent_files_identical=parent_files, regenerated_new_labels=new_frames,
                  sessions={k:len(v) for k,v in groups.items()},
                  official_metadata_files=len(source_metadata), source_metadata_sha256=sha256(data / "audit/source-metadata.json"),
                  limitations="Sampled visual review only; inherited v2 includes machine annotations. Session IDs do not prove geographic separation. No model/device performance validation.")
    write_json(data / "audit/verification.json", report)
    print(json.dumps(report, indent=2), flush=True)
    return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("data", "parent", "cache"):
        parser.add_argument("--" + name, required=True, type=Path)
    args = parser.parse_args()
    verify(args.data, args.parent, args.cache)
