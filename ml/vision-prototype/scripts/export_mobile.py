"""Sabit boyutlu ONNX modelleri ve Android sözleşmesi; aynı girdide PyTorch/ORT eşleşmesi."""
import json
import shutil
from pathlib import Path
from time import perf_counter

from common import ROOT, load_image, sha256, write_json


def main():
    import cv2
    import numpy as np
    import onnx
    import onnxruntime as ort
    import torch
    from transformers import AutoModelForDepthEstimation
    from ultralytics import YOLO, settings

    settings.update({"sync": False})
    torch.set_num_threads(4)
    target = ROOT / "models/mobile"
    target.mkdir(exist_ok=True)
    assets = ROOT / "android/app/src/main/assets"
    assets.mkdir(parents=True, exist_ok=True)
    sample, _ = load_image(ROOT / "data/images/bus.jpg")
    image = np.asarray(sample)
    report = {"not_a_phone_benchmark": True, "provider": "CPUExecutionProvider", "models": {}}

    print("YOLO26n ONNX 320x320 aktariliyor...", flush=True)
    yolo = YOLO(str(ROOT / "models/yolo26n.pt"))
    exported = Path(yolo.export(format="onnx", imgsz=320, dynamic=False, simplify=False,
                               opset=17, nms=False, quantize=32, device="cpu", batch=1))
    yolo_path = target / "yolo26n-320.onnx"
    shutil.copyfile(exported, yolo_path)
    # Android ile aynı letterbox geometrisi: RGB, 114 dolgu, /255, CHW.
    scale = min(320 / image.shape[1], 320 / image.shape[0])
    width, height = round(image.shape[1] * scale), round(image.shape[0] * scale)
    left, top = (320 - width) // 2, (320 - height) // 2
    padded = np.full((320, 320, 3), 114, dtype=np.uint8)
    padded[top:top + height, left:left + width] = cv2.resize(image, (width, height))
    yolo_input = np.ascontiguousarray(padded.transpose(2, 0, 1)[None], dtype=np.float32) / 255

    # Export sonrası modeldeki end-to-end başlık ayarı doğrudan referans olarak kullanılır.
    reference_yolo = YOLO(str(ROOT / "models/yolo26n.pt"))
    reference_yolo.model.eval()
    head = reference_yolo.model.model[-1]
    head.end2end = True
    with torch.inference_mode():
        yolo_expected = reference_yolo.model(torch.from_numpy(yolo_input))
        if isinstance(yolo_expected, tuple):
            yolo_expected = yolo_expected[0]
        yolo_expected = yolo_expected.cpu().numpy()

    print("Depth Anything Metric Outdoor ONNX 336x252 aktariliyor...", flush=True)
    depth = AutoModelForDepthEstimation.from_pretrained(
        ROOT / "models/depth-anything-v2-metric-outdoor-small", local_files_only=True,
        attn_implementation="eager").eval()
    if depth.config.depth_estimation_type != "metric":
        raise ValueError("Metric model gerekli")

    class DepthWrapper(torch.nn.Module):
        def __init__(self, model):
            super().__init__()
            self.model = model

        def forward(self, pixel_values):
            return self.model(pixel_values=pixel_values).predicted_depth

    wrapper = DepthWrapper(depth).eval()
    resized = cv2.resize(image, (252, 336), interpolation=cv2.INTER_LINEAR).astype(np.float32) / 255
    normalized = (resized - np.array([.485, .456, .406], dtype=np.float32)) / np.array([.229, .224, .225], dtype=np.float32)
    depth_input = np.ascontiguousarray(normalized.transpose(2, 0, 1)[None])
    depth_path = target / "depth-metric-336x252.onnx"
    with torch.inference_mode():
        depth_expected = wrapper(torch.from_numpy(depth_input)).cpu().numpy()
        torch.onnx.export(wrapper, torch.from_numpy(depth_input), str(depth_path), input_names=["pixel_values"],
                          output_names=["depth_m"], opset_version=17, dynamo=False, do_constant_folding=True,
                          external_data=False)

    for name, path, values, expected in [("yolo", yolo_path, yolo_input, yolo_expected),
                                          ("depth", depth_path, depth_input, depth_expected)]:
        onnx.checker.check_model(str(path))
        options = ort.SessionOptions()
        options.intra_op_num_threads = 4
        options.inter_op_num_threads = 1
        session = ort.InferenceSession(str(path), options, providers=["CPUExecutionProvider"])
        key = session.get_inputs()[0].name
        output = session.run(None, {key: values})[0]
        if output.shape != expected.shape:
            raise ValueError(f"{name}: farkli boyut {output.shape} != {expected.shape}")
        difference = np.abs(output - expected)
        # Sıralı detection çıktısında küçük skor farkları sıralamayı değiştirebilir;
        # aynı sınıftaki güçlü kutuların en yakın koordinat eşleşmesini doğrula.
        if name == "yolo":
            assert output.shape[-1] == 6, output.shape
            strong = expected[0][expected[0, :, 4] > .25]
            assert len(strong), "Ornek goruntude guclu tespit yok"
            for row in strong:
                candidates = output[0][(output[0, :, 5] == row[5]) & (output[0, :, 4] > .2)]
                assert len(candidates) and np.min(np.max(np.abs(candidates[:, :4] - row[:4]), axis=1)) < 1, "YOLO kutu eslesmesi basarisiz"
            check = "strong_boxes_match_within_1_input_pixel"
        else:
            np.testing.assert_allclose(output, expected, rtol=2e-3, atol=.01)
            assert np.isfinite(output).all() and output.min() >= 0
            check = "depth_allclose_rtol_0.002_atol_0.01m"
        timings = []
        for i in range(13):
            started = perf_counter()
            session.run(None, {key: values})
            elapsed = (perf_counter() - started) * 1000
            if i >= 3:
                timings.append(elapsed)
        report["models"][name] = {"file": path.name, "bytes": path.stat().st_size, "sha256": sha256(path),
                                   "input_name": key, "input_shape": list(values.shape), "output_shape": list(output.shape),
                                   "numerical_check": check, "max_abs_diff": float(difference.max()),
                                   "mean_abs_diff": float(difference.mean()),
                                   "desktop_cpu_inference_ms": {"mean": float(np.mean(timings)), "p95": float(np.percentile(timings,95)), "runs": timings}}
        shutil.copyfile(path, assets / path.name)
        values.astype("<f4").tofile(assets / f"sample_{name}.bin")
        np.save(target / f"sample_{name}_expected.npy", output, allow_pickle=False)
        if name == "depth":
            report["models"][name]["sample_center_m"] = float(output[0, output.shape[1]//2, output.shape[2]//2])
        print(name, report["models"][name], flush=True)
    source_lock = json.loads((ROOT / "models.lock.json").read_text(encoding="utf-8"))
    manifest = {"schema": 1, "sources": source_lock, "models": report["models"], "labels": reference_yolo.names,
                "yolo": {"size":320,"color":"RGB","layout":"NCHW","scale":1/255,"padding":114,"output":"xyxy_score_class","nms":False},
                "depth": {"width":252,"height":336,"mean":[.485,.456,.406],"std":[.229,.224,.225],
                          "resize":"bilinear_stretch","unit":"estimated_meters","max_m":80},
                "warning":"Kucultulmus girislerde saha dogrulugu olculmedi. Telefon hizi masaustu surelerinden cikarilamaz."}
    write_json(assets / "models.json", manifest)
    write_json(ROOT / "reports/mobile-export.json", report)
    shutil.copyfile(ROOT / "data/images/bus.jpg", assets / "sample.jpg")


if __name__ == "__main__":
    main()
