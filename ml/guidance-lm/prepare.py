"""Produce a text-only dataset with source and simulated observations."""
import argparse
import collections
import hashlib
import json
import random
from pathlib import Path

NAMES = (
    "kişi", "bisiklet", "araba", "motosiklet", "otobüs", "kamyon",
    "trafik ışığı", "yangın musluğu", "dur levhası", "kuş", "kedi", "köpek",
    "valiz", "sandalye", "kanepe", "saksı bitkisi", "cep telefonu", "direk",
    "yol babası", "çöp kutusu", "trafik konisi", "ağaç", "yaya geçidi",
    "bariyer", "merdiven", "açık rögar",
)
EXPECTED = (
    "person", "bicycle", "car", "motorcycle", "bus", "truck",
    "traffic light", "fire hydrant", "stop sign", "bird", "cat", "dog",
    "suitcase", "chair", "couch", "potted plant", "cell phone", "pole",
    "bollard", "trash can", "traffic cone", "tree", "crosswalk",
    "barrier", "stairs", "open manhole",
)
ACTIONS = ("STOP_AND_SCAN", "STOP", "HAZARD_WARNING", "NO_HAZARD_DETECTED")
REGIONS = ("sol", "merkez", "sağ")


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def prompt(objects, camera, tracking, distance, path, hazard="bilinmiyor"):
    return (
        f"Nesneler: {objects}. Kamera: {camera}. Takip: {tracking}. "
        f"Mesafe: {distance}. Yol ilişkisi: {path}. Yol engeli: {hazard}."
    )


def real_examples(source):
    manifest = json.loads((source / "manifest.json").read_text(encoding="utf-8"))
    assert tuple(c["name"] for c in manifest["classes"]) == EXPECTED
    seen = set()
    for split, entries in manifest["splits"].items():
        for item in entries["images"]:
            image_hash = item["image_sha256"]
            if image_hash in seen:
                raise ValueError("Duplicate image across data partitions")
            seen.add(image_hash)
            label = source / "labels" / split / (Path(item["file"]).stem + ".txt")
            if digest(label) != item["label_sha256"]:
                raise ValueError(f"Label hash mismatch: {label}")
            objects = set()
            for line in label.read_text(encoding="utf-8").splitlines():
                label_id, x, y, width, height = map(float, line.split())
                if not 0 <= int(label_id) < len(NAMES) or label_id != int(label_id):
                    raise ValueError(f"Bad class: {label}")
                if not (0 <= x <= 1 and 0 <= y <= 1 and 0 < width <= 1 and 0 < height <= 1):
                    raise ValueError(f"Bad box: {label}")
                region = REGIONS[0 if x < 1/3 else 2 if x > 2/3 else 1]
                objects.add((int(label_id), region))
            # The bounding boxes describe image coordinates, not walkable space.
            description = ", ".join(f"{NAMES[i]}:{r}" for i, r in sorted(objects))
            primary = min(objects, key=lambda item: (item[1] != "merkez", item)) if objects else None
            observation = f"Görüntüde {NAMES[primary[0]]} olabilir. " if primary else ""
            yield split, {
                "id": f"{item['source']}:{item['id']}",
                "kind": "box_derived",
                "source": item["source"],
                "review": "pending",
                "input": prompt(description or "etiket yok", "tek kare", "bilinmiyor", "bilinmiyor", "bilinmiyor"),
                "action": "STOP_AND_SCAN",
                "mentioned_object": NAMES[primary[0]] if primary else None,
                "message": observation + "Çevresel bilgi yetersiz. Lütfen durun ve çevrenizi tarayın.",
            }


def simulate(rng):
    action = rng.choice(ACTIONS)
    # The scene is hypothetical; no metric distance or tracking is inferred from imagery.
    objects = sorted(rng.sample(range(len(NAMES)), rng.randint(1, 5)))
    regions = [rng.choice(REGIONS) for _ in objects]
    description = ", ".join(f"{NAMES[i]}:{r}" for i, r in zip(objects, regions))
    hazard = "bilinmiyor"
    mentioned_object = None
    if action == "STOP_AND_SCAN":
        camera, tracking, distance, path = rng.choice((
            ("kesinti", "bilinmiyor", "bilinmiyor", "bilinmiyor"),
            ("normal", "yetersiz", "bilinmiyor", "bilinmiyor"),
            ("normal", "yeterli", "bilinmiyor", "olası engel"),
            ("normal", "yeterli", "güvenilir", "bilinmiyor"),
        ))
        messages = ("Çevresel bilgi yetersiz. Lütfen durun ve çevrenizi tarayın.",
                    "Durun ve çevrenizi tarayın. Çevre bilgisi belirsiz.")
    elif action == "STOP":
        camera, tracking, distance, path = "normal", "yeterli", "çok yakın güvenilir", "doğrulanmış engel"
        hazard = mentioned_object = NAMES[rng.choice(objects)]
        messages = (f"Durun. Yürüyüş yolunuzda çok yakın bir {hazard} var.",
                    f"Lütfen hemen durun. Güzergâhınızda {hazard} bulunuyor.")
    elif action == "HAZARD_WARNING":
        camera, tracking, distance, path = "normal", "yeterli", "yakın güvenilir", "doğrulanmış engel"
        hazard = mentioned_object = NAMES[rng.choice(objects)]
        messages = (f"Yürüyüş yolunuzda {hazard} var. Dikkatli olun.",
                    f"Dikkat, güzergâhınızda {hazard} bulunuyor.")
    else:
        camera, tracking, distance, path = "normal", "yeterli", "güvenilir", "doğrulanmış engel yok"
        messages = ("Mevcut gözlemde engel tespit edilmedi.",)
    return {"kind": "synthetic", "input": prompt(description, camera, tracking, distance, path, hazard),
            "action": action, "mentioned_object": mentioned_object, "message": rng.choice(messages)}


def semantic_key(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def build(source, output, counts, seed):
    output.mkdir(parents=True, exist_ok=True)
    rng = random.Random(seed)
    splits = {s: [] for s in ("train", "val", "test")}
    # Identical observed descriptions can occur independently. Keep the evaluation
    # description in its original split and omit matching train/val descriptions.
    observed = list(real_examples(source))
    owners = {}
    for split in ("test", "val", "train"):
        for observed_split, row in observed:
            if observed_split != split:
                continue
            key = semantic_key(row["input"])
            if key not in owners:
                owners[key] = split
                splits[split].append(row)
    for split, count in zip(splits, counts):
        for index in range(count):
            for attempt in range(10000):
                row = simulate(rng)
                key = semantic_key(row["input"])
                if key not in owners:
                    break
            else:
                raise RuntimeError("Could not generate a distinct training prompt")
            owners[key] = split
            row["id"] = f"synthetic:{split}:{index}"
            splits[split].append(row)
        rng.shuffle(splits[split])
    stats = {}
    for split, rows in splits.items():
        path = output / f"{split}.jsonl"
        path.write_text("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in rows), encoding="utf-8")
        stats[split] = {"rows": len(rows), "kind": dict(collections.Counter(r["kind"] for r in rows)),
                        "actions": dict(collections.Counter(r["action"] for r in rows)), "sha256": digest(path)}
    manifest = {"seed": seed, "source_manifest_sha256": digest(source / "manifest.json"),
                "observed_input_rows": len(observed),
                "observed_distinct_rows": sum(r["kind"] == "box_derived" for rows in splits.values() for r in rows),
                "review_status": "box_derived provisional; source review and image terms pending",
                "splits": stats}
    (output / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(manifest, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--counts", type=int, nargs=3, default=[20000, 2000, 2000])
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()
    build(args.source, args.output, args.counts, args.seed)
