"""Masaüstü arayüzünün fotoğraf/video işlemleri. İki model ayrı sonuç üretir."""
import json
import math
import os
import threading
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFont

from common import ROOT, load_image, new_output, sha256, versions, write_json

IMAGE_TYPES = {".jpg", ".jpeg", ".png", ".bmp", ".webp", ".tif", ".tiff"}
VIDEO_TYPES = {".mp4", ".avi", ".mov", ".mkv", ".m4v", ".webm"}
LABELS = {"person": "Kişi", "bicycle": "Bisiklet", "car": "Araba", "motorcycle": "Motosiklet",
          "bus": "Otobüs", "truck": "Kamyon", "train": "Tren", "traffic light": "Trafik ışığı",
          "stop sign": "Dur levhası", "bench": "Bank", "chair": "Sandalye", "dog": "Köpek",
          "cat": "Kedi", "bottle": "Şişe", "cup": "Bardak", "backpack": "Sırt çantası",
          "handbag": "El çantası", "umbrella": "Şemsiye", "dining table": "Masa",
          "potted plant": "Saksı", "couch": "Kanepe", "cell phone": "Telefon",
          "laptop": "Dizüstü bilgisayar", "tv": "Televizyon", "book": "Kitap"}


class Cancelled(Exception):
    pass


def check_cancel(event):
    if event.is_set():
        raise Cancelled("İşlem durduruldu.")


def media_kind(path):
    path = Path(path)
    if not path.is_file():
        raise FileNotFoundError("Dosya bulunamadı. Lütfen yeniden seçin.")
    if path.suffix.lower() in IMAGE_TYPES:
        return "image"
    if path.suffix.lower() in VIDEO_TYPES:
        return "video"
    raise ValueError("Bu dosya türü desteklenmiyor. JPG, PNG, MP4 veya MOV gibi bir dosya seçin.")


def video_capture(path):
    capture = cv2.VideoCapture(str(path))
    if not capture.isOpened():
        capture.release()
        raise ValueError("Video açılamadı. Dosya bozuk olabilir veya video biçimi desteklenmiyor olabilir.")
    return capture


def preview_file(path):
    kind = media_kind(path)
    if kind == "image":
        image, _ = load_image(path)
        return image, f"Fotoğraf · {image.width} × {image.height}"
    capture = video_capture(path)
    try:
        ok, frame = capture.read()
        if not ok:
            raise ValueError("Videonun ilk karesi okunamadı.")
        fps = capture.get(cv2.CAP_PROP_FPS)
        count = capture.get(cv2.CAP_PROP_FRAME_COUNT)
        duration = f" · {count / fps:.1f} saniye" if fps > 0 and count > 0 else ""
        return Image.fromarray(cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)), f"Video{duration}"
    finally:
        capture.release()


def check_installation():
    import torch
    manifest = json.loads((ROOT / "models.lock.json").read_text(encoding="utf-8"))
    status = {}
    for name, entry in manifest.items():
        status[name] = all((ROOT / f["path"]).is_file()
                           and (ROOT / f["path"]).stat().st_size == f["bytes"]
                           and sha256(ROOT / f["path"]) == f["sha256"] for f in entry["files"])
    device = "cuda:0" if torch.cuda.is_available() else "cpu"
    # Gerçek hesaplamayla doğrula; GPU mevcut görünüp çalışmıyorsa hata gösterilir.
    tensor = torch.ones((8, 8), device=device)
    assert (tensor @ tensor)[0, 0].item() == 8
    status["device"] = device
    status["device_name"] = torch.cuda.get_device_name(0) if device != "cpu" else "CPU (daha yavaş)"
    return status


def draw_boxes(image, detections):
    canvas = image.copy()
    draw = ImageDraw.Draw(canvas)
    size = max(12, round(min(image.size) / 24))
    font_path = Path(os.environ.get("WINDIR", "C:/Windows")) / "Fonts" / "segoeui.ttf"
    font = ImageFont.truetype(str(font_path), size) if font_path.exists() else ImageFont.load_default(size=size)
    for item in detections:
        x1, y1, x2, y2 = item["xyxy"]
        label = f"{item['label']}  {item['confidence']:.2f}"
        draw.rectangle((x1, y1, x2, y2), outline="#35dfbb", width=max(2, size // 7))
        left, top, right, bottom = draw.textbbox((0, 0), label, font=font)
        label_width = right - left + 12
        label_height = bottom - top + 10
        x = min(max(0, x1), max(0, image.width - label_width))
        y = max(0, y1 - label_height)
        draw.rectangle((x, y, x + label_width, y + label_height), fill="#103d38")
        draw.text((x + 6, y + 5 - top), label, font=font, fill="white")
    return canvas


class Models:
    """Ağırlıkları bir işlem boyunca bellekte tutar; GUI bileşeni içermez."""
    def __init__(self, names, device, notify, cancel):
        import torch
        self.torch = torch
        self.device = device
        self.names = names
        self.manifest = json.loads((ROOT / "models.lock.json").read_text(encoding="utf-8"))
        for name in names:
            check_cancel(cancel)
            for entry in self.manifest[name]["files"]:
                if not (ROOT / entry["path"]).is_file():
                    raise FileNotFoundError(f"{self.manifest[name]['name']} dosyası eksik. 'Model dosyalarını onar' düğmesini kullanın.")
            if name == "yolo":
                notify({"type": "status", "message": "YOLO26n açılıyor…"})
                from ultralytics import YOLO, settings
                settings.update({"sync": False})
                self.yolo = YOLO(str(ROOT / "models" / "yolo26n.pt")).to(device)
            else:
                notify({"type": "status", "message": "Depth Anything açılıyor…"})
                from transformers import AutoImageProcessor, AutoModelForDepthEstimation
                directory = ROOT / "models" / "depth-anything-v2-metric-outdoor-small"
                self.processor = AutoImageProcessor.from_pretrained(directory, local_files_only=True, use_fast=False)
                self.depth = AutoModelForDepthEstimation.from_pretrained(directory, local_files_only=True).eval().to(device)
                if self.depth.config.depth_estimation_type != "metric" or self.depth.config.max_depth != 80:
                    raise ValueError("Metrik Outdoor modeli bekleniyordu; farklı model yüklendi.")

    def sync(self):
        if self.device.startswith("cuda"):
            self.torch.cuda.synchronize()

    def predict(self, image, confidence, cancel):
        data, visuals, raw = {}, {}, {}
        for name in self.names:
            check_cancel(cancel)
            self.sync()
            started = perf_counter()
            if name == "yolo":
                result = self.yolo.predict(image, device=self.device, imgsz=640, conf=confidence,
                                           quantize=32, verbose=False, save=False)[0]
                detections = []
                for row in result.boxes.data.cpu().tolist():
                    x1, y1, x2, y2, score, cls = row
                    english = result.names[int(cls)]
                    detections.append({"class_id": int(cls), "class_name": english,
                                       "label": LABELS.get(english, english), "confidence": score,
                                       "xyxy": [x1, y1, x2, y2]})
                self.sync()
                data[name] = {"detections": detections, "processing_ms": (perf_counter() - started) * 1000}
                visuals[name] = draw_boxes(image, detections)
            else:
                torch = self.torch
                inputs = self.processor(images=image, return_tensors="pt").to(self.device)
                with torch.inference_mode():
                    native = self.depth(**inputs).predicted_depth
                    aligned = torch.nn.functional.interpolate(native.unsqueeze(1), size=(image.height, image.width),
                                                               mode="bilinear", align_corners=False)[0, 0]
                raw = {"native_m": native[0].float().cpu().numpy(), "aligned_m": aligned.float().cpu().numpy()}
                depth = raw["aligned_m"]
                if not np.isfinite(depth).all() or (depth < 0).any():
                    raise ValueError("Derinlik modeli geçersiz değer üretti.")
                self.sync()
                data[name] = {"processing_ms": (perf_counter() - started) * 1000,
                              "center_m": float(depth[image.height // 2, image.width // 2]),
                              "min_m": float(depth.min()), "max_m": float(depth.max()), "unit": "estimated_meters"}
                display = np.rint(np.clip(depth / 80, 0, 1) * 255).astype(np.uint8)
                visuals[name] = Image.fromarray(cv2.cvtColor(cv2.applyColorMap(display, cv2.COLORMAP_TURBO), cv2.COLOR_BGR2RGB))
        return data, visuals, raw


def video_size(width, height, longest=960):
    scale = min(1, longest / max(width, height))
    return max(2, int(width * scale) // 2 * 2), max(2, int(height * scale) // 2 * 2)


def run_media(path, names, confidence, save_video_depth, device, notify, cancel, output_base=None):
    """Tek dosyayı işler. Güncellemeler callback ile gider; Tk'ye worker'dan dokunulmaz."""
    path = Path(path).resolve()
    kind = media_kind(path)
    if not names or any(n not in {"yolo", "depth"} for n in names):
        raise ValueError("En az bir model seçin.")
    if not 0 <= confidence <= 1:
        raise ValueError("Nesne eşiği 0 ile 1 arasında olmalı.")
    check_cancel(cancel)
    output = new_output("arayuz", path, output_base)
    report = {"input": str(path), "input_sha256": sha256(path), "kind": kind, "models": names,
              "device": device, "confidence": confidence, "status": "running", "processed_frames": 0,
              "versions": versions(), "outputs_have_audio": False if kind == "video" else None,
              "video_depth_arrays_saved": bool(save_video_depth and kind == "video" and "depth" in names),
              "note": "Modeller ayrı çalışır. Derinlik ölçüm değil tahmindir; nesnelere mesafe atanmaz."}
    capture, writers = None, {}
    started = perf_counter()
    try:
        models = Models(names, device, notify, cancel)
        report["model_sources"] = {n: models.manifest[n] for n in names}
        if kind == "image":
            image, info = load_image(path)
            notify({"type": "status", "message": "Fotoğraf inceleniyor…"})
            data, visuals, raw = models.predict(image, confidence, cancel)
            check_cancel(cancel)
            image.save(output / "original.png")
            for name, visual in visuals.items():
                visual.save(output / f"{name}.png")
            if raw:
                np.save(output / "depth_m.npy", raw["aligned_m"], allow_pickle=False)
                np.save(output / "depth_native_m.npy", raw["native_m"], allow_pickle=False)
            report.update(image=info, result=data, processed_frames=1)
            notify({"type": "preview", "original": image, "visuals": visuals, "data": data,
                    "raw_depth": raw.get("aligned_m"), "progress": 100, "message": "Fotoğraf tamamlandı."})
        else:
            capture = video_capture(path)
            fps = float(capture.get(cv2.CAP_PROP_FPS))
            if not math.isfinite(fps) or fps <= 0 or fps > 240:
                raise ValueError("Videonun kare hızı okunamadı veya desteklenmiyor (0–240 FPS).")
            expected = max(0, int(capture.get(cv2.CAP_PROP_FRAME_COUNT)))
            report.update(source_fps=fps, expected_frames=expected,
                          timing_note="Çıktı sabit FPS kullanır; değişken kare süreleri ve ses korunmaz.")
            if report["video_depth_arrays_saved"]:
                (output / "depth_arrays").mkdir()
            last_preview = 0
            # Satır bazlı kayıt: uzun videolarda bütün sonuçlar RAM'de birikmez.
            with (output / "frames.jsonl").open("w", encoding="utf-8") as records:
                while True:
                    check_cancel(cancel)
                    ok, frame = capture.read()
                    if not ok:
                        break
                    if not writers:
                        width, height = video_size(frame.shape[1], frame.shape[0])
                        report.update(source_width=frame.shape[1], source_height=frame.shape[0],
                                      output_width=width, output_height=height)
                        for name in names:
                            writer = cv2.VideoWriter(str(output / f"{name}.mp4"), cv2.VideoWriter_fourcc(*"mp4v"), fps, (width, height))
                            writers[name] = writer
                            if not writer.isOpened():
                                raise RuntimeError("Sonuç videosu oluşturulamadı. Klasör iznini ve boş disk alanını kontrol edin.")
                    frame = cv2.resize(frame, (width, height), interpolation=cv2.INTER_AREA)
                    image = Image.fromarray(cv2.cvtColor(frame, cv2.COLOR_BGR2RGB))
                    data, visuals, raw = models.predict(image, confidence, cancel)
                    check_cancel(cancel)
                    index = report["processed_frames"]
                    for name, visual in visuals.items():
                        writers[name].write(cv2.cvtColor(np.asarray(visual), cv2.COLOR_RGB2BGR))
                    if raw and report["video_depth_arrays_saved"]:
                        np.savez_compressed(output / "depth_arrays" / f"{index:07d}.npz", **raw)
                    records.write(json.dumps({"frame": index, "time_seconds": index / fps, **data}, ensure_ascii=False, allow_nan=False) + "\n")
                    report["processed_frames"] += 1
                    if perf_counter() - last_preview >= 0.25 or index == 0:
                        last_preview = perf_counter()
                        notify({"type": "preview", "original": image, "visuals": visuals, "data": data,
                                "raw_depth": raw.get("aligned_m"),
                                "progress": min(99, 100 * (index + 1) / expected) if expected else None,
                                "message": f"Video işleniyor · {index + 1}" + (f" / {expected} kare" if expected else " kare")})
            if report["processed_frames"] == 0:
                raise ValueError("Videodan görüntü okunamadı.")
            # Final kareyi de göster; klibin kısa olması UI güncellemesini atlamamalı.
            notify({"type": "preview", "original": image, "visuals": visuals, "data": data,
                    "raw_depth": raw.get("aligned_m"), "progress": 100, "message": "Video tamamlandı."})
            if expected and report["processed_frames"] < expected - 1:
                report["status"] = "incomplete"
                report["warning"] = "Video beklenenden erken sona erdi; okunabilen kareler kaydedildi."
        if report["status"] == "running":
            report["status"] = "complete"
    except Cancelled:
        report["status"] = "cancelled"
    except Exception as error:
        report.update(status="error", error=str(error))
        raise
    finally:
        if capture is not None:
            capture.release()
        for writer in writers.values():
            writer.release()
        report["elapsed_seconds"] = perf_counter() - started
        write_json(output / "report.json", report)
    return output, report
