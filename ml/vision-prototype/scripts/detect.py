"""Tek fotoğrafta YOLO26n; nesne tespiti derinlik modelinden bağımsızdır."""
import argparse
import json
from time import perf_counter

from common import ROOT, load_image, new_output, require_cuda, sha256, versions, write_json


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("image", help="Yerel fotoğraf yolu")
    parser.add_argument("--confidence", type=float, default=0.25)
    parser.add_argument("--imgsz", type=int, default=640)
    parser.add_argument("--repeats", type=int, default=3)
    parser.add_argument("--output", help="Çıktı ana klasörü")
    args = parser.parse_args()
    if not 0 <= args.confidence <= 1 or args.imgsz < 32 or args.repeats < 1:
        parser.error("confidence 0..1, imgsz >= 32 ve repeats >= 1 olmali")

    import numpy as np
    import torch
    from PIL import Image
    from ultralytics import YOLO, settings

    settings.update({"sync": False})

    device = require_cuda()
    image, image_info = load_image(args.image)
    weights = ROOT / "models" / "yolo26n.pt"
    if not weights.is_file():
        raise FileNotFoundError("Once scripts/prepare_models.py calistirin.")
    torch.cuda.synchronize()
    start = perf_counter()
    model = YOLO(str(weights)).to(device)
    torch.cuda.synchronize()
    load_ms = (perf_counter() - start) * 1000

    def predict_once():
        torch.cuda.synchronize()
        started = perf_counter()
        result = model.predict(image, device=0, imgsz=args.imgsz, conf=args.confidence,
                               quantize=32, save=False, verbose=False)[0]
        torch.cuda.synchronize()
        return result, {"predict_total_ms": (perf_counter() - started) * 1000,
                        "ultralytics_stages_ms": dict(result.speed)}

    _, first = predict_once()  # İlk çağrı hazırlık/fusion/ilk CUDA kernel maliyetini içerir.
    predict_once()  # İlave bir ısınma; ölçüm listesine dahil edilmez.
    measurements = []
    torch.cuda.reset_peak_memory_stats()
    for _ in range(args.repeats):
        result, timing = predict_once()
        measurements.append(timing)

    detections = []
    for box in result.boxes:
        class_id = int(box.cls.item())
        detections.append({"class_id": class_id, "class_name": result.names[class_id],
                           "confidence": float(box.conf.item()),
                           "xyxy": [float(value) for value in box.xyxy[0].cpu().tolist()]})
    output = new_output("yolo", args.image, args.output)
    save_start = perf_counter()
    # Ultralytics plot() BGR döndürür; Pillow RGB bekler.
    Image.fromarray(result.plot()[..., ::-1]).save(output / "detections.jpg")
    save_ms = (perf_counter() - save_start) * 1000
    report = {
        "model": "YOLO26n", "weights_sha256": sha256(weights), "input": image_info,
        "versions": versions(), "device": str(next(model.model.parameters()).device),
        "settings": {"imgsz": args.imgsz, "confidence": args.confidence, "quantize": 32,
                     "precision": "float32",
                     "iou": model.predictor.args.iou,
                     "end2end": bool(getattr(model.predictor.model, "end2end", False))},
        "timing": {"model_load_ms": load_ms, "first_call": first,
                   "extra_warmup_runs": 1, "repeated_calls": measurements,
                   "mean_predict_ms": float(np.mean([m["predict_total_ms"] for m in measurements])),
                   "visualization_and_image_save_ms": save_ms,
                   "note": "Fotoğraf okuma, JSON kaydı ve model yükleme predict süresine dahil değil. Canlı kamera FPS testi değil."},
        "peak_cuda_allocated_bytes": torch.cuda.max_memory_allocated(),
        "detections": detections,
    }
    write_json(output / "detections.json", report)
    print(json.dumps(detections, indent=2, ensure_ascii=False))
    print(f"Cikti: {output}")


if __name__ == "__main__":
    main()
