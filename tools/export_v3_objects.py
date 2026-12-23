"""Açıkça seçilmiş V3 checkpoint'ini ayrı nesne deneyi için export et; eğitim yapmaz."""
import argparse
import hashlib
import json
import math
import shutil
import tempfile
from pathlib import Path

import numpy as np
import onnx
import onnxruntime as ort
import torch
import ultralytics
from PIL import Image
from ultralytics import YOLO

LABELS = ["person", "traffic light", "pole", "tree", "crosswalk", "stairs"]


def digest(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def prepare(path):
    with Image.open(path) as image:
        from PIL import ImageOps
        image = ImageOps.exif_transpose(image).convert("RGB")
        scale = 640 / max(image.size)
        w, h = [max(1, math.floor(n * scale + .5)) for n in image.size]
        canvas = Image.new("RGB", (640, 640), (114, 114, 114))
        canvas.paste(image.resize((w, h), Image.Resampling.BILINEAR), ((640 - w) // 2, (640 - h) // 2))
        return np.ascontiguousarray(np.asarray(canvas, dtype=np.float32).transpose(2, 0, 1)[None] / 255)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--checkpoint", type=Path, required=True)
    parser.add_argument("--reference-image", type=Path, action="append", required=True)
    parser.add_argument("--output-directory", type=Path, default=Path("app/src/debug/assets/objects"))
    parser.add_argument("--report", type=Path, default=Path(".tools/v3-export-verification.json"))
    parser.add_argument("--android-reference-directory", type=Path,
                        default=Path("app/src/androidTest/assets/reference"))
    args = parser.parse_args()
    torch.set_num_threads(2)
    args.output_directory.mkdir(parents=True, exist_ok=True)
    args.report.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="v3-export-", dir=args.report.parent) as tmp:
        source = Path(tmp) / "v3.pt"
        shutil.copyfile(args.checkpoint, source)
        model = YOLO(str(source))
        if list(model.names.values()) != LABELS:
            raise ValueError("Checkpoint sınıf sırası V3 ile eşleşmiyor")
        train_args = model.ckpt.get("train_args", {})
        if train_args.get("name") != "expanded-human-v3" or not str(train_args.get("data", "")).endswith("sanpo-yolo-v3/dataset.yaml"):
            raise ValueError("Checkpoint V3 koşu kaydını taşımıyor; farklı modele otomatik geçilmez")
        end2end = bool(model.model.end2end)
        exported = Path(model.export(format="onnx", imgsz=640, dynamic=False, simplify=False,
                                     opset=17, nms=not end2end,
                                     conf=.25, iou=.7, max_det=300, device="cpu", half=False, batch=1))
        onnx.checker.check_model(onnx.load(exported))
        options = ort.SessionOptions()
        options.intra_op_num_threads = 2
        options.inter_op_num_threads = 1
        runtime = ort.InferenceSession(str(exported), options, providers=["CPUExecutionProvider"])
        inputs, outputs = runtime.get_inputs(), runtime.get_outputs()
        if len(inputs) != 1 or inputs[0].shape != [1, 3, 640, 640] or inputs[0].type != "tensor(float)":
            raise ValueError("Desteklenmeyen model girdisi")
        if len(outputs) != 1 or outputs[0].shape != [1, 300, 6] or outputs[0].type != "tensor(float)":
            raise ValueError("NMS tamamlanmış [1,300,6] çıktı bekleniyor")
        samples = []
        for path in args.reference_image:
            data = prepare(path)
            reference = model.predict(torch.from_numpy(data), conf=.25, iou=.7, max_det=300,
                                      nms=not end2end, device="cpu", verbose=False)[0].boxes.data.cpu().numpy()
            actual = runtime.run(None, {inputs[0].name: data})[0]
            if actual.shape != (1, 300, 6) or not np.isfinite(actual).all():
                raise ValueError(f"Geçersiz ONNX çıktısı: torch={reference.shape}, onnx={actual.shape}, "
                                 f"nonfinite={int((~np.isfinite(actual)).sum())}")
            # Düşük skorlu/padding satırlarının top-k sırası sayısal farkla değişebilir.
            # Kullanıcıya çizilecek her satırın iki yönde eşleşmesi gerekir.
            a = reference[reference[:, 4] >= .25]
            b = actual[0][actual[0, :, 4] >= .25].copy()
            # Ultralytics Results kutuları görüntü sınırında kırpar; Android de
            # ObjectLetterbox ile kırpar. ONNX graph'ın ham koordinatları kırpılmaz.
            b[:, :4] = np.clip(b[:, :4], 0, 640)
            if len(a) != len(b):
                raise ValueError("Export tespit sayısını değiştirdi")
            remaining = list(range(len(b)))
            for row in a:
                candidates = [i for i in remaining if b[i, 5] == row[5] and
                              np.max(np.abs(b[i, :4] - row[:4])) <= .1 and abs(b[i, 4] - row[4]) <= .001]
                if not candidates:
                    raise ValueError(f"Export kutu/sınıf/skor eşdeğerliği sağlanmadı: "
                                     f"image={path.name}, torch={row.tolist()}, onnx={b.tolist()}")
                remaining.remove(candidates[0])
            samples.append({"image": path.name, "image_sha256": digest(path),
                            "detections_at_025": len(a), "parity": True})
        if not any(sample["detections_at_025"] for sample in samples):
            raise ValueError("Referansların tümü boş çıktı verdi; pozitif referans gerekli")
        shutil.copyfile(exported, args.output_directory / "v3.onnx")
        manifest = {"schema": 1, "input_size": 640, "layout": "xyxy_score_class", "labels": LABELS,
                    "sha256": digest(exported), "source_sha256": digest(args.checkpoint),
                    "source_run": train_args.get("name"), "threshold": .25,
                    "input_shape": inputs[0].shape, "output_shape": outputs[0].shape,
                    "ultralytics_version": ultralytics.__version__, "opset": 17,
                    "inference_head": "one2one" if end2end else "one2many-nms", "iou": .7}
        (args.output_directory / "v3.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
        # Android testinde yeniden boyutlandırma farkını ayır: aynı 640x640 RGB girdi.
        data = prepare(args.reference_image[0])
        args.android_reference_directory.mkdir(parents=True, exist_ok=True)
        Image.fromarray(np.rint(data[0].transpose(1, 2, 0) * 255).astype(np.uint8)).save(
            args.android_reference_directory / "objects-v3-input.png")
        rows = runtime.run(None, {inputs[0].name: data})[0][0]
        rows = rows[rows[:, 4] >= .25].copy()
        rows[:, :4] = np.clip(rows[:, :4], 0, 640) / 640
        (args.android_reference_directory / "objects-v3-expected.json").write_text(
            json.dumps({"model_sha256": manifest["sha256"], "detections": rows.tolist()}, indent=2) + "\n",
            encoding="utf-8")
        args.report.write_text(json.dumps({"manifest": manifest, "references": samples,
                                           "scope": "PyTorch/ONNX CPU export parity; not accuracy or Android latency"},
                                          indent=2) + "\n", encoding="utf-8")
        print(json.dumps({"input": inputs[0].shape, "output": outputs[0].shape, "references": samples}))


if __name__ == "__main__":
    main()
