"""Tek fotoğrafta metrik derinlik; ham değerler görselleştirmeden ayrı saklanır."""
import argparse
import json
from time import perf_counter

from common import ROOT, load_image, new_output, require_cuda, sha256, versions, write_json


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("image", help="Yerel fotoğraf yolu")
    parser.add_argument("--repeats", type=int, default=3)
    parser.add_argument("--output", help="Çıktı ana klasörü")
    args = parser.parse_args()
    if args.repeats < 1:
        parser.error("repeats >= 1 olmali")

    import cv2
    import numpy as np
    import torch
    from PIL import Image
    from transformers import AutoImageProcessor, AutoModelForDepthEstimation

    device = require_cuda()
    image, image_info = load_image(args.image)
    model_dir = ROOT / "models" / "depth-anything-v2-metric-outdoor-small"
    if not (model_dir / "model.safetensors").is_file():
        raise FileNotFoundError("Once scripts/prepare_models.py calistirin.")
    torch.cuda.synchronize()
    start = perf_counter()
    processor = AutoImageProcessor.from_pretrained(model_dir, local_files_only=True, use_fast=False)
    model = AutoModelForDepthEstimation.from_pretrained(model_dir, local_files_only=True).eval().to(device)
    if model.config.depth_estimation_type != "metric" or model.config.max_depth != 80:
        raise ValueError("Beklenen metrik outdoor (max_depth=80) model yuklenmedi.")
    torch.cuda.synchronize()
    load_ms = (perf_counter() - start) * 1000

    def predict_once():
        torch.cuda.synchronize()
        started = perf_counter()
        inputs = processor(images=image, return_tensors="pt").to(device)
        torch.cuda.synchronize()
        preprocessed = perf_counter()
        with torch.inference_mode():
            native = model(**inputs).predicted_depth
        torch.cuda.synchronize()
        inferred = perf_counter()
        # Bilinear yeniden boyutlandırma; orijinal RGB piksel ızgarasına hizala.
        aligned = torch.nn.functional.interpolate(native.unsqueeze(1), size=(image.height, image.width),
                                                   mode="bilinear", align_corners=False)[0, 0]
        raw = native[0].float().cpu().numpy()
        depth = aligned.float().cpu().numpy()
        torch.cuda.synchronize()
        finished = perf_counter()
        return raw, depth, {"preprocess_and_transfer_ms": (preprocessed - started) * 1000,
                            "inference_ms": (inferred - preprocessed) * 1000,
                            "postprocess_and_transfer_ms": (finished - inferred) * 1000,
                            "total_ms": (finished - started) * 1000}

    _, _, first = predict_once()
    predict_once()
    measurements = []
    torch.cuda.reset_peak_memory_stats()
    for _ in range(args.repeats):
        raw, depth, timing = predict_once()
        measurements.append(timing)
    if depth.shape != (image.height, image.width) or not np.isfinite(depth).all() or (depth < 0).any():
        raise ValueError("Gecersiz derinlik ciktisi: boyut veya sayisal deger kontrolu basarisiz.")

    output = new_output("depth", args.image, args.output)
    save_start = perf_counter()
    np.save(output / "depth_native_m.npy", raw, allow_pickle=False)
    np.save(output / "depth_m.npy", depth, allow_pickle=False)
    # Yalnızca renkli görsel 0..255'e dönüştürülür; metre dizisine dokunulmaz.
    color_max_m = float(model.config.max_depth)
    display = np.rint(np.clip(depth / color_max_m, 0, 1) * 255).astype(np.uint8)
    color = cv2.applyColorMap(display, cv2.COLORMAP_TURBO)
    Image.fromarray(cv2.cvtColor(color, cv2.COLOR_BGR2RGB)).save(output / "depth_color.png")
    save_ms = (perf_counter() - save_start) * 1000
    samples = [{"x": int(image.width * x), "y": int(image.height * y)}
               for x, y in ((0.5, 0.5), (0.25, 0.75), (0.75, 0.75))]
    for sample in samples:
        sample["estimated_depth_m"] = float(depth[sample["y"], sample["x"]])
    manifest = json.loads((ROOT / "models.lock.json").read_text(encoding="utf-8"))
    report = {
        "model": manifest["depth"]["repository"], "revision": manifest["depth"]["revision"],
        "weights_sha256": sha256(model_dir / "model.safetensors"), "input": image_info,
        "versions": versions(), "device": str(next(model.parameters()).device),
        "settings": {"precision": "float32", "depth_estimation_type": "metric",
                     "max_depth_m": model.config.max_depth, "resize_mode": "bilinear",
                     "processor": processor.to_dict()},
        "timing": {"model_load_ms": load_ms, "first_call": first,
                   "extra_warmup_runs": 1, "repeated_calls": measurements,
                   "mean_total_ms": float(np.mean([m["total_ms"] for m in measurements])),
                   "visualization_and_array_save_ms": save_ms,
                   "note": "Fotoğraf okuma, JSON kaydı ve model yükleme total_ms içine dahil değil."},
        "peak_cuda_allocated_bytes": torch.cuda.max_memory_allocated(),
        "depth": {"unit": "estimated_meters", "native_shape": list(raw.shape),
                  "aligned_shape": list(depth.shape), "min_m": float(depth.min()),
                  "max_m": float(depth.max()), "median_m": float(np.median(depth))},
        "visualization": {"file": "depth_color.png", "colormap": "TURBO", "min_m": 0, "max_m": color_max_m},
        "samples": samples,
        "limitation": "Gerçek mesafe etiketi yok; doğruluk ölçülmedi. Derinlik tahmini doğrudan nesneye Öklid uzaklığı olarak yorumlanmamalı.",
    }
    write_json(output / "depth.json", report)
    print(json.dumps(samples, indent=2, ensure_ascii=False))
    print(f"Cikti: {output}")


if __name__ == "__main__":
    main()
