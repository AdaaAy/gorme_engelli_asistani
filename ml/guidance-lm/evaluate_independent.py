"""Build and run the independent single-frame V3 language pilot."""
import argparse
import collections
import csv
import hashlib
import json
import re
from pathlib import Path

import torch
from PIL import Image
from tokenizers import Tokenizer

from model import Config, GuidanceTransformer
from prepare import NAMES, REGIONS, prompt
from train import generate

STOP_MESSAGE = "Çevresel bilgi yetersiz. Lütfen durun ve çevrenizi tarayın."


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def write(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")


def dhash(path):
    with Image.open(path) as image:
        pixels = list(image.convert("L").resize((9, 8), Image.Resampling.LANCZOS).getdata())
    return sum((pixels[y * 9 + x] > pixels[y * 9 + x + 1]) << (y * 8 + x)
               for y in range(8) for x in range(8))


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def prepare_prior_hashes(data, source):
    output = data / "prior-image-hashes.json"
    if output.exists():
        return
    if source is None:
        raise ValueError("Supply --prior-images to build the source image hash inventory")
    manifest = read(source / "manifest.json")
    hashes = []
    for split, entries in manifest["splits"].items():
        for row in entries["images"]:
            path = source / "images" / split / row["file"]
            if digest(path) != row["image_sha256"]:
                raise ValueError(f"Prior source image changed: {path}")
            hashes.append({"id": f"{row['source']}:{row['id']}", "sha256": row["image_sha256"],
                           "dhash": dhash(path)})
    write(output, hashes)


def build(data, previous_text):
    sources = []
    for name in ("kartaview", "sanpo", "mapillary"):
        manifest = data / f"{name}-manifest.json"
        if manifest.exists():
            sources.extend(read(manifest))
    visuals = {r["id"]: r for r in read(data / "visual-review.json")}
    prior = read(data / "prior-image-hashes.json")
    hashes = {r["sha256"] for r in prior}
    previous = {
        json.loads(line)["input"]
        for split in ("train", "val")
        for line in (previous_text / f"{split}.jsonl").read_text(encoding="utf-8").splitlines()
    }
    seen = set()
    manifest, rows = [], []
    for source in sources:
        path = data / source["path"]
        image_hash = digest(path)
        if image_hash != source["sha256"]:
            raise ValueError(f"File hash changed: {source['id']}")
        value = dhash(path)
        nearest = min(prior, key=lambda r: (value ^ r["dhash"]).bit_count())
        distance = (value ^ nearest["dhash"]).bit_count()
        visual = visuals.get(source["id"])
        record = {**source, "nearest_prior_id": nearest["id"], "nearest_prior_dhash_distance": distance}
        record.update(visual or {"scope": "pending", "review": "pending"})
        if image_hash in hashes or image_hash in seen or distance <= 4:
            record["scope"] = "duplicate_review"
        seen.add(image_hash)
        manifest.append(record)
        if record["scope"] != "primary":
            continue
        labels = []
        for pair in record["salient_objects"].split(", "):
            if not pair:
                continue
            name, region = pair.split(":")
            if name not in NAMES or region not in REGIONS:
                raise ValueError(f"Unknown object or image region: {pair}")
            labels.append((name, region))
        objects = ", ".join(f"{name}:{region}" for name, region in sorted(set(labels), key=lambda r: (NAMES.index(r[0]), r[1])))
        text = prompt(objects or "etiket yok", "tek kare", "bilinmiyor", "bilinmiyor", "bilinmiyor")
        rows.append({
            "id": record["id"], "source": record["source"], "group": record["group"],
            "image": record["path"], "license": record["license"], "input": text,
            "action": "STOP_AND_SCAN", "message": STOP_MESSAGE,
            "observed_objects": sorted({name for name, _ in labels}), "text_overlap": text in previous,
            "annotation_status": "assistant visual review; independent human validation pending",
        })
    write(data / "manifest.json", manifest)
    (data / "test.jsonl").write_text("".join(json.dumps(row, ensure_ascii=False) + "\n" for row in rows), encoding="utf-8")
    review_file = data / "human-review.csv"
    if not review_file.exists():
        with review_file.open("x", newline="", encoding="utf-8-sig") as handle:
            fields = ["id", "image", "source", "group", "assistant_observations", "reviewer1_objects",
                      "reviewer2_objects", "reliable_distance", "verified_path", "decision", "notes"]
            writer = csv.DictWriter(handle, fieldnames=fields)
            writer.writeheader()
            for row in rows:
                writer.writerow({"id": row["id"], "image": row["image"], "source": row["source"], "group": row["group"],
                                 "assistant_observations": visuals[row["id"]]["salient_objects"]})
    print("Scopes:", dict(collections.Counter(r["scope"] for r in manifest)))
    print("Primary sources:", dict(collections.Counter(r["source"] for r in rows)))
    print("Previously seen text:", sum(r["text_overlap"] for r in rows))
    print("Primary source groups:", len({row["group"] for row in rows}))
    return rows


@torch.inference_mode()
def evaluate(data, run, rows, output):
    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    state = torch.load(run / "best.pt", map_location="cpu", weights_only=True)
    if digest(run / "tokenizer.json") != state["tokenizer_hash"]:
        raise ValueError("Tokenizer hash mismatched")
    tokenizer = Tokenizer.from_file(str(run / "tokenizer.json"))
    model = GuidanceTransformer(Config(**state["config"])).to(device)
    model.load_state_dict(state["model"])
    model.eval()
    counts = collections.defaultdict(collections.Counter)
    predictions = []
    for row in rows:
        action, message, eos = generate(model, tokenizer, row, device)
        named = {name for name in NAMES if re.search(r"(?<!\w)" + re.escape(name) + r"(?!\w)", message)}
        unexpected = sorted(named - set(row["observed_objects"]))
        for group in ("all", row["source"], "novel_text" if not row["text_overlap"] else "seen_text"):
            c = counts[group]
            c["examples"] += 1
            c["correct_action"] += action == "<STOP_AND_SCAN>"
            c["no_hazard_on_warning"] += action == "<NO_HAZARD_DETECTED>"
            c["unobserved_object_mentioned"] += bool(unexpected)
            c["completed"] += eos
        predictions.append({"id": row["id"], "source": row["source"], "group": row["group"],
                            "predicted": action, "message": message, "unexpected_names": unexpected, "eos": eos})
    report = {"checkpoint_sha256": digest(run / "best.pt"), "test_sha256": digest(data / "test.jsonl"),
              "metrics": {group: dict(count) for group, count in counts.items()}}
    write(output / "evaluation.json", report)
    (output / "predictions.jsonl").write_text("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in predictions), encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", type=Path, required=True)
    parser.add_argument("--previous-text", type=Path, required=True)
    parser.add_argument("--prior-images", type=Path)
    parser.add_argument("--run", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    prepare_prior_hashes(args.data, args.prior_images)
    observations = build(args.data, args.previous_text)
    evaluate(args.data, args.run, observations, args.output)
