"""COCO 2017 kutularından tekrarlanabilir küçük bir YOLO pilotu hazırlar.

Yalnız Python standart kütüphanesini kullanır. Resmî COCO adreslerinden indirir;
eğitim çalıştırmaz. Çıktılar varsayılan olarak git dışında ml/datasets/ altında.
"""

import argparse
from collections import Counter, defaultdict
import hashlib
import json
import math
from pathlib import Path
import random
import shutil
from urllib.request import urlopen
import zipfile


ROOT = Path(__file__).resolve().parents[1]
SOURCE = "http://images.cocodataset.org"
ANNOTATIONS_URL = f"{SOURCE}/annotations/annotations_trainval2017.zip"
# COCO category_id değerleri kesintilidir; YOLO kimliği bu listedeki sıradır.
CATEGORY_IDS = (
    1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 14, 15, 16, 17, 18, 19,
    20, 21, 22, 23, 24, 25, 27, 28, 31, 32, 33, 34, 35, 36, 37, 38,
    39, 40, 41, 42, 43, 44, 46, 47, 48, 49, 50, 51, 52, 53, 54, 55,
    56, 57, 58, 59, 60, 61, 62, 63, 64, 65, 67, 70, 72, 73, 74, 75,
    76, 77, 78, 79, 80, 81, 82, 84, 85, 86, 87, 88, 89, 90,
)
NAMES = (
    "person,bicycle,car,motorcycle,airplane,bus,train,truck,boat,traffic light,"
    "fire hydrant,stop sign,parking meter,bench,bird,cat,dog,horse,sheep,cow,"
    "elephant,bear,zebra,giraffe,backpack,umbrella,handbag,tie,suitcase,frisbee,"
    "skis,snowboard,sports ball,kite,baseball bat,baseball glove,skateboard,"
    "surfboard,tennis racket,bottle,wine glass,cup,fork,knife,spoon,bowl,banana,"
    "apple,sandwich,orange,broccoli,carrot,hot dog,pizza,donut,cake,chair,couch,"
    "potted plant,bed,dining table,toilet,tv,laptop,mouse,remote,keyboard,"
    "cell phone,microwave,oven,toaster,sink,refrigerator,book,clock,vase,"
    "scissors,teddy bear,hair drier,toothbrush"
).split(",")
CLASS_MAP = dict(zip(CATEGORY_IDS, range(80), strict=True))


def download(url, target):
    """Yarım indirmeyi tamamlanmış dosya olarak kullanma."""
    if target.is_file():
        return
    target.parent.mkdir(parents=True, exist_ok=True)
    partial = target.with_suffix(target.suffix + ".part")
    print(f"İndiriliyor: {url}", flush=True)
    with urlopen(url, timeout=60) as response, partial.open("wb") as output:
        shutil.copyfileobj(response, output)
        expected = response.headers.get("Content-Length")
        if expected is not None and output.tell() != int(expected):
            raise OSError(f"Eksik indirme: {url}")
    partial.replace(target)


def load_annotations(cache, split):
    target = cache / "annotations" / f"instances_{split}.json"
    if not target.exists():
        archive = cache / "annotations_trainval2017.zip"
        download(ANNOTATIONS_URL, archive)
        with zipfile.ZipFile(archive) as source:
            # Arşivin tamamını açma; yalnız bilinen dosyayı kopyala.
            target.parent.mkdir(parents=True, exist_ok=True)
            partial = target.with_suffix(".json.part")
            with source.open(f"annotations/{target.name}") as src, partial.open("wb") as dst:
                shutil.copyfileobj(src, dst)
            partial.replace(target)
    with target.open("rb") as source:
        digest = hashlib.file_digest(source, "sha256").hexdigest()
    with target.open(encoding="utf-8") as source:
        data = json.load(source)
    categories = {item["id"]: item["name"] for item in data["categories"]}
    if categories != dict(zip(CATEGORY_IDS, NAMES, strict=True)):
        raise ValueError("COCO 80 sınıf sözleşmesiyle uyuşmayan etiket dosyası.")
    return data, digest


def yolo_box(annotation, image):
    x, y, width, height = annotation["bbox"]
    iw, ih = image["width"], image["height"]
    if not all(math.isfinite(v) for v in (x, y, width, height, iw, ih)):
        raise ValueError("Sonlu olmayan kutu veya görüntü boyutu.")
    if min(iw, ih, width, height) <= 0:
        raise ValueError("Sıfır veya negatif kutu/görüntü boyutu.")
    left, top = max(0, x), max(0, y)
    right, bottom = min(iw, x + width), min(ih, y + height)
    if right <= left or bottom <= top:
        raise ValueError("Görüntü dışında kalan kutu.")
    values = ((left + right) / (2 * iw), (top + bottom) / (2 * ih),
              (right - left) / iw, (bottom - top) / ih)
    return f"{CLASS_MAP[annotation['category_id']]} " + " ".join(f"{v:.8f}" for v in values)


def select_images(data, limit, seed):
    annotations = defaultdict(list)
    for item in data["annotations"]:
        annotations[item["image_id"]].append(item)
    # YOLO kutu biçiminde crowd ignore maskesi yok. Kalabalık bölgeleri sessizce
    # arka plana atmamak için bu pilotta ilgili görüntünün tamamını dışla.
    eligible = [image for image in sorted(data["images"], key=lambda x: x["id"])
                if not any(a.get("iscrowd", 0) for a in annotations[image["id"]])]
    random.Random(seed).shuffle(eligible)
    if limit > len(eligible):
        raise ValueError(f"İstenen {limit} görüntü için yalnız {len(eligible)} uygun aday var.")
    return eligible[:limit], annotations


def prepare_split(cache, output, split, limit, seed):
    data, digest = load_annotations(cache, split)
    images, annotations = select_images(data, limit, seed)
    counts = Counter()
    records = []
    for image in images:
        name = f"{image['id']:012d}.jpg"
        lines = []
        for annotation in annotations[image["id"]]:
            lines.append(yolo_box(annotation, image))
            counts[NAMES[CLASS_MAP[annotation["category_id"]]]] += 1
        image_path = output / "images" / split / name
        download(f"{SOURCE}/{split}/{name}", image_path)
        label_path = output / "labels" / split / Path(name).with_suffix(".txt")
        label_path.parent.mkdir(parents=True, exist_ok=True)
        label_path.write_text("\n".join(lines) + ("\n" if lines else ""), encoding="utf-8")
        records.append({"id": image["id"], "file": name, "license": image.get("license"),
                        "coco_url": image.get("coco_url"), "flickr_url": image.get("flickr_url")})
    return {"annotation_sha256": digest, "images": records,
            "boxes_per_class": {name: counts[name] for name in NAMES},
            "licenses": data.get("licenses", [])}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cache", type=Path, default=ROOT / "datasets" / "coco-cache")
    parser.add_argument("--output", type=Path, default=ROOT / "datasets" / "coco-pilot")
    parser.add_argument("--train-count", type=int, default=200)
    parser.add_argument("--val-count", type=int, default=50)
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()
    if min(args.train_count, args.val_count) <= 0:
        parser.error("Eğitim ve doğrulama sayıları pozitif olmalı.")
    output = args.output.resolve()
    # Eski görüntülerin yeni alt kümeye fark edilmeden karışmasını önle.
    if output.exists():
        parser.error("Çıktı klasörü mevcut; yeni bir --output klasörü seçin.")
    output.mkdir(parents=True)
    report = {"schema": 1, "seed": args.seed, "source": ANNOTATIONS_URL,
              "purpose": "pipeline-pilot", "crowd_policy": "exclude-entire-image",
              "terms": "https://cocodataset.org/dataset/termsofuse.htm",
              "classes": [{"yolo_id": i, "coco_category_id": c, "name": NAMES[i]}
                          for i, c in enumerate(CATEGORY_IDS)], "splits": {}}
    for split, count in (("train2017", args.train_count), ("val2017", args.val_count)):
        report["splits"][split] = prepare_split(args.cache, output, split, count, args.seed)
    train_ids = {image["id"] for image in report["splits"]["train2017"]["images"]}
    val_ids = {image["id"] for image in report["splits"]["val2017"]["images"]}
    if train_ids & val_ids:
        raise ValueError("Eğitim/doğrulama görüntü kimlikleri çakışıyor.")
    (output / "manifest.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    config = (f"path: {json.dumps(output.as_posix(), ensure_ascii=False)}\n"
              "train: images/train2017\nval: images/val2017\nnames:\n")
    config += "".join(f"  {i}: {json.dumps(name)}\n" for i, name in enumerate(NAMES))
    (output / "dataset.yaml").write_text(config, encoding="utf-8")
    print(f"Hazır: {output / 'dataset.yaml'}", flush=True)


if __name__ == "__main__":
    main()
