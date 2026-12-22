"""Compare uncalibrated ONNX depth with matching SANPO-Real ZED reference maps."""
import argparse
import concurrent.futures
import gzip
import json
from pathlib import Path

import numpy as np
import requests
from PIL import Image

from evaluate_independent import digest, read, write
from evaluate_perception import box_depth

BUCKET = "https://storage.googleapis.com/gresearch/"


def fetch_reference(data, output, row):
    url = row["source_url"].replace("/video_frames/", "/zed_depth_maps/").removesuffix(".png") + ".float16.gz"
    if not url.startswith(BUCKET + "sanpo_dataset/v0/sanpo-real/"):
        raise ValueError(f"Unexpected SANPO path: {url}")
    file = output / (row["id"] + ".float16.gz")
    if not file.exists():
        response = requests.get(url, timeout=40)
        response.raise_for_status()
        partial = file.with_suffix(".part")
        partial.write_bytes(response.content)
        partial.replace(file)
    # SANPO official tensorflow_dataset.py: little-endian float16, first two
    # entries are height and width, rest is row-major metric depth.
    raw = np.frombuffer(gzip.decompress(file.read_bytes()), dtype="<f2")
    h, w = int(raw[0]), int(raw[1])
    if h <= 0 or w <= 0 or raw.size != h*w+2:
        raise ValueError(f"Reference shape invalid: {row['id']}")
    with Image.open(data / row["path"]) as rgb:
        if rgb.size != (w, h):
            raise ValueError(f"Reference does not align to image: {row['id']}")
    grid = raw[2:].reshape(h, w).astype(np.float32)
    resized = np.asarray(Image.fromarray(grid).resize((252, 336), Image.Resampling.NEAREST))
    return row["id"], resized, {"id": row["id"], "source_url": url, "sha256": digest(file),
                               "shape": [h, w], "file": file.name}


def accumulator():
    return {"n": 0, "absolute_sum": 0., "squared_sum": 0., "signed_sum": 0., "relative_sum": 0., "delta1": 0}


def accumulate(stats, predicted, reference):
    if reference.size == 0:
        return
    err = predicted.astype(np.float64) - reference
    stats["n"] += reference.size
    stats["absolute_sum"] += float(np.abs(err).sum())
    stats["squared_sum"] += float((err**2).sum())
    stats["signed_sum"] += float(err.sum())
    stats["relative_sum"] += float((np.abs(err) / reference).sum())
    stats["delta1"] += int((np.maximum(predicted/reference, reference/np.maximum(predicted, 1e-6)) < 1.25).sum())


def metrics(stats):
    n = stats["n"]
    if not n:
        return {"n": 0}
    return {"n": n, "mae_m": stats["absolute_sum"]/n, "rmse_m": (stats["squared_sum"]/n)**.5,
            "bias_m": stats["signed_sum"]/n, "abs_rel": stats["relative_sum"]/n, "delta1": stats["delta1"]/n}


def compare(data, run):
    output = run / "zed-reference"
    output.mkdir(exist_ok=True)
    source = read(data / "sanpo-manifest.json")
    # A failed download is recorded individually; independent successes remain usable.
    def load(row):
        try:
            return fetch_reference(data, output, row)
        except (requests.RequestException, ValueError, OSError) as error:
            return row["id"], None, {"id": row["id"], "error": str(error)}
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as executor:
        fetched = list(executor.map(load, source))
    maps = np.load(run / "depth-maps.npz", allow_pickle=False)
    predicted = dict(zip(maps["ids"].tolist(), maps["maps"]))
    frames = {r["id"]: r for r in map(json.loads, (run / "frames.jsonl").read_text(encoding="utf-8").splitlines())}
    ranges = ((0, 2), (2, 4), (4, 10), (10, 80))
    stats = {f"{lo}-{hi}m": accumulator() for lo, hi in ranges}
    stats["all"] = accumulator()
    box_errors = {"yolo": [], "yoloe": []}
    reference_manifest = []
    per_frame_mae = []
    threshold_counts = {limit: {"reference_below": 0, "predicted_at_or_above": 0} for limit in (1, 2, 4)}
    for identifier, ref, meta in fetched:
        reference_manifest.append(meta)
        if ref is None:
            print(f"Missing {identifier}: {meta['error']}", flush=True)
            continue
        estimate = predicted[identifier]
        valid = np.isfinite(ref) & (ref > 0) & (ref < 80) & np.isfinite(estimate)
        accumulate(stats["all"], estimate[valid], ref[valid])
        if valid.any():
            per_frame_mae.append(float(np.abs(estimate[valid] - ref[valid]).mean()))
        for limit, counts in threshold_counts.items():
            close = valid & (ref < limit)
            counts["reference_below"] += int(close.sum())
            counts["predicted_at_or_above"] += int((close & (estimate >= limit)).sum())
        for lo, hi in ranges:
            mask = valid & (ref >= lo) & (ref < hi)
            accumulate(stats[f"{lo}-{hi}m"], estimate[mask], ref[mask])
        meta["valid_reference_pixels"] = int(valid.sum())
        for key in box_errors:
            for box in frames[identifier]["detectors"][key]["boxes"]:
                if box["confidence"] < .5 or box["project_label"] is None or not box["depth"]["accepted"]:
                    continue
                measured = box_depth(ref, box["box"])
                if not measured["accepted"]:
                    continue
                model_depth = box["depth"]["median_model_estimate_m"]
                sensor_depth = measured["median_model_estimate_m"]
                box_errors[key].append({"id": identifier, "label": box["project_label"], "predicted_m": model_depth,
                                        "zed_m": sensor_depth, "absolute_error_m": abs(model_depth - sensor_depth)})
    report = {"reference": "SANPO-Real ZED sparse metric depth; sensor estimate, not surveyed ground truth",
              "reference_frames": sum("sha256" in m for m in reference_manifest), "expected_frames": len(source),
              "per_frame_mae_median_m": float(np.median(per_frame_mae)) if per_frame_mae else None,
              "pixel_threshold_counts": threshold_counts,
              "depth_bins": {name: metrics(value) for name, value in stats.items()},
              "box_comparison": {k: {"n": len(v), "mae_m": float(np.mean([x["absolute_error_m"] for x in v])) if v else None,
                                     "median_error_m": float(np.median([x["absolute_error_m"] for x in v])) if v else None,
                                     "errors_over_1m": sum(x["absolute_error_m"] > 1 for x in v),
                                     "details": v} for k, v in box_errors.items()}}
    write(output / "manifest.json", reference_manifest)
    write(run / "depth-reference.json", report)
    print(json.dumps({**report, "box_comparison": {k:{a:b for a,b in v.items() if a!="details"} for k,v in report["box_comparison"].items()}}, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", required=True, type=Path)
    parser.add_argument("--run", required=True, type=Path)
    args = parser.parse_args()
    compare(args.data, args.run)
