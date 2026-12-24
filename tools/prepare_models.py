"""Prepare YOLO and relative depth. Trained PP/PID models are built by export_sanpo.py."""
import hashlib
import urllib.request
from pathlib import Path

ROOT = Path("app/src/main/assets/models")


def verified(path, url, sha):
    path.parent.mkdir(exist_ok=True, parents=True)
    if not path.is_file() or hashlib.sha256(path.read_bytes()).hexdigest() != sha:
        temp = path.with_suffix(".part")
        urllib.request.urlretrieve(url, temp)
        if hashlib.sha256(temp.read_bytes()).hexdigest() != sha:
            raise ValueError(f"Unexpected file digest for {path}")
        temp.replace(path)


def main():
    verified(ROOT/"dav2-q8.onnx",
             "https://huggingface.co/onnx-community/depth-anything-v2-small/resolve/4472b7362082ad9968fee890ca0f1e5aca36b93d/onnx/model_quantized.onnx",
             "fcf51f1b230362b28690bb9d1809bf0431f29cad20534e3f589bd7285547f20d")
    verified(ROOT/"yolo26n-sem.onnx",
             "https://github.com/ultralytics/assets/releases/download/v8.4.0/yolo26n-sem.onnx",
             "7b3881f57103a42a14c40737885346f3349fa0387c9a4ecaa3cc348b3c0c4e9d")
    from split_models import prepare_stages
    prepare_stages(ROOT)
    for path in sorted(ROOT.iterdir()):
        print(path.name, hashlib.sha256(path.read_bytes()).hexdigest())


if __name__ == "__main__":
    main()
