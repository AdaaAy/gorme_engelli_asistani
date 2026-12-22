"""Replay the Android ONNX model contract on frozen, independent images."""
import argparse
import collections
import json
import math
import re
import time
from pathlib import Path

import numpy as np
import onnxruntime as ort
import torch
from PIL import Image
from tokenizers import Tokenizer

from evaluate_independent import digest, read, write
from model import Config, GuidanceTransformer
from prepare import EXPECTED, NAMES, REGIONS, prompt
from train import generate, prompt_tokens

# Explicit mapping prevents COCO IDs from being confused with project label IDs.
LABEL_MAP = dict(zip(EXPECTED, NAMES))
LABEL_MAP.update({
    "Direk": "direk", "Yol babası": "yol babası", "Çöp kutusu": "çöp kutusu",
    "Bariyer": "bariyer", "Trafik konisi": "trafik konisi",
    "Merdiven": "merdiven", "Açık rögar": "açık rögar",
    "Ağaç": "ağaç", "Yaya geçidi": "yaya geçidi",
})


def as_tensor(image, mean=None, std=None):
    values = np.asarray(image, dtype=np.float32) / np.float32(255)
    if mean is not None:
        values = (values - np.asarray(mean, dtype=np.float32)) / np.asarray(std, dtype=np.float32)
    return np.ascontiguousarray(values.transpose(2, 0, 1)[None])


def letterbox(image, size):
    width, height = image.size
    scale = min(size / width, size / height)
    w = max(1, math.floor(width * scale + 0.5))
    h = max(1, math.floor(height * scale + 0.5))
    left, top = (size - w) // 2, (size - h) // 2
    padded = Image.new("RGB", (size, size), (114, 114, 114))
    padded.paste(image.resize((w, h), Image.Resampling.BILINEAR), (left, top))
    return as_tensor(padded), (left, top, w, h)


def decode_boxes(output, geometry, labels, threshold):
    left, top, w, h = geometry
    boxes = []
    for row in output[0]:
        if not np.isfinite(row).all() or row[4] < threshold:
            continue
        x1, y1, x2, y2 = np.clip((row[:4] - [left, top, left, top]) / [w, h, w, h], 0, 1)
        if x2 <= x1 or y2 <= y1:
            continue
        label = labels.get(str(int(row[5])), "Nesne")
        center = (x1 + x2) / 2
        region = REGIONS[0 if center < 1/3 else 2 if center > 2/3 else 1]
        boxes.append({
            "label": label, "project_label": LABEL_MAP.get(label), "confidence": float(row[4]),
            "box": list(map(float, (x1, y1, x2, y2))), "region": region,
        })
    return boxes


def box_depth(depth, box):
    # Same sampling rule as Android MetricDepthMap: central 40%, valid samples
    # and median/IQR checks. Passing these checks never establishes calibration.
    height, width = depth.shape
    left, top, right, bottom = box
    dx, dy = (right - left) * 0.3, (bottom - top) * 0.3
    x1, x2 = math.floor((left + dx) * width), math.ceil((right - dx) * width)
    y1, y2 = math.floor((top + dy) * height), math.ceil((bottom - dy) * height)
    samples = depth[y1:y2, x1:x2].reshape(-1)
    area = samples.size
    valid = np.sort(samples[np.isfinite(samples) & (samples > 0) & (samples < 79.5)])
    if area < 9 or valid.size < 9 or valid.size < area * 0.8:
        return {"accepted": False, "valid_pixels": int(valid.size), "pixels": int(area)}
    median = float(np.median(valid))
    spread = float(valid[(valid.size - 1)*3//4] - valid[(valid.size - 1)//4])
    accepted = spread <= max(0.5, median * 0.35)
    return {"accepted": bool(accepted), "valid_pixels": int(valid.size), "pixels": int(area),
            "median_model_estimate_m": median, "iqr_model_estimate_m": spread}


def open_onnx(path, record):
    if digest(path) != record["sha256"] or path.stat().st_size != record["bytes"]:
        raise ValueError(f"Model manifest mismatch: {path}")
    options = ort.SessionOptions()
    options.intra_op_num_threads = 2
    options.inter_op_num_threads = 1
    options.execution_mode = ort.ExecutionMode.ORT_SEQUENTIAL
    options.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_ALL
    options.add_session_config_entry("session.intra_op.allow_spinning", "0")
    options.add_session_config_entry("session.inter_op.allow_spinning", "0")
    return ort.InferenceSession(str(path), sess_options=options, providers=["CPUExecutionProvider"])


def infer(session, tensor, shape):
    start = time.perf_counter()
    result = session.run(None, {session.get_inputs()[0].name: tensor})[0]
    elapsed = (time.perf_counter() - start) * 1000
    if list(result.shape) != shape:
        raise ValueError(f"Unexpected output shape: {result.shape}")
    return result, elapsed


def load_language(path):
    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    state = torch.load(path / "best.pt", map_location="cpu", weights_only=True)
    if digest(path / "tokenizer.json") != state["tokenizer_hash"]:
        raise ValueError("Tokenizer hash mismatch")
    tokenizer = Tokenizer.from_file(str(path / "tokenizer.json"))
    model = GuidanceTransformer(Config(**state["config"])).to(device).eval()
    model.load_state_dict(state["model"])
    return model, tokenizer, device


def language_result(language, text, actual, expected):
    model, tokenizer, device = language
    if len(prompt_tokens(tokenizer, {"input": text})) + 64 > model.config.context:
        raise ValueError("Input exceeds generation context; implement a documented input selection policy")
    start = time.perf_counter()
    action, message, eos = generate(model, tokenizer, {"input": text}, device)
    if device.type == "cuda":
        torch.cuda.synchronize()
    elapsed = (time.perf_counter() - start) * 1000
    named = {n for n in NAMES if re.search(r"(?<!\w)" + re.escape(n) + r"(?!\w)", message)}
    return {"action": action, "message": message, "eos": eos, "ms": elapsed,
            "mentioned": sorted(named), "not_in_detector_input": sorted(named - actual),
            "not_in_visual_reference": sorted(named - expected)}


def timing(values):
    return {"p50_ms": float(np.median(values)), "p95_ms": float(sorted(values)[math.ceil(.95*len(values))-1]),
            "max_ms": float(max(values))}


def summarize(records, detector):
    r = [x["detectors"][detector] for x in records]
    targets = collections.Counter()
    matched = collections.Counter()
    matched_at_uncertain_threshold = collections.Counter()
    supported_targets = collections.Counter()
    for frame, result in zip(records, r):
        detected = set(result["known_objects"])
        targets.update(frame["reference_objects"])
        matched.update(set(frame["reference_objects"]) & detected)
        matched_at_uncertain_threshold.update(set(frame["reference_objects"]) & {
            b["project_label"] for b in result["boxes"] if b["project_label"] is not None
        })
        supported_targets.update(set(frame["reference_objects"]) & set(result["supported_labels"]))
    def metrics(key):
        predictions = [x[key] for x in r]
        return {"correct_stop": sum(x["action"] == "<STOP_AND_SCAN>" for x in predictions),
                "no_hazard": sum(x["action"] == "<NO_HAZARD_DETECTED>" for x in predictions),
                "actions": dict(collections.Counter(x["action"] for x in predictions)),
                "not_in_detector_input": sum(bool(x["not_in_detector_input"]) for x in predictions),
                "not_in_visual_reference": sum(bool(x["not_in_visual_reference"]) for x in predictions),
                "messages_with_named_objects": sum(bool(x["mentioned"]) for x in predictions),
                "eos": sum(x["eos"] for x in predictions), **timing([x["ms"] for x in predictions])}
    return {
        "frames": len(r), "all_boxes": sum(len(x["boxes"]) for x in r),
        "confirmed_boxes": sum(sum(b["confidence"] >= .5 for b in x["boxes"]) for x in r),
        "uncertain_boxes": sum(sum(b["confidence"] < .5 for b in x["boxes"]) for x in r),
        "unsupported_confirmed_boxes": sum(sum(b["confidence"] >= .5 and b["project_label"] is None for b in x["boxes"]) for x in r),
        "frames_no_mapped_confirmed_objects": sum(not x["known_objects"] for x in r),
        "frames_no_confirmed_boxes": sum(not any(b["confidence"] >= .5 for b in x["boxes"]) for x in r),
        "frames_with_accepted_depth_sample": sum(x["distance_status"] == "güvenilmez" for x in r),
        "depth_sample_accepted_confirmed": sum(sum(b["confidence"] >= .5 and b["depth"]["accepted"] for b in x["boxes"]) for x in r),
        "depth_sample_accepted_mapped": sum(sum(b["confidence"] >= .5 and b["project_label"] is not None and b["depth"]["accepted"] for b in x["boxes"]) for x in r),
        "salient_reference_instances": sum(targets.values()), "matched_reference_instances": sum(matched.values()),
        "matched_reference_instances_at_uncertain_threshold": sum(matched_at_uncertain_threshold.values()),
        "supported_reference_instances": sum(supported_targets.values()),
        "salient_classes": {name: {"reference_frames": n, "detected_frames": matched[name],
                                  "detected_frames_at_uncertain_threshold": matched_at_uncertain_threshold[name],
                                  "supported_frames": supported_targets[name]} for name, n in targets.most_common()},
        "v3": metrics("v3"), "v3_without_depth": metrics("v3_without_depth"), "v2": metrics("v2"),
        "detector_timing": timing([x["detector_ms"] for x in r]),
        "depth_timing": timing([x["depth_ms"] for x in records]),
        "serial_stage_sum_timing": timing([frame["depth_ms"] + result["detector_ms"] + result["v3"]["ms"]
                                            for frame, result in zip(records, r)]),
        "paired_v3_action_changes_due_to_depth": sum(x["v3"]["action"] != x["v3_without_depth"]["action"] for x in r),
        "paired_v3_message_changes_due_to_depth": sum(x["v3"]["message"] != x["v3_without_depth"]["message"] for x in r),
    }


def run(args):
    args.output.mkdir(parents=True, exist_ok=False)
    manifest = read(args.model_manifest)
    model_records = manifest["models"]
    models = {k: open_onnx(args.assets / model_records[k]["file"], model_records[k]) for k in ("yolo", "yoloe", "depth")}
    data_manifest = {r["id"]: r for r in read(args.data / "manifest.json")}
    inputs = [json.loads(line) for line in (args.data / "test.jsonl").read_text(encoding="utf-8").splitlines()]
    if len(inputs) != 53 or len({x["id"] for x in inputs}) != 53:
        raise ValueError("Frozen test partition must contain 53 distinct images")
    previous = {json.loads(line)["input"] for split in ("train", "val")
                for line in (args.previous_text / f"{split}.jsonl").read_text(encoding="utf-8").splitlines()}
    languages = {"v3": load_language(args.v3), "v2": load_language(args.v2)}
    records, maps = [], []
    for index, row in enumerate(inputs):
        source = data_manifest[row["id"]]
        path = args.data / row["image"]
        if digest(path) != source["sha256"] or source["scope"] != "primary":
            raise ValueError(f"Independent image mismatch: {row['id']}")
        with Image.open(path) as image_file:
            image = image_file.convert("RGB")
        tensor, geometry = letterbox(image, 320)
        depth_tensor = as_tensor(image.resize((252, 336), Image.Resampling.BILINEAR),
                                 manifest["depth"]["mean"], manifest["depth"]["std"])
        output, depth_ms = infer(models["depth"], depth_tensor, model_records["depth"]["output_shape"])
        depth = output[0]
        if not np.isfinite(depth).all() or (depth < 0).any():
            raise ValueError(f"Invalid depth map: {row['id']}")
        maps.append(depth)
        actual_reference = set(row["observed_objects"])
        frame = {"id": row["id"], "source": row["source"], "group": row["group"], "image": row["image"],
                 "reference_objects": sorted(actual_reference), "depth_ms": depth_ms, "depth_shape": list(depth.shape),
                 "depth_min_model_estimate_m": float(depth.min()), "depth_max_model_estimate_m": float(depth.max()),
                 "detectors": {}}
        for key in ("yolo", "yoloe"):
            labels = model_records[key].get("labels", manifest["labels"])
            output, detector_ms = infer(models[key], tensor, model_records[key]["output_shape"])
            boxes = decode_boxes(output, geometry, labels, .15)
            for box in boxes:
                box["depth"] = box_depth(depth, box["box"])
            mapped = {(b["project_label"], b["region"]) for b in boxes
                      if b["confidence"] >= .5 and b["project_label"] is not None}
            actual = {name for name, _ in mapped}
            description = ", ".join(f"{n}:{region}" for n, region in sorted(mapped, key=lambda x: (NAMES.index(x[0]), x[1]))) or "etiket yok"
            # Android does not use ONNX metric depth for real guidance yet.
            distance = "güvenilmez" if any(b["confidence"] >= .5 and b["project_label"] is not None and b["depth"]["accepted"] for b in boxes) else "bilinmiyor"
            text = prompt(description, "tek kare", "bilinmiyor", distance, "bilinmiyor")
            without = prompt(description, "tek kare", "bilinmiyor", "bilinmiyor", "bilinmiyor")
            v3 = language_result(languages["v3"], text, actual, actual_reference)
            frame["detectors"][key] = {
                "boxes": boxes, "known_objects": sorted(actual), "supported_labels": sorted({LABEL_MAP[v] for v in labels.values() if v in LABEL_MAP}),
                "detector_ms": detector_ms, "distance_status": distance, "prompt": text,
                "text_seen_in_v3_train_or_val": text in previous,
                "v3": v3,
                "v3_without_depth": language_result(languages["v3"], without, actual, actual_reference),
                "v2": language_result(languages["v2"], text, actual, actual_reference),
            }
        records.append(frame)
        print(f"{index+1}/53 {row['id']}", flush=True)
        # Incremental output allows recovery of observations if the process is interrupted.
        with (args.output / "frames.jsonl").open("a", encoding="utf-8") as f:
            f.write(json.dumps(frame, ensure_ascii=False) + "\n")
    np.savez_compressed(args.output / "depth-maps.npz", maps=np.stack(maps), ids=np.array([r["id"] for r in records]))
    report = {"test_sha256": digest(args.data / "test.jsonl"), "manifest_sha256": digest(args.model_manifest),
              "onnxruntime": ort.__version__, "torch": torch.__version__, "onnx_provider": "CPUExecutionProvider",
              "v3_device": str(languages["v3"][2]), "models": {k: model_records[k]["sha256"] for k in models},
              "v3_sha256": digest(args.v3 / "best.pt"), "v2_sha256": digest(args.v2 / "best.pt"),
              "thresholds": {"uncertain": .15, "confirmed": .5}, "detectors": {}}
    for key in ("yolo", "yoloe"):
        report["detectors"][key] = summarize(records, key)
        report["detectors"][key]["by_source"] = {source: summarize([r for r in records if r["source"] == source], key)
                                                  for source in sorted({r["source"] for r in records})}
    write(args.output / "evaluation.json", report)
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", type=Path, required=True)
    parser.add_argument("--previous-text", type=Path, required=True)
    parser.add_argument("--assets", type=Path, required=True)
    parser.add_argument("--model-manifest", type=Path, required=True)
    parser.add_argument("--v3", type=Path, required=True)
    parser.add_argument("--v2", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    run(parser.parse_args())
