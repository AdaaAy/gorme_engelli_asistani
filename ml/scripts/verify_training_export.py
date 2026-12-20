"""Export a candidate separately and verify real PT and ONNX tensor inference."""
import argparse
import ast
import hashlib
import json
import shutil
import time
from pathlib import Path

import numpy as np
import onnx
import onnxruntime as ort
from PIL import Image
import torch
import yaml
from ultralytics import YOLO, YOLOE


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("weights", type=Path)
    parser.add_argument("data", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--existing-onnx", type=Path)
    parser.add_argument("--segment", action="store_true")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=False)
    torch.set_num_threads(2)
    config = yaml.safe_load(args.data.read_text(encoding="utf-8"))
    names = config["names"]
    names = dict(enumerate(names)) if isinstance(names, list) else names
    source = args.output / "candidate.pt"
    shutil.copy2(args.weights, source)
    model = (YOLOE if args.segment else YOLO)(str(source))
    if args.segment and not model.model.model[-1].is_fused:
        prompts = list(names.values())
        model.set_classes(prompts, model.get_text_pe(prompts))
    if model.names != names:
        raise ValueError("Model / dataset class mismatch")
    tensors = []
    files = sorted((Path(config["path"]) / config["val"]).glob("*.jpg"))[:10]
    if not files:
        raise ValueError("No real validation images")
    for path in files:
        with Image.open(path) as image:
            image = image.convert("RGB").resize((320, 320))
            tensors.append(np.asarray(image, dtype=np.float32).transpose(2, 0, 1)[None] / 255)
    reference = []
    def capture(exporter):
        with torch.inference_mode():
            for tensor in tensors:
                values = exporter.model(torch.from_numpy(tensor))
                values = (values,) if isinstance(values, torch.Tensor) else values
                reference.append([value.detach().cpu().numpy() for value in values])
    model.add_callback("on_export_end", capture)
    exported = Path(model.export(format="onnx", imgsz=320, device="cpu", simplify=False))
    model_path = args.existing_onnx or exported
    graph = onnx.load(model_path)
    onnx.checker.check_model(graph)
    metadata = {item.key: item.value for item in graph.metadata_props}
    if ast.literal_eval(metadata["names"]) != names:
        raise ValueError("ONNX class mapping mismatch")
    options = ort.SessionOptions()
    options.intra_op_num_threads = 2
    session = ort.InferenceSession(str(model_path), sess_options=options, providers=["CPUExecutionProvider"])
    inputs = session.get_inputs()
    rows = []
    for file, tensor, expected in zip(files, tensors, reference, strict=True):
        start = time.perf_counter()
        actual = session.run(None, {inputs[0].name: tensor})
        elapsed = (time.perf_counter() - start) * 1000
        comparisons = []
        for a, b in zip(actual, expected, strict=True):
            if a.shape != b.shape or not np.isfinite(a).all() or not np.isfinite(b).all():
                raise ValueError("Output shape or finite check failed")
            diff = np.abs(a - b)
            comparisons.append({"shape": list(a.shape), "mean_abs_error": float(diff.mean()),
                                "max_abs_error": float(diff.max()), "allclose": bool(np.allclose(a,b,atol=0.01,rtol=0.001))})
        rows.append({"image": file.name, "latency_ms": elapsed, "outputs": comparisons})
    report = {"weights": str(args.weights), "weights_sha256": sha(args.weights),
              "onnx": str(model_path), "onnx_sha256": sha(model_path), "onnx_bytes": model_path.stat().st_size,
              "input": [{"name": item.name, "shape": item.shape, "type": item.type} for item in inputs],
              "classes": names, "samples": rows, "provider": session.get_providers(),
              "passed": all(c["allclose"] for row in rows for c in row["outputs"])}
    (args.output / "verification.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps({"passed": report["passed"], "onnx": str(model_path)}), flush=True)


if __name__ == "__main__":
    main()
