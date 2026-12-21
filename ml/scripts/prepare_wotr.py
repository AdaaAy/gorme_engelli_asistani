"""WOTR VOC kaynak denetimi ve COCO17 ile sürümlü aday küme oluşturma."""
import argparse
from collections import Counter, defaultdict
import json
import math
from pathlib import Path
import random
import shutil
import xml.etree.ElementTree as ET

from PIL import Image, ImageChops, ImageDraw, ImageStat

from prepare_coco17 import digest

SOURCE = 'https://github.com/kxzr/WOTR'
ARCHIVE = 'https://drive.google.com/file/d/11Idy50HhzedOXxpxYuoecfqMNHGcxVfj/view'
# COCO17 kimlikleri korunur. roadblock örnekleri taş babalar içerir; bariyer için kaynak yok.
NEW_NAMES = ('pole', 'bollard', 'trash can', 'traffic cone', 'tree', 'crosswalk')
MAPPING = {
    'person': 'person', 'pedestrian': 'person', 'bicycle': 'bicycle', 'car': 'car',
    'motorcycle': 'motorcycle', 'bus': 'bus', 'truck': 'truck',
    'red_light': 'traffic light', 'green_light': 'traffic light',
    'fire_hydrant': 'fire hydrant', 'dog': 'dog',
    'pole': 'pole', 'warning_column': 'bollard', 'ashcan': 'trash can',
    'roadblock': 'bollard', 'reflective_cone': 'traffic cone',
    'tree': 'tree', 'crosswalk': 'crosswalk',
}
AMBIGUOUS = {'warning_column', 'roadblock', 'red_light', 'green_light', 'sign', 'tricycle'}
SPLITS = ('train', 'val', 'test')


def read_voc(path):
    root = ET.parse(path).getroot()
    width = int(root.findtext('size/width'))
    height = int(root.findtext('size/height'))
    if min(width, height) <= 0:
        raise ValueError('invalid image size')
    objects = []
    for obj in root.findall('object'):
        name = obj.findtext('name').strip()
        box = obj.find('bndbox')
        coords = tuple(float(box.findtext(key)) for key in ('xmin', 'ymin', 'xmax', 'ymax'))
        if not all(math.isfinite(x) for x in coords):
            raise ValueError('non-finite box')
        xmin, ymin, xmax, ymax = coords
        # Pascal VOC uses 1-based inclusive edges; boundary zero also occurs in exports.
        left, top = max(0, xmin - 1), max(0, ymin - 1)
        right, bottom = min(width, xmax), min(height, ymax)
        if right <= left or bottom <= top:
            raise ValueError(f'invalid box {coords}')
        objects.append({'name': name, 'bbox': coords,
                        'yolo': ((left + right)/(2*width), (top + bottom)/(2*height),
                                 (right-left)/width, (bottom-top)/height),
                        'difficult': obj.findtext('difficult', '0'),
                        'truncated': obj.findtext('truncated', '0')})
    return width, height, objects, Path(root.findtext('filename')).name.lower()


def inventory(root):
    annotations = {p.stem: p for p in (root / 'Annotations').glob('*.xml')}
    images = {p.stem: p for p in (root / 'JPEGImages').iterdir() if p.is_file()}
    result = {}
    seen = set()
    for split in SPLITS:
        ids = [line.split()[0] for line in (root / 'ImageSets' / 'Main' / f'{split}.txt').read_text(encoding='utf-8-sig').splitlines() if line.strip()]
        if len(ids) != len(set(ids)) or seen.intersection(ids):
            raise ValueError(f'duplicate source split IDs: {split}')
        seen.update(ids)
        counts, boxes, errors = Counter(), Counter(), {}
        records = []
        for image_id in ids:
            try:
                annotation, image = annotations[image_id], images[image_id]
                width, height, objects, original_name = read_voc(annotation)
            except (KeyError, ValueError, ET.ParseError, AttributeError, TypeError) as exc:
                errors[image_id] = str(exc)
                continue
            names = {o['name'] for o in objects}
            counts.update(names)
            boxes.update(o['name'] for o in objects)
            records.append({'id': image_id, 'annotation': annotation, 'image': image,
                            'size': (width, height), 'objects': objects, 'original_name': original_name})
        result[split] = {'source_images': len(ids), 'records': records,
                         'image_counts': dict(counts), 'box_counts': dict(boxes), 'errors': errors}
    return result


def contact_sheet(records, name, output):
    sheet = Image.new('RGB', (1000, 900), '#202020')
    draw = ImageDraw.Draw(sheet)
    for i, record in enumerate(records):
        with Image.open(record['image']) as source:
            image = source.convert('RGB')
            image.thumbnail((315, 205))
        overlay = ImageDraw.Draw(image)
        for obj in record['objects']:
            if obj['name'] != name:
                continue
            x, y, w, h = obj['yolo']
            overlay.rectangle(((x-w/2)*image.width, (y-h/2)*image.height,
                               (x+w/2)*image.width, (y+h/2)*image.height), outline='yellow', width=2)
        col, row = i % 3, i // 3
        x, y = col * 333 + 8, row * 225 + 4
        sheet.paste(image, (x, y))
        draw.text((x, y+207), record['id'], fill='white')
    sheet.save(output / f'{name}.jpg', quality=95)


def select(records, quota):
    candidates = defaultdict(list)
    targets = {}
    for record in records:
        present = {MAPPING[o['name']] for o in record['objects'] if o['name'] in MAPPING}
        targets[record['id']] = present
        for name in present.intersection(NEW_NAMES):
            candidates[name].append(record)
    counts = Counter()
    chosen = {}
    rng = random.Random(42)
    for name in sorted(NEW_NAMES, key=lambda n: (len(candidates[n]), n)):
        pool = sorted(candidates[name], key=lambda r: r['id'])
        rng.shuffle(pool)
        for record in pool:
            if counts[name] >= quota:
                break
            if record['id'] not in chosen:
                chosen[record['id']] = record
                counts.update(targets[record['id']])
    return list(chosen.values())

def difference_hash(path):
    with Image.open(path) as image:
        pixels = list(image.convert('L').resize((9, 8)).get_flattened_data())
    return sum((pixels[row*9+col] > pixels[row*9+col+1]) << (row*8+col)
               for row in range(8) for col in range(8))


def near_match(value, earlier):
    return next((filename for other, filename in earlier if (value ^ other).bit_count() <= 5), None)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--wotr', type=Path, required=True)
    parser.add_argument('--coco', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--inventory', type=Path, required=True)
    parser.add_argument('--archive', type=Path)
    parser.add_argument('--audit-only', action='store_true')
    parser.add_argument('--train-quota', type=int, default=50)
    parser.add_argument('--val-quota', type=int, default=15)
    parser.add_argument('--test-quota', type=int, default=15)
    args = parser.parse_args()
    quotas = {split: getattr(args, split + '_quota') for split in SPLITS}
    if min(quotas.values()) < 1:
        parser.error('Positive quotas required')
    source = inventory(args.wotr)
    args.inventory.mkdir(parents=True, exist_ok=True)
    report = {split: {key: value for key, value in data.items() if key != 'records'} for split, data in source.items()}
    (args.inventory / 'inventory.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
    print(json.dumps(report, indent=2), flush=True)
    for name in sorted(NEW_NAMES + tuple(AMBIGUOUS)):
        labels = {label for label, target in MAPPING.items() if target == name} | {name}
        candidates = [r for r in source['train']['records'] if any(o['name'] in labels for o in r['objects'])]
        if candidates:
            selected = random.Random(42).sample(candidates, min(12, len(candidates)))
            for label in labels:
                if any(any(o['name'] == label for o in r['objects']) for r in selected):
                    contact_sheet(selected, label, args.inventory)
    if args.audit_only:
        return
    coco = json.loads((args.coco / 'manifest.json').read_text())
    names = [c['name'] for c in coco['classes']] + list(NEW_NAMES)
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    all_records = {}
    # Hold-out priority prevents a duplicate in training/validation from leaking into test.
    hashes = set()
    used_group_names = set()
    earlier_hashes = []
    original_priority = {}
    source_by_name = defaultdict(list)
    for split in SPLITS:
        for record in source[split]['records']:
            original_priority[record['original_name']] = split
            source_by_name[record['original_name']].append((split, record))
        if split + '2017' in coco['splits']:
            for record in coco['splits'][split + '2017']['images']:
                original_priority[record['file'].lower()] = split
    for split in reversed(SPLITS):
        image_dir, label_dir = output / 'images' / split, output / 'labels' / split
        image_dir.mkdir(parents=True); label_dir.mkdir(parents=True)
        records = []
        rejected = []
        split_hashes = []
        counts, boxes = Counter(), Counter()
        existing_split = split + '2017'
        if existing_split in coco['splits']:
            for rec in coco['splits'][existing_split]['images']:
                source_img = args.coco / 'images' / existing_split / rec['file']
                source_label = args.coco / 'labels' / existing_split / (source_img.stem+'.txt')
                if digest(source_img) != rec['image_sha256'] or digest(source_label) != rec['label_sha256']:
                    raise ValueError(f'COCO hash mismatch {rec["id"]}')
                group_name = rec['file'].lower()
                if original_priority[group_name] != split or group_name in used_group_names or rec['image_sha256'] in hashes:
                    rejected.append({'id': rec['id'], 'source': 'COCO', 'reason': 'original_name_or_hash_overlap'})
                    continue
                image_dhash = difference_hash(source_img)
                match = near_match(image_dhash, earlier_hashes)
                if match:
                    rejected.append({'id': rec['id'], 'source': 'COCO', 'reason': 'near_duplicate', 'match': match})
                    continue
                split_hashes.append((image_dhash, rec['file']))
                used_group_names.add(group_name)
                hashes.add(rec['image_sha256'])
                filename = 'coco_' + rec['file']
                shutil.copyfile(source_img, image_dir / filename)
                label_path = label_dir / (Path(filename).stem + '.txt')
                lines = source_label.read_text().splitlines()
                additions = []
                for source_split, wotr in source_by_name[group_name]:
                    if source_split != split:
                        continue
                    with Image.open(source_img) as original, Image.open(wotr['image']) as other:
                        if original.size != other.size or original.size != wotr['size']:
                            continue
                        difference = ImageChops.difference(original.convert('RGB'), other.convert('RGB'))
                        if max(ImageStat.Stat(difference).mean) > 10:
                            continue
                    if (difference_hash(wotr['image']) ^ image_dhash).bit_count() > 5:
                        continue
                    extra = [obj for obj in wotr['objects'] if MAPPING.get(obj['name']) in NEW_NAMES]
                    for obj in extra:
                        lines.append(f"{names.index(MAPPING[obj['name']])} " + ' '.join(f'{v:.8f}' for v in obj['yolo']))
                    additions.append({'id': wotr['id'], 'source_url': ARCHIVE,
                                      'image_sha256': digest(wotr['image']),
                                      'annotation_sha256': digest(wotr['annotation']), 'objects': extra})
                    break
                label_path.write_text('\n'.join(lines) + '\n', encoding='utf-8')
                labels = [names[int(line.split()[0])] for line in lines]
                boxes.update(labels); counts.update(set(labels))
                records.append({**rec, 'file': filename, 'source': 'COCO', 'source_split': existing_split,
                                'label_sha256': digest(label_path), 'wotr_additions': additions,
                                'review': 'pending_missing_new_targets'})
        eligible = [r for r in source[split]['records'] if original_priority[r['original_name']] == split and r['original_name'] not in used_group_names]
        candidates = select(eligible, quotas[split])
        for record in candidates:
            image_hash = digest(record['image'])
            if image_hash in hashes or record['original_name'] in used_group_names:
                rejected.append({'id': record['id'], 'reason': 'duplicate_sha256'})
                continue
            with Image.open(record['image']) as image:
                if image.size != record['size']:
                    rejected.append({'id': record['id'], 'reason': 'size_mismatch'})
                    continue
                image.verify()
            image_dhash = difference_hash(record['image'])
            match = near_match(image_dhash, earlier_hashes)
            if match:
                rejected.append({'id': record['id'], 'reason': 'near_duplicate', 'match': match})
                continue
            split_hashes.append((image_dhash, record['id']))
            lines = []
            labels = []
            for obj in record['objects']:
                if obj['name'] in MAPPING:
                    label = MAPPING[obj['name']]
                    labels.append(label)
                    lines.append(f'{names.index(label)} ' + ' '.join(f'{v:.8f}' for v in obj['yolo']))
            filename = 'wotr_' + record['id'] + record['image'].suffix.lower()
            label_path = label_dir / (Path(filename).stem + '.txt')
            shutil.copyfile(record['image'], image_dir / filename)
            label_path.write_text('\n'.join(lines) + '\n', encoding='utf-8')
            hashes.add(image_hash)
            used_group_names.add(record['original_name'])
            counts.update(set(labels)); boxes.update(labels)
            records.append({'id': record['id'], 'file': filename, 'source': 'WOTR', 'source_split': split,
                            'source_url': ARCHIVE, 'license': 'repository MIT; original image terms pending',
                            'source_annotation_sha256': digest(record['annotation']), 'original_name': record['original_name'],
                            'image_sha256': image_hash, 'label_sha256': digest(label_path),
                            'original_objects': record['objects'], 'review': 'pending_geometry_and_missing_targets',
                            'ambiguous_source_labels': sorted({o['name'] for o in record['objects']} & AMBIGUOUS)})
        earlier_hashes.extend(split_hashes)
        all_records[split] = {'image_counts': {n: counts[n] for n in names},
                              'box_counts': {n: boxes[n] for n in names}, 'images': records, 'rejected': rejected}
    manifest = {'schema': 1, 'label_version': 'coco-wotr23-v1', 'seed': 42,
                'status': 'candidate_review_pending', 'source': SOURCE, 'archive': ARCHIVE, 'quotas': quotas, 'dedup': 'original filename, SHA256, dHash Hamming <= 5 across selected splits',
                'source_archive_sha256': digest(args.archive) if args.archive else None,
                'coco_manifest_sha256': digest(args.coco / 'manifest.json'), 'mapping': MAPPING,
                'classes': [{'id': i, 'name': name} for i, name in enumerate(names)], 'splits': all_records}
    (output / 'manifest.json').write_text(json.dumps(manifest, indent=2), encoding='utf-8')
    (output / 'candidate.yaml').write_text(f'path: {json.dumps(output.as_posix())}\ntrain: images/train\nval: images/val\ntest: images/test\nnames:\n' + ''.join(f'  {i}: {json.dumps(name)}\n' for i, name in enumerate(names)), encoding='utf-8')
    print({split: len(data['images']) for split, data in all_records.items()}, flush=True)


if __name__ == '__main__':
    main()
