"""Expand the audited six-class dataset with session-disjoint, human-labelled SANPO.

Raw downloads and incremental audits are cached outside Git. Re-running the same
command resumes downloads; it never changes the parent dataset or its test set.
"""
import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import random
import shutil
import time

import numpy as np
from PIL import Image, ImageDraw
import requests

from rebuild_sanpo_labels import sha256
from sanpo_boxes import SANPO, MIN_PIXELS, AmbiguousInstanceError, mask_boxes, yolo_lines

URL = "https://storage.googleapis.com/gresearch/sanpo_dataset/v0/sanpo-real/"
OFFICIAL = "https://raw.githubusercontent.com/google-research-datasets/sanpo_dataset/main/sanpo_dataset/lib/"
POLICY = "sanpo-six-v3-human-expanded"
CLASSES = ["person", "traffic light", "pole", "tree", "crosswalk", "stairs"]
MAX_UNLABELED = 0.01


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix(path.suffix + ".part")
    temporary.write_text(json.dumps(value, indent=2), encoding="utf-8")
    temporary.replace(path)


def fetch(url, path, optional=False):
    path.parent.mkdir(parents=True, exist_ok=True)
    absent = path.with_suffix(path.suffix + ".absent")
    if optional and absent.exists():
        return None
    if not path.exists():
        for attempt in range(4):
            try:
                response = requests.get(url, timeout=(15, 90))
                if response.status_code == 404 and optional:
                    absent.write_text(url, encoding="utf-8")
                    return None
                response.raise_for_status()
                temporary = path.with_suffix(path.suffix + ".part")
                temporary.write_bytes(response.content)
                temporary.replace(path)
                break
            except requests.RequestException:
                if attempt == 3:
                    raise
                time.sleep(2 ** attempt)
    return path


def spaced_frames(frames, limit=48, min_gap=18):
    """Cover the whole session before filling gaps, deterministically."""
    frames = sorted(set(map(int, frames)))
    if not frames:
        return []
    order = [frames[round((len(frames) - 1) * n / max(limit - 1, 1))]
             for n in range(min(limit, len(frames)))]
    selected = []
    for frame in order:
        if all(abs(frame - other) >= min_gap for other in selected):
            selected.append(frame)
    return sorted(selected)


def strict_boxes(mask):
    # All six labels are panoptic. Zero-ID regions cannot define object instances.
    instance = mask[:, :, 1].astype(np.int32) * 256 + mask[:, :, 2]
    for source_id in SANPO:
        count = int(np.count_nonzero((mask[:, :, 0] == source_id) & (instance == 0)))
        if count >= MIN_PIXELS:
            raise AmbiguousInstanceError(f"class={source_id}, instance_id=0, pixels={count}")
    return mask_boxes(mask)


def inspect_session(job):
    session, cache = job
    cameras = {}
    for camera in ("camera_head", "camera_chest"):
        relative = f"{session}/{camera}/left/frame_segmentation_annotation_type.json"
        path = fetch(URL + relative, cache / relative, optional=True)
        if path:
            metadata = json.loads(path.read_text())
            human = [int(k) for k, v in metadata.items() if v == "HUMAN_ANNOTATED"]
            if human:
                cameras[camera] = human
    if not cameras:
        return None
    relative = session + "/description.json"
    description = json.loads(fetch(URL + relative, cache / relative).read_text())
    meta = description["session_video_metadata"]
    tags = []
    for key in ("environment_types", "weather_conditions", "elevation_changes", "visibility", "motion_blur", "human_traffic"):
        value = meta.get(key, [])
        tags.extend(value if isinstance(value, list) else [value])
    return dict(session=session, cameras=cameras, tags=tags, metadata=meta)


def diverse_order(sessions, seed=2026):
    """Greedy coverage of official scene tags, with seeded tie breaking."""
    remaining = list(sessions)
    random.Random(seed).shuffle(remaining)
    counts = Counter()
    result = []
    while remaining:
        best = max(range(len(remaining)), key=lambda i: sum(1 / (1 + counts[t]) for t in remaining[i]["tags"]))
        row = remaining.pop(best)
        result.append(row)
        counts.update(row["tags"])
    return result


def candidate(job):
    session, camera, frame, cache = job
    identifier = f"sanpo_{session}_{camera}_{frame:06d}"
    cached = cache / "frame-audits" / (identifier + ".json")
    if cached.exists():
        report = json.loads(cached.read_text())
        if report["action"] != "eligible" or "unlabeled_fraction" in report:
            return report
    relative = f"{session}/{camera}/left/segmentation_masks/{frame:06d}.png"
    path = fetch(URL + relative, cache / relative)
    report = dict(id=identifier, session=session, camera=camera, frame=frame,
                  source="SANPO-Real", mask_url=URL + relative, mask_sha256=sha256(path),
                  annotation_type="HUMAN_ANNOTATED", license="CC BY 4.0")
    with Image.open(path) as image:
        mask = np.asarray(image.convert("RGB"))
    report["unlabeled_fraction"] = float(np.mean(mask[:, :, 0] == 0))
    if report["unlabeled_fraction"] > MAX_UNLABELED:
        report.update(action="excluded_unlabeled_region", reason="More than 1% of source pixels are unlabeled; detector loss cannot ignore those regions")
        write_json(cached, report)
        return report
    try:
        boxes = strict_boxes(mask)
        report.update(action="eligible", boxes=boxes, labels=yolo_lines(mask, boxes),
                      size=[mask.shape[1], mask.shape[0]])
    except AmbiguousInstanceError as error:
        report.update(action="excluded_ambiguous_instance", reason=str(error))
    write_json(cached, report)
    return report


def image_candidate(job):
    row, cache = job
    relative = f"{row['session']}/{row['camera']}/left/video_frames/{row['frame']:06d}.png"
    path = fetch(URL + relative, cache / relative)
    with Image.open(path) as image:
        rgb = image.convert("RGB")
        if list(rgb.size) != row["size"]:
            raise ValueError("Mask/image size mismatch: " + row["id"])
        tiny = np.asarray(rgb.resize((16, 16)).convert("L"))
        fingerprint = np.packbits(tiny > tiny.mean()).tobytes().hex()
        return dict(row, rgb_url=URL + relative, original_image_sha256=sha256(path),
                    pixel_sha256=hashlib.sha256(rgb.tobytes()).hexdigest(), ahash=fingerprint,
                    raw_path=str(path))


def validate_parent(parent, output):
    if parent == output or parent in output.parents or output in parent.parents:
        raise ValueError("Parent/output directories must be separate")
    manifest = json.loads((parent / "manifest.json").read_text())
    if manifest["classes"] != CLASSES or manifest.get("label_policy") != "sanpo-six-v2-exclude-zero-id-pole-tree":
        raise ValueError("Expected audited six-class v2 parent")
    return manifest


def expand(args):
    parent, output, cache = args.parent.resolve(), args.output.resolve(), args.cache.resolve()
    original = validate_parent(parent, output)
    config = dict(policy=POLICY, target_train=args.train, target_val=args.val, seed=2026,
                  per_session=args.per_session, min_gap_frames=18, max_unlabeled_fraction=MAX_UNLABELED,
                  excluded_sessions=sorted(args.exclude_session), parent_sha256=sha256(parent / "manifest.json"))
    progress = output / "build-progress.json"
    if progress.exists() and json.loads(progress.read_text())["config"] != config:
        raise ValueError("Cannot resume with different selection parameters")
    output.mkdir(parents=True, exist_ok=True)
    write_json(progress, dict(config=config, stage="discovery"))
    train_path = fetch(URL + "splits/train_session_ids.txt", cache / "train_session_ids.txt")
    test_path = fetch(URL + "splits/test_session_ids.txt", cache / "test_session_ids.txt")
    train = set(train_path.read_text().splitlines())
    test = set(test_path.read_text().splitlines())
    if train & test:
        raise ValueError("Official train/test sessions overlap")
    old_groups = {s: {r["session"] for r in original["provenance"] if r["source"] == "SANPO-Real" and r["split"] == s}
                  for s in ("train", "val", "test")}
    if old_groups["train"] & old_groups["val"] or old_groups["test"]:
        raise ValueError("Parent session overlap")
    reserved = old_groups["train"] | old_groups["val"]
    # Existing validation sessions stay reserved; new sessions never cross splits.
    index = cache / "session-index.json"
    if index.exists():
        sessions = json.loads(index.read_text())
    else:
        sessions = []
        with ThreadPoolExecutor(args.workers) as pool:
            for n, row in enumerate(pool.map(inspect_session, [(s, cache) for s in sorted(train - reserved)]), 1):
                if row:
                    sessions.append(row)
                if n % 40 == 0:
                    print(f"discovery {n}/{len(train-reserved)} annotated={len(sessions)}", flush=True)
        write_json(index, sessions)
    sessions = diverse_order(sessions)
    if not sessions:
        raise ValueError("No human-annotated training sessions")
    # Every fifth new session is validation; assignment never depends on frame labels.
    for n, row in enumerate(sessions):
        row["split"] = "val" if n % 5 == 0 else "train"
    official = output / "audit" / "official"
    official.mkdir(parents=True, exist_ok=True)
    if (parent / "audit").exists():
        shutil.copytree(parent / "audit", output / "audit" / "parent-v2", dirs_exist_ok=True)
    for name in ("labelmap.json", "labeltype.json", "tensorflow_dataset.py"):
        fetch(OFFICIAL + name, official / name)
    labelmap = json.loads((official / "labelmap.json").read_text())
    labeltype = json.loads((official / "labeltype.json").read_text())
    for name, source_id in zip(("pedestrian", "traffic light", "pole", "tree", "crosswalk", "stairs"), SANPO):
        if labelmap[name] != source_id or labeltype[name] != "panoptic":
            raise ValueError("Official label mapping changed")
    for name in ("train_session_ids.txt", "test_session_ids.txt"):
        shutil.copy2(cache / name, official / name)
    kept = list(original["provenance"])
    pixel_hashes = {}
    for split in ("train", "val", "test"):
        for folder in ("images", "labels"):
            (output / folder / split).mkdir(parents=True, exist_ok=True)
            for source in (parent / folder / split).iterdir():
                if source.suffix == ".cache":
                    continue
                target = output / folder / split / source.name
                if not target.exists():
                    shutil.copy2(source, target)
                if sha256(source) != sha256(target):
                    raise ValueError("Parent file changed: " + str(source))
                if folder == "images":
                    with Image.open(source) as im:
                        fingerprint = hashlib.sha256(im.convert("RGB").tobytes()).hexdigest()
                    if fingerprint in pixel_hashes and pixel_hashes[fingerprint] != split:
                        raise ValueError("Parent pixel duplicate crosses splits")
                    pixel_hashes[fingerprint] = split
    for name in ("base-source-manifest.json", "yolo26n.pt"):
        shutil.copy2(parent / name, output / name)
    if (parent / "reference").exists():
        shutil.copytree(parent / "reference", output / "reference", dirs_exist_ok=True)
    counts = Counter(r["split"] for r in kept if r["source"] == "SANPO-Real")
    audits = []
    targets = dict(train=args.train, val=args.val)
    with ThreadPoolExecutor(args.workers) as pool:
        for session_number, session in enumerate(sessions):
            split = session["split"]
            if session["session"] in args.exclude_session:
                continue
            if counts[split] >= targets[split]:
                continue
            # One camera per session prevents paired head/chest views inflating diversity.
            cameras = sorted(session["cameras"])
            camera = cameras[session_number % len(cameras)]
            frames = spaced_frames(session["cameras"][camera])
            eligible = []
            for row in pool.map(candidate, [(session["session"], camera, f, cache) for f in frames]):
                row["split"] = split
                audits.append(row)
                if row["action"] == "eligible":
                    eligible.append(row)
            eligible = eligible[:min(args.per_session, targets[split] - counts[split])]
            recent_hashes = []
            accepted = 0
            for row in pool.map(image_candidate, [(r, cache) for r in eligible]):
                perceptual = int(row["ahash"], 16)
                if row["pixel_sha256"] in pixel_hashes or any((perceptual ^ v).bit_count() <= 4 for v in recent_hashes):
                    row["action"] = "excluded_duplicate"
                    audits.append(row)
                    continue
                recent_hashes.append(perceptual)
                pixel_hashes[row["pixel_sha256"]] = split
                destination = output / "images" / split / (row["id"] + ".jpg")
                with Image.open(row["raw_path"]) as image:
                    image.convert("RGB").save(destination, quality=95, subsampling=0)
                label = output / "labels" / split / (row["id"] + ".txt")
                label.write_text("\n".join(row["labels"]), encoding="utf-8")
                row.update(action="included", image_sha256=sha256(destination), label_sha256=sha256(label),
                           jpeg_quality=95, image_file=destination.name)
                row.pop("raw_path")
                kept.append(row)
                audits.append(row)
                counts[split] += 1
                accepted += 1
            if accepted:
                metadata_dir = official / session["session"]
                metadata_dir.mkdir(exist_ok=True)
                shutil.copy2(cache / session["session"] / "description.json", metadata_dir / "description.json")
                shutil.copy2(cache / session["session"] / camera / "left/frame_segmentation_annotation_type.json", metadata_dir / (camera + "-annotation-types.json"))
            print(f"session {session_number+1}/{len(sessions)} {split} accepted={accepted} SANPO={dict(counts)}", flush=True)
            write_json(progress, dict(config=config, stage="collecting", sanpo_counts=dict(counts), session=session_number+1))
            if all(counts[s] >= targets[s] for s in targets):
                break
    write_json(output / "audit/frame-audit.json", audits)
    if any(counts[s] < targets[s] for s in targets):
        raise ValueError("Not enough eligible human-labelled frames: " + str(dict(counts)))
    manifest = dict(classes=CLASSES, provenance=kept, label_policy=POLICY,
                    parent_manifest_sha256=config["parent_sha256"], selection=config,
                    excluded=original.get("excluded", []) + [r for r in audits if r["action"].startswith("excluded")],
                    note="Expanded human-only SANPO additions; v2 parent preserved. Programmatic audit and sampled visual review, not exhaustive human box verification.")
    write_json(output / "manifest.json", manifest)
    (output / "dataset.yaml").write_text("path: .\ntrain: images/train\nval: images/val\ntest: images/test\nnames:\n" + "".join(f"  {i}: {json.dumps(c)}\n" for i, c in enumerate(CLASSES)), encoding="utf-8")
    # Preserve a frozen validation file list for direct comparison with the v2 scores.
    frozen = ["./images/val/" + p.name for p in sorted((parent / "images/val").iterdir()) if p.suffix != ".cache"]
    (output / "frozen-v2-val.txt").write_text("\n".join(frozen) + "\n", encoding="utf-8")
    summary = dict(policy=POLICY, sanpo_counts=dict(counts), total_counts=dict(Counter(r["split"] for r in kept)),
                   new_sessions={s:len({r["session"] for r in kept if r.get("action")=="included" and r["split"]==s}) for s in targets},
                   new_annotation_types=dict(Counter(r["annotation_type"] for r in kept if r.get("action")=="included")),
                   new_cameras=dict(Counter(r["camera"] for r in kept if r.get("action")=="included")),
                   new_class_boxes=dict(Counter(b["class_id"] for r in kept if r.get("action")=="included" for b in r["boxes"])),
                   excluded=dict(Counter(r["action"] for r in audits if r["action"].startswith("excluded"))),
                   new_quality_gate=dict(max_unlabeled_fraction=MAX_UNLABELED, excluded_sessions=sorted(args.exclude_session),
                                         scope="new additions only; inherited V2 unchanged"),
                   scene_tags=dict(Counter(t for s in sessions if any(r.get("session")==s["session"] and r.get("action")=="included" for r in kept) for t in s["tags"])),
                   test_status="parent image/label bytes unchanged; official SANPO test excluded",
                   temporal_spacing="18 frame indices minimum within each selected new session; one camera/session",
                   visual_review="pending", performance="not trained; Android false-safe/P95 pending")
    write_json(output / "audit/expansion-summary.json", summary)
    review_sheets(output, kept, cache)
    write_json(progress, dict(config=config, stage="prepared", summary=summary))
    print(json.dumps(summary, indent=2), flush=True)


def review_sheets(output, rows, cache=None):
    """One box-rich frame per new session, plus rare-class examples."""
    selected = {}
    included = [r for r in rows if r.get("action") == "included"]
    for row in rows:
        if row.get("action") != "included":
            continue
        key = row["session"]
        if key not in selected or len(row["boxes"]) > len(selected[key]["boxes"]):
            selected[key] = row
    review = output / "audit" / "review"
    review.mkdir(exist_ok=True)
    rows = list(selected.values())
    for class_id in range(6):
        if not included:
            break
        example = max(included, key=lambda r: sum(b["class_id"] == class_id for b in r["boxes"]))
        if any(b["class_id"] == class_id for b in example["boxes"]):
            if example["id"] not in {r["id"] for r in rows}:
                rows.append(example)
            if cache:
                with Image.open(output / "images" / example["split"] / example["image_file"]) as im:
                    photo = im.convert("RGB")
                maskpath = cache / example["mask_url"].split("/sanpo-real/")[1]
                with Image.open(maskpath) as im:
                    mask = np.asarray(im.convert("RGB"))
                td = ImageDraw.Draw(photo)
                for box in example["boxes"]:
                    if box["class_id"] == class_id:
                        td.rectangle(box["xyxy"], outline="red", width=5)
                colored = np.zeros_like(mask)
                colored[mask[:,:,0] == list(SANPO)[class_id]] = [255,80,80]
                overlay = Image.blend(Image.open(output / "images" / example["split"] / example["image_file"]).convert("RGB"), Image.fromarray(colored), .4)
                photo.thumbnail((960,540)); overlay.thumbnail((960,540))
                focus = Image.new("RGB",(1920,570),"#181818")
                focus.paste(photo,(0,25));focus.paste(overlay,(960,25))
                ImageDraw.Draw(focus).text((0,5),f"class={class_id} {CLASSES[class_id]} {example['id']} | boxes / source semantic mask",fill="white")
                focus.save(review / f"class-{class_id}-focus.jpg",quality=94)
    colors = ["red", "yellow", "cyan", "lime", "magenta", "orange"]
    for offset in range(0, len(rows), 12):
        sheet = Image.new("RGB", (1440, 1040), "#181818")
        draw = ImageDraw.Draw(sheet)
        for i, row in enumerate(rows[offset:offset+12]):
            with Image.open(output / "images" / row["split"] / row["image_file"]) as image:
                thumb = image.copy()
                thumb.thumbnail((480, 230))
            sx, sy = thumb.width / row["size"][0], thumb.height / row["size"][1]
            td = ImageDraw.Draw(thumb)
            for box in row["boxes"]:
                x1,y1,x2,y2 = box["xyxy"]
                color = colors[box["class_id"]]
                td.rectangle((x1*sx,y1*sy,x2*sx,y2*sy), outline=color, width=2)
                td.text((x1*sx,y1*sy), str(box["class_id"]), fill=color)
            x, y = (i%3)*480, (i//3)*260
            sheet.paste(thumb, (x,y))
            draw.text((x,y+231), f"{offset+i}: {row['split']} {row['camera']} frame={row['frame']}", fill="white")
            draw.text((x,y+245), row["session"], fill="white")
        sheet.save(review / f"sessions-{offset//12:02d}.jpg", quality=92)
    write_json(review / "index.json", rows)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("parent", "output", "cache"):
        parser.add_argument("--" + name, type=Path, required=True)
    parser.add_argument("--train", type=int, default=1400)
    parser.add_argument("--val", type=int, default=200)
    parser.add_argument("--per-session", type=int, default=24)
    parser.add_argument("--workers", type=int, default=12)
    parser.add_argument("--exclude-session", action="append", default=[])
    expand(parser.parse_args())
