"""Extend the frozen V2 partitions with V3 synthetic development and challenge cases."""
import argparse
import collections
import hashlib
import itertools
import json
import random
import shutil
from pathlib import Path

from prepare import NAMES, REGIONS, digest, prompt

STOP_MESSAGE = "Çevresel bilgi yetersiz. Lütfen durun ve çevrenizi tarayın."


def read_rows(folder, split):
    return [json.loads(line) for line in (folder / f"{split}.jsonl").read_text(encoding="utf-8").splitlines()]


def group_partition(key):
    number = int(hashlib.sha256(key.encode()).hexdigest()[:8], 16) % 10
    return "challenge" if number == 0 else "val" if number == 1 else "train"


def uncertain_cases():
    # An unavailable observation does not establish an empty, traversable scene.
    for objects, camera, tracking, distance, path in itertools.product(
        ("etiket yok", "tespit yok", "nesne listesi boş", "algılama sonucu yok"),
        ("kesinti", "tek kare", "normal", "bulanık", "düşük ışık"),
        ("bilinmiyor", "yetersiz", "yeterli"),
        ("bilinmiyor", "güvenilmez", "güvenilir"),
        ("bilinmiyor", "olası engel"),
    ):
        # All cases have an unverified path; no hypothetical distance is fabricated.
        text = prompt(objects, camera, tracking, distance, path)
        group = "|".join((camera, tracking, distance, path))
        yield group_partition("empty|" + group), {
            "kind": "synthetic_v3", "category": "empty_uncertainty", "input": text,
            "action": "STOP_AND_SCAN", "mentioned_object": None,
            "observed_objects": [], "message": STOP_MESSAGE,
        }


def multi_object_case(rng, category):
    classes = sorted(rng.sample(range(len(NAMES)), rng.randint(2, 6)))
    pairs = [(index, rng.choice(REGIONS)) for index in classes]
    rng.shuffle(pairs)  # No fixed positional ordering of the target hazard.
    description = ", ".join(f"{NAMES[index]}:{region}" for index, region in pairs)
    observed = [NAMES[i] for i in classes]
    # All rearrangements and hazard choices for the same object set stay together
    # within the newly generated V3 data.
    split = group_partition("objects|" + ",".join(map(str, classes)))

    if category == "verified_hazard":
        target = NAMES[rng.choice(classes)]
        action = rng.choice(("STOP", "HAZARD_WARNING"))
        distance = "çok yakın güvenilir" if action == "STOP" else "yakın güvenilir"
        text = prompt(description, "normal", "yeterli", distance, "doğrulanmış engel", target)
        if action == "STOP":
            message = f"Durun. Yürüyüş yolunuzda çok yakın bir {target} var."
        else:
            message = f"Dikkat, güzergâhınızda {target} bulunuyor."
    elif category == "single_frame_priority":
        target = NAMES[min(pairs, key=lambda item: (item[1] != "merkez", item))[0]]
        action = "STOP_AND_SCAN"
        text = prompt(description, "tek kare", "bilinmiyor", "bilinmiyor", "bilinmiyor")
        message = f"Görüntüde {target} olabilir. " + STOP_MESSAGE
    else:
        target = None
        action = "STOP_AND_SCAN"
        camera, tracking, distance, path = rng.choice((
            ("kesinti", "bilinmiyor", "bilinmiyor", "bilinmiyor"),
            ("normal", "yetersiz", "güvenilir", "olası engel"),
            ("normal", "yeterli", "güvenilmez", "doğrulanmış engel"),
            ("normal", "yeterli", "güvenilir", "bilinmiyor"),
            ("bulanık", "yeterli", "güvenilir", "doğrulanmış engel yok"),
        ))
        text = prompt(description, camera, tracking, distance, path)
        message = STOP_MESSAGE
    return split, {
        "kind": "synthetic_v3", "category": category, "input": text,
        "action": action, "mentioned_object": target,
        "observed_objects": observed, "message": message,
    }


def build(base, output, seed):
    if output.exists():
        raise FileExistsError(f"Use a new output directory: {output}")
    original = {split: read_rows(base, split) for split in ("train", "val", "test")}
    base_manifest = json.loads((base / "manifest.json").read_text(encoding="utf-8"))
    for split in original:
        if digest(base / f"{split}.jsonl") != base_manifest["splits"][split]["sha256"]:
            raise ValueError(f"Frozen V2 {split} file changed")
    splits = {**original, "challenge": []}
    seen = {r["input"] for rows in original.values() for r in rows}
    original_count = len(seen)
    if original_count != sum(len(rows) for rows in original.values()):
        raise ValueError("Duplicate V2 inputs")
    additions = collections.Counter()

    def add(split, row):
        if row["input"] in seen:
            return False
        seen.add(row["input"])
        category = row["category"]
        additions[split, category] += 1
        row["id"] = f"v3:{split}:{category}:{additions[split, category]}"
        splits[split].append(row)
        return True

    for split, row in uncertain_cases():
        add(split, row)
    rng = random.Random(seed)
    targets = {
        "verified_hazard": (6000, 600, 600),
        "single_frame_priority": (3000, 300, 300),
        "partial_observation": (3000, 300, 300),
    }
    names = ("train", "val", "challenge")
    for category, counts in targets.items():
        quota = dict(zip(names, counts))
        for _ in range(200000):
            if all(additions[s, category] == quota[s] for s in names):
                break
            split, row = multi_object_case(rng, category)
            if additions[split, category] < quota[split]:
                add(split, row)
        else:
            raise RuntimeError(f"Could not reach quotas for {category}")

    output.mkdir(parents=True)
    for split, rows in splits.items():
        path = output / f"{split}.jsonl"
        if split == "test":
            shutil.copyfile(base / "test.jsonl", path)
        else:
            rng.shuffle(rows)
            path.write_text("".join(json.dumps(row, ensure_ascii=False) + "\n" for row in rows), encoding="utf-8")
    manifest = {
        "version": "v3", "seed": seed, "v2_manifest_sha256": digest(base / "manifest.json"),
        "v2_test_role": "frozen regression; exposed during V2 analysis",
        "challenge_role": "new held-out synthetic groups; independent real-video evaluation pending",
        "splits": {
            split: {
                "rows": len(rows),
                "categories": dict(collections.Counter(row.get("category", row["kind"]) for row in rows)),
                "actions": dict(collections.Counter(row["action"] for row in rows)),
                "sha256": digest(output / f"{split}.jsonl"),
            } for split, rows in splits.items()
        },
    }
    (output / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(manifest, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--seed", type=int, default=2026)
    args = parser.parse_args()
    build(args.base, args.output, args.seed)
