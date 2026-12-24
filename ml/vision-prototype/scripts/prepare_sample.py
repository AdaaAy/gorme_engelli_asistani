"""Ultralytics paketindeki bus.jpg örneğini yerel deney klasörüne kopyalar."""
import importlib.util
import shutil
from importlib.metadata import version
from pathlib import Path

from common import ROOT, sha256, write_json


def main():
    spec = importlib.util.find_spec("ultralytics")
    if spec is None or spec.origin is None:
        raise RuntimeError("Once ultralytics paketini kurun.")
    source = Path(spec.origin).parent / "assets" / "bus.jpg"
    if not source.is_file():
        raise FileNotFoundError("Paket ornek gorseli bulunamadi. data/images icine kendi fotografinizi koyabilirsiniz.")
    target = ROOT / "data" / "images" / "bus.jpg"
    target.parent.mkdir(parents=True, exist_ok=True)
    if target.exists() and sha256(target) != sha256(source):
        raise FileExistsError("bus.jpg zaten var ve farkli; mevcut fotografin uzerine yazilmadi.")
    shutil.copyfile(source, target)
    write_json(ROOT / "reports" / "sample.json", {
        "source": "ultralytics/assets/bus.jpg (installed package)",
        "package_version": version("ultralytics"), "sha256": sha256(target),
        "purpose": "Yalnızca kurulum testi; POCO fotoğrafı değil ve gerçek mesafe etiketi yok.",
    })
    print("Ornek hazir: data/images/bus.jpg")


if __name__ == "__main__":
    main()
