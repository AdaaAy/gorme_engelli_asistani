"""Evaluate independent, manually verified ESHOT photo OCR results."""
import argparse
import csv
import hashlib
import json
import math
from collections import Counter, defaultdict
from pathlib import Path

from PIL import Image

FIELDS = ("sample_id", "image", "expected_line", "session", "split", "lighting", "view", "distance", "license")


def read_manifest(path):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream)
        if not set(FIELDS).issubset(reader.fieldnames or []):
            raise ValueError(f"Required fields: {FIELDS}")
        rows = list(reader)
    ids, hashes, sessions = {}, {}, defaultdict(set)
    for row in rows:
        key = row["sample_id"]
        if not key or key in ids:
            raise ValueError(f"Duplicate or empty sample ID: {key}")
        line = row["expected_line"]
        if not line.isascii() or not line.isdecimal() or not 1 <= len(line) <= 4:
            raise ValueError(f"Invalid manually verified line: {key}")
        if not row["session"] or not row["license"] or row["split"] not in {"train", "val", "test"}:
            raise ValueError(f"Missing provenance or split: {key}")
        image = path.parent / row["image"]
        with Image.open(image) as decoded:
            decoded.load()
        digest = hashlib.sha256(image.read_bytes()).hexdigest()
        if digest in hashes:
            raise ValueError(f"Duplicate image: {key} and {hashes[digest]}")
        hashes[digest] = key
        sessions[row["session"]].add(row["split"])
        ids[key] = row
    if any(len(splits) > 1 for splits in sessions.values()):
        raise ValueError("Session leakage across splits")
    return ids


def evaluate(manifest, paths, split):
    samples = {key: row for key, row in manifest.items() if row["split"] == split}
    if not samples:
        raise ValueError("No manually labeled samples in selected split")
    outcomes, timings, groups, reviewed = Counter(), [], defaultdict(Counter), set()
    event_ids = set()
    for path in paths:
        for line in path.read_text(encoding="utf-8-sig").splitlines():
            if not line.strip():
                continue
            row = json.loads(line)
            # Android generates sample_id as a UUID; sample_name is the user-entered photo code.
            key = row["sample_name"]
            event_id = row["sample_id"]
            if not event_id or event_id in event_ids:
                raise ValueError(f"Duplicate or empty exported event ID: {event_id}")
            event_ids.add(event_id)
            if key not in samples or key in reviewed:
                raise ValueError(f"Unexpected or duplicate OCR sample: {key}")
            expected = samples[key]["expected_line"]
            if str(row["expected_line"]) != expected:
                raise ValueError(f"Expected line disagreement: {key}")
            candidates = list(dict.fromkeys(map(str, row["candidates"])))
            outcome = ("NO_CANDIDATE" if not candidates else "AMBIGUOUS" if len(candidates) > 1
                       else "EXACT_MATCH" if candidates[0] == expected else "MISMATCH")
            if row.get("outcome") != outcome:
                raise ValueError(f"Outcome disagreement: {key}")
            reviewed.add(key)
            outcomes[outcome] += 1
            elapsed = float(row["photo_read_elapsed_ms"])
            if not math.isfinite(elapsed) or elapsed < 0:
                raise ValueError(f"Invalid OCR duration: {key}")
            timings.append(elapsed)
            for group in ("lighting", "view", "distance"):
                groups[f"{group}:{samples[key][group]}"][outcome] += 1
    missing = sorted(set(samples) - reviewed)
    outcomes["UNRECORDED"] = len(missing)
    return {"split": split, "expected": len(samples), "recorded": len(reviewed), "outcomes": outcomes,
            "exact_match_all_expected": outcomes["EXACT_MATCH"] / len(samples),
            "exact_match_recorded": outcomes["EXACT_MATCH"] / len(reviewed) if reviewed else None,
            "p95_ms": sorted(timings)[math.ceil(.95*len(timings))-1] if timings else None,
            "unrecorded_ids": missing, "groups": groups}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("manifest", type=Path)
    parser.add_argument("--init", action="store_true")
    parser.add_argument("--results", nargs="*", type=Path, default=[])
    parser.add_argument("--split", default="test", choices=("train", "val", "test"))
    args = parser.parse_args()
    if args.init:
        with args.manifest.open("x", encoding="utf-8", newline="") as stream:
            csv.writer(stream).writerow(FIELDS)
        return
    manifest = read_manifest(args.manifest)
    print(json.dumps(evaluate(manifest, args.results, args.split), indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
