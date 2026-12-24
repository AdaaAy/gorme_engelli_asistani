"""Dosya yolları ve kayıt işlemleri; modeller burada birleştirilmez."""
import hashlib
import json
import os
import sys
from datetime import datetime, timezone
from importlib.metadata import version
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
for stream in (sys.stdout, sys.stderr):
    if hasattr(stream, "reconfigure"):
        stream.reconfigure(encoding="utf-8")
os.environ.setdefault("YOLO_CONFIG_DIR", str(ROOT / ".cache" / "ultralytics"))
os.environ["YOLO_OFFLINE"] = "true"
os.environ.setdefault("HF_HOME", str(ROOT / ".cache" / "huggingface"))
os.environ.setdefault("HF_HUB_DISABLE_TELEMETRY", "1")


def write_json(path, value):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False, allow_nan=False), encoding="utf-8")


def sha256(path):
    with Path(path).open("rb") as handle:
        return hashlib.file_digest(handle, "sha256").hexdigest()


def versions():
    return {name: version(name) for name in (
        "torch", "torchvision", "ultralytics", "transformers", "opencv-python", "numpy", "Pillow"
    )}


def load_image(path):
    from PIL import Image, ImageOps
    path = Path(path).resolve()
    if not path.is_file():
        raise FileNotFoundError(f"Goruntu bulunamadi: {path}")
    with Image.open(path) as source:
        # Telefon fotoğraflarındaki EXIF yönünü iki modelde de aynı şekilde uygula.
        image = ImageOps.exif_transpose(source).convert("RGB")
    return image, {"path": str(path), "sha256": sha256(path),
                   "width": image.width, "height": image.height, "exif_orientation_applied": True}


def new_output(model_name, input_path, base=None):
    stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S_%fZ")
    directory = Path(base or ROOT / "outputs") / model_name / f"{Path(input_path).stem}_{stamp}"
    directory.mkdir(parents=True, exist_ok=False)
    return directory


def require_cuda():
    import torch
    if not torch.cuda.is_available():
        raise RuntimeError("CUDA kullanilamiyor. Once scripts/check_environment.py calistirin.")
    return torch.device("cuda:0")
