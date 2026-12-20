"""Depth Anything V2 ONNX smoke inference and calibrated-point evaluation."""
import argparse
import csv
import hashlib
import json
import math
import time
from pathlib import Path

import numpy as np
import onnxruntime as ort
from PIL import Image

FIELDS = ("image", "session", "x_fraction", "y_fraction", "distance_m", "calibration_method")


def predict(session, image):
    input_info = session.get_inputs()[0]
    _, _, height, width = input_info.shape
    with Image.open(image) as opened:
        rgb = np.array(opened.convert("RGB").resize((width, height), Image.Resampling.BILINEAR), dtype=np.float32) / 255
    tensor = ((rgb - np.array([.485,.456,.406], np.float32)) /
              np.array([.229,.224,.225], np.float32)).transpose(2,0,1)[None]
    output = np.squeeze(session.run(None, {input_info.name: tensor})[0])
    if output.ndim != 2 or not np.isfinite(output).all() or (output < 0).any():
        raise ValueError("Invalid depth tensor")
    return output


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("model", type=Path)
    parser.add_argument("--smoke-images", nargs="*", type=Path, default=[])
    parser.add_argument("--manifest", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    options = ort.SessionOptions()
    options.intra_op_num_threads = 2
    session = ort.InferenceSession(str(args.model), sess_options=options, providers=["CPUExecutionProvider"])
    report = {"model": str(args.model), "sha256": hashlib.file_digest(args.model.open("rb"), "sha256").hexdigest(),
              "input": session.get_inputs()[0].shape, "smoke": [], "metrics": None}
    for image in args.smoke_images:
        start = time.perf_counter()
        depth = predict(session, image)
        report["smoke"].append({"image": image.name, "shape": list(depth.shape), "min": float(depth.min()),
                                "max": float(depth.max()), "latency_ms": 1000*(time.perf_counter()-start)})
    if args.manifest:
        with args.manifest.open(encoding="utf-8-sig", newline="") as stream:
            reader = csv.DictReader(stream)
            if not set(FIELDS).issubset(reader.fieldnames or []):
                raise ValueError(f"Required fields: {FIELDS}")
            rows = list(reader)
        if not rows:
            raise ValueError("No calibrated ground truth")
        errors, per_point, cache = [], [], {}
        for row in rows:
            path = args.manifest.parent/row["image"]
            x,y,d = map(float, (row["x_fraction"], row["y_fraction"], row["distance_m"]))
            if not (0<=x<=1 and 0<=y<=1 and math.isfinite(d) and d>0 and row["session"] and row["calibration_method"]):
                raise ValueError("Invalid calibration point")
            if path not in cache:
                cache[path] = predict(session, path)
            depth = cache[path]
            estimate = float(depth[round(y*(depth.shape[0]-1)), round(x*(depth.shape[1]-1))])
            errors.append(estimate-d)
            per_point.append({"image":row["image"], "session":row["session"], "true_m":d, "pred_m":estimate,
                              "error_m":estimate-d})
        array=np.array(errors)
        report["metrics"]={"n":len(array),"mae_m":float(np.abs(array).mean()),
                           "rmse_m":float(np.sqrt(np.mean(array**2))), "bias_m":float(array.mean()),
                           "abs_error_percentiles_m":dict(zip(["p50","p90","p95"],np.percentile(np.abs(array),[50,90,95]).tolist())),
                           "points":per_point}
    args.output.write_text(json.dumps(report,indent=2),encoding="utf-8")


if __name__ == "__main__":
    main()
