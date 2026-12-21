"""ROD resmi arşivini denetler; görsel kararlara dayalı birleşik aday hazırlar."""
import argparse
from collections import Counter, defaultdict
import csv
import hashlib
import io
import json
import math
from pathlib import Path, PurePosixPath
import random
import re
from zipfile import ZipFile

from PIL import Image, ImageDraw
import yaml

from prepare_coco17 import digest

SOURCE = 'https://walksentry.com/dataset'
ARCHIVE_URL = 'https://www.kaggle.com/api/v1/datasets/download/abtinzandi/obstacle-detection-dataset'
PREFIX = 'ROD-Dataset/dataset/'
SOURCE_NAMES = ('Bike', 'Building', 'Car', 'Person', 'Stairs', 'Traffic sign',
                'Electrical Pole', 'Road', 'Motorcycle', 'Dustbin', 'Dog', 'Manhole',
                'Tree', 'Guard rail', 'Pedestrian crosswalk', 'Truck', 'Bus', 'Bench',
                'Traffic Cone', 'Fire hydrant', 'Teraffic Barrel', 'Plant Pot',
                'Electrical Box', 'Chair', 'Bicycle Rack')
SPLITS = ('train', 'val', 'test')
SOURCE_SPLIT = {'train': 'train', 'val': 'valid', 'test': 'test'}
TARGETS = {'Stairs': 'stairs', 'Guard rail': 'barrier', 'Manhole': 'open manhole'}
MAPPING = {'Bike': 'bicycle', 'Car': 'car', 'Person': 'person', 'Electrical Pole': 'pole',
           'Motorcycle': 'motorcycle', 'Dustbin': 'trash can', 'Dog': 'dog', 'Tree': 'tree',
           'Pedestrian crosswalk': 'crosswalk', 'Truck': 'truck', 'Bus': 'bus',
           'Traffic Cone': 'traffic cone', 'Fire hydrant': 'fire hydrant', 'Chair': 'chair'}


def group_name(value):
    stem = Path(value).name.lower().split('.rf.')[0]
    stem = re.sub(r'\.(jpg|jpeg|png|heic|heif)$', '', stem)
    stem = re.sub(r'[_-](jpg|jpeg|png|heic|heif)$', '', stem)
    return stem


def read_labels(content):
    boxes = []
    for line in content.decode('utf-8-sig').splitlines():
        if not line.strip():
            continue
        fields = line.split()
        class_id = int(fields[0]); values = tuple(map(float, fields[1:]))
        if not 0 <= class_id < len(SOURCE_NAMES) or not all(math.isfinite(v) for v in values):
            raise ValueError('invalid class/coordinate')
        if len(values) == 4:
            x, y, w, h = values
            if min(w, h) <= 0:
                raise ValueError('non-positive box')
            left, top, right, bottom = x-w/2, y-h/2, x+w/2, y+h/2
            geometry = 'bbox'
        elif len(values) >= 6 and len(values) % 2 == 0:
            xs, ys = values[::2], values[1::2]
            left, top, right, bottom = min(xs), min(ys), max(xs), max(ys)
            geometry = 'polygon'
        else:
            raise ValueError('invalid geometry length')
        if min(left, top) < -0.01 or max(right, bottom) > 1.01:
            raise ValueError('box outside image')
        l, t, r, b = max(0, left), max(0, top), min(1, right), min(1, bottom)
        if r <= l or b <= t:
            raise ValueError('degenerate geometry')
        boxes.append({'source_id': class_id, 'name': SOURCE_NAMES[class_id],
                      'box': ((l+r)/2, (t+b)/2, r-l, b-t), 'source_geometry': geometry,
                      'source_coordinates': values, 'clipped': (l,t,r,b) != (left,top,right,bottom)})
    return boxes

def source_inventory(archive):
    config = yaml.safe_load(archive.read(PREFIX + 'data.yaml'))
    if tuple(config['names']) != SOURCE_NAMES or config['nc'] != len(SOURCE_NAMES):
        raise ValueError('unexpected ROD taxonomy')
    rename = {r['new_stem']: r for r in csv.DictReader(io.StringIO(archive.read(PREFIX + 'rename_map.csv').decode('utf-8-sig')))}
    files = set(archive.namelist())
    records = {}
    report = {}
    for split, source_split in SOURCE_SPLIT.items():
        path = PREFIX + source_split + '/images/'
        images = sorted(n for n in files if n.startswith(path) and n.lower().endswith(('.jpg', '.jpeg', '.png')))
        image_counts, box_counts, errors = Counter(), Counter(), {}
        raw_counts, geometries = Counter(), Counter()
        split_records = []
        for image in images:
            stem = PurePosixPath(image).stem
            label = PREFIX + source_split + '/labels/' + stem + '.txt'
            try:
                original = rename[stem]
                if original['split'] != source_split:
                    raise ValueError('rename split mismatch')
                label_data = archive.read(label)
                for line in label_data.decode('utf-8-sig').splitlines():
                    if line.strip():
                        raw_counts[SOURCE_NAMES[int(line.split()[0])]] += 1
                boxes = read_labels(label_data)
            except (ValueError, KeyError) as exc:
                errors[stem] = str(exc)
                continue
            box_counts.update(b['name'] for b in boxes)
            geometries.update(b['source_geometry'] for b in boxes)
            geometries['clipped'] += sum(b['clipped'] for b in boxes)
            image_counts.update({b['name'] for b in boxes})
            split_records.append({'id': stem, 'image': image, 'label': label, 'source_split': source_split,
                                  'original_name': original['old_stem'], 'group': group_name(original['old_stem']),
                                  'boxes': boxes, 'source_label_sha256': hashlib.sha256(label_data).hexdigest()})
        labels = {PurePosixPath(n).stem for n in files if n.startswith(PREFIX + source_split + '/labels/') and n.endswith('.txt')}
        report[split] = {'source_images': len(images), 'source_label_files': len(labels),
                         'image_counts': {n: image_counts[n] for n in SOURCE_NAMES},
                         'box_counts': {n: box_counts[n] for n in SOURCE_NAMES}, 'raw_box_counts': dict(raw_counts), 'geometries': dict(geometries), 'errors': errors,
                         'orphan_labels': sorted(labels - {PurePosixPath(n).stem for n in images})}
        records[split] = split_records
    return records, report


def image_thumbnail(archive, record, name):
    with Image.open(io.BytesIO(archive.read(record['image']))) as source:
        image = source.convert('RGB')
    color = '#ffff00'
    width, height = image.size
    draw = ImageDraw.Draw(image)
    for index, obj in enumerate(record['boxes']):
        if obj['name'] != name:
            continue
        x, y, w, h = obj['box']
        coords = ((x-w/2)*width, (y-h/2)*height, (x+w/2)*width, (y+h/2)*height)
        draw.rectangle(coords, outline=color, width=max(2, width//250))
        draw.text((coords[0], coords[1]), str(index), fill=color, stroke_width=1, stroke_fill='black')
    image.thumbnail((310, 228))
    return image


def review_sheets(archive, records, output):
    output.mkdir(parents=True, exist_ok=True)
    selection = {}
    for name in TARGETS:
        selection[name] = {}
        for split in SPLITS:
            # Manhole durumu kaynak etikette yok; daha fazla gözden geçirme örneği ayır.
            quota = ({'train': 84, 'val': 36, 'test': 36} if name == 'Manhole' else
                     {'train': 60, 'val': 20, 'test': 20})[split]
            candidates = [r for r in records[split] if any(b['name'] == name for b in r['boxes'])]
            if name == 'Manhole':
                candidates = [r for r in candidates if sum(b['name'] == name for b in r['boxes']) == 1]
            else:
                # İncelenmemiş rögar durumunu arka plan olarak kullanma.
                candidates = [r for r in candidates if all(b['name'] != 'Manhole' for b in r['boxes'])]
            candidates = sorted(candidates, key=lambda r: r['id'])
            unique = {}
            for r in candidates:
                unique.setdefault(r['group'], r)
            candidates = list(unique.values())
            rng = random.Random(42)
            selected = rng.sample(candidates, min(quota, len(candidates)))
            selection[name][split] = selected
            for start in range(0, len(selected), 12):
                sheet = Image.new('RGB', (960, 1000), '#202020')
                overlay = ImageDraw.Draw(sheet)
                for i, r in enumerate(selected[start:start+12]):
                    image = image_thumbnail(archive, r, name)
                    row, col = divmod(i, 3)
                    x, y = col * 320 + 5, row * 250 + 3
                    sheet.paste(image, (x, y))
                    overlay.text((x, y+230), f'{r["id"]} ({split})', fill='white')
                sheet.save(output / f'{name.lower().replace(" ", "-")}-{split}-{start//12:02}.jpg', quality=95)
    (output / 'selection.json').write_text(json.dumps(selection, indent=2), encoding='utf-8')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--archive', type=Path, required=True)
    parser.add_argument('--audit', type=Path, required=True)
    args = parser.parse_args()
    with ZipFile(args.archive) as archive:
        records, report = source_inventory(archive)
        args.audit.mkdir(parents=True, exist_ok=True)
        groups = defaultdict(set)
        for split, values in records.items():
            for record in values:
                groups[record['group']].add(split)
        audit = {'archive_sha256': digest(args.archive), 'splits': report,
                 'cross_split_original_groups': {g: sorted(s) for g, s in groups.items() if len(s) > 1}}
        (args.audit / 'inventory.json').write_text(json.dumps(audit, indent=2), encoding='utf-8')
        # Karar sayfalarında yalnız en yüksek öncelikli kaynak bölmedeki kopya aday olsun.
        eligible = {s: [r for r in records[s] if s == max(groups[r['group']], key=SPLITS.index)] for s in SPLITS}
        review_sheets(archive, eligible, args.audit)
        print({s: {'images': d['source_images'], 'boxes': sum(d['box_counts'].values()), 'errors': len(d['errors'])} for s, d in report.items()}, flush=True)
        print('cross split original groups', len(audit['cross_split_original_groups']), flush=True)


if __name__ == '__main__':
    main()
