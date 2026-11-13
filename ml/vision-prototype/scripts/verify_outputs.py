"""En son iki örnek çalıştırmanın kayıtlarını ve sayısal çıktılarını kontrol eder."""
import json

from common import ROOT, write_json


def main():
    import numpy as np
    from PIL import Image

    yolo_files = sorted((ROOT / "outputs" / "yolo").glob("bus_*/detections.json"))
    depth_files = sorted((ROOT / "outputs" / "depth").glob("bus_*/depth.json"))
    if not yolo_files or not depth_files:
        raise RuntimeError("Once detect.py ve depth.py komutlarini data/images/bus.jpg ile calistirin.")
    yolo_path, depth_path = yolo_files[-1], depth_files[-1]
    yolo = json.loads(yolo_path.read_text(encoding="utf-8"))
    depth = json.loads(depth_path.read_text(encoding="utf-8"))
    assert yolo["input"]["sha256"] == depth["input"]["sha256"], "Iki model ayni goruntuyu kullanmali"
    assert yolo["device"] == depth["device"] == "cuda:0"
    assert {"bus", "person"}.issubset({d["class_name"] for d in yolo["detections"]})
    width, height = yolo["input"]["width"], yolo["input"]["height"]
    for detection in yolo["detections"]:
        x1, y1, x2, y2 = detection["xyxy"]
        assert 0 <= x1 < x2 <= width and 0 <= y1 < y2 <= height
        assert 0 <= detection["confidence"] <= 1
    for path in (yolo_path.parent / "detections.jpg", depth_path.parent / "depth_color.png"):
        with Image.open(path) as image:
            assert image.size == (width, height)
    raw = np.load(depth_path.parent / "depth_native_m.npy", allow_pickle=False)
    aligned = np.load(depth_path.parent / "depth_m.npy", allow_pickle=False)
    assert raw.dtype == aligned.dtype == np.float32, "Metre dizisi uint8'e donusmemeli"
    assert aligned.shape == (height, width)
    assert list(raw.shape) == depth["depth"]["native_shape"]
    assert np.isfinite(raw).all() and np.isfinite(aligned).all()
    assert (raw >= 0).all() and (aligned >= 0).all()
    assert float(aligned.max()) <= depth["settings"]["max_depth_m"]
    assert np.unique(aligned).size > 256, "Ham derinlik 8-bit gorsellestirme olamaz"
    for sample in depth["samples"]:
        assert abs(float(aligned[sample["y"], sample["x"]]) - sample["estimated_depth_m"]) < 1e-5
    assert depth["settings"]["depth_estimation_type"] == "metric"
    assert all(m["predict_total_ms"] > 0 for m in yolo["timing"]["repeated_calls"])
    assert all(m["total_ms"] > 0 for m in depth["timing"]["repeated_calls"])
    checks = ["same_input", "both_models_on_cuda", "bus_and_person_detected",
              "boxes_and_confidence_valid", "images_original_size", "depth_float32_finite_nonnegative",
              "depth_not_8bit", "depth_samples_match_saved_array", "metric_model", "timing_recorded"]
    write_json(ROOT / "reports" / "smoke_test.json", {
        "passed": True, "checks": checks, "yolo_result": str(yolo_path.relative_to(ROOT)),
        "depth_result": str(depth_path.relative_to(ROOT)),
        "note": "Kurulum ve çıktı biçimi testi. Tespit doğruluğu veya mesafe doğruluğu benchmark'ı değil.",
    })
    print(f"PASS: {len(checks)} kontrol. Rapor: reports/smoke_test.json")


if __name__ == "__main__":
    main()
