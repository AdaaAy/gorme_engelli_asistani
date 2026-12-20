"""Audit existing YOLO detection and segmentation datasets without modifying them."""
import argparse
import hashlib
import json
import math
from collections import Counter, defaultdict
from pathlib import Path

from PIL import Image
import yaml

TARGET_COCO = [0, 1, 2, 3, 5, 7, 9, 10, 11, 14, 15, 16, 28, 56, 57, 58, 67]
TARGET_CUSTOM = ["Direk", "Yol babası", "Çöp kutusu", "Bariyer", "Trafik konisi",
                 "Elektrikli scooter", "Merdiven", "Kaldırım kenarı", "Çukur", "Açık rögar",
                 "Ağaç", "Kapı", "Durak tabelası", "Durak kabini", "Yaya geçidi"]


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def audit(config, segment=False):
    spec = yaml.safe_load(config.read_text(encoding="utf-8"))
    root = Path(spec["path"])
    names = spec["names"]
    names = dict(enumerate(names)) if isinstance(names, list) else names
    errors, image_hashes, ids = [], defaultdict(list), defaultdict(list)
    perceptual = []
    result = {"config": str(config), "class_names": names, "splits": {},
              "errors": errors, "manifest_exists": (root / "manifest.json").exists()}
    for split in ("train", "val", "test"):
        if split not in spec:
            result["splits"][split] = None
            continue
        images = root / spec[split]
        labels = images.parent.parent / "labels" / images.name
        files = sorted(images.glob("*.jpg"))
        counts, image_counts = Counter(), Counter()
        for image in files:
            ids[image.stem].append(split)
            image_hashes[sha(image)].append(str(image))
            try:
                with Image.open(image) as obj:
                    obj.load()
                    pixels = list(obj.convert('L').resize((9, 8), Image.Resampling.LANCZOS).get_flattened_data())
                    dhash = sum(int(pixels[y*9+x] > pixels[y*9+x+1]) << (y*8+x)
                                for y in range(8) for x in range(8))
                    perceptual.append((split, str(image), dhash))
            except Exception as exc:
                errors.append(f"{image}: {exc}")
            label = labels / f"{image.stem}.txt"
            if not label.exists():
                errors.append(f"Missing label: {label}")
                continue
            seen, lines = set(), set()
            for line in label.read_text().splitlines():
                try:
                    fields = line.split()
                    cls = int(fields[0])
                    values = list(map(float, fields[1:]))
                    if cls not in names or not all(math.isfinite(v) and 0 <= v <= 1 for v in values):
                        raise ValueError("class or coordinate out of range")
                    if segment:
                        if len(values) < 6 or len(values) % 2:
                            raise ValueError("polygon length")
                        xs, ys = values[::2], values[1::2]
                        area = abs(sum(xs[i]*ys[(i+1)%len(xs)] - ys[i]*xs[(i+1)%len(xs)]
                                       for i in range(len(xs)))) / 2
                        if area <= 0:
                            raise ValueError("zero polygon area")
                    else:
                        x, y, w, h = values
                        if min(w, h) <= 0 or min(x-w/2, y-h/2) < -1e-5 or max(x+w/2, y+h/2) > 1+1e-5:
                            raise ValueError("invalid box bounds")
                    if tuple(fields) in lines:
                        errors.append(f"{label}: duplicate annotation")
                    lines.add(tuple(fields))
                    counts[cls] += 1
                    seen.add(cls)
                except Exception as exc:
                    errors.append(f"{label}: {exc}")
            image_counts.update(seen)
        for label in labels.glob("*.txt"):
            if not (images / f"{label.stem}.jpg").exists():
                errors.append(f"Orphan label: {label}")
        result["splits"][split] = {"images": len(files), "labels": len(list(labels.glob("*.txt"))),
                                   "classes": {name: {"images": image_counts[i], "objects": counts[i]}
                                               for i, name in names.items()}}
    result["duplicate_images"] = [group for group in image_hashes.values() if len(group) > 1]
    result["cross_split_ids"] = {k:v for k,v in ids.items() if len(set(v)) > 1}
    result["near_duplicate_candidates"] = [
        {"first": a[1], "second": b[1], "cross_split": a[0] != b[0],
         "hamming_distance": (a[2] ^ b[2]).bit_count()}
        for i, a in enumerate(perceptual) for b in perceptual[i+1:]
        if (a[2] ^ b[2]).bit_count() <= 3
    ]
    result["target_32"] = [names[i] for i in TARGET_COCO] + TARGET_CUSTOM
    result["unmapped_custom"] = TARGET_CUSTOM
    return result


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("config", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--segment", action="store_true")
    args = parser.parse_args()
    result = audit(args.config, args.segment)
    args.output.write_text(json.dumps(result, indent=2, ensure_ascii=False), encoding="utf-8")
    print(f"Audit: {len(result['errors'])} errors, {len(result['duplicate_images'])} duplicate image groups, "
          f"{len(result['cross_split_ids'])} cross-split IDs")
