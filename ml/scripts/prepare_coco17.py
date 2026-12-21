import json
import random
import shutil
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from argparse import ArgumentParser
import hashlib
from prepare_coco import load_annotations, yolo_box, CATEGORY_IDS, NAMES, download, SOURCE

TARGET_IDS = (0, 1, 2, 3, 5, 7, 9, 10, 11, 14, 15, 16, 28, 56, 57, 58, 67)
TARGET = {CATEGORY_IDS[old]: new for new, old in enumerate(TARGET_IDS)}


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def prepare(cache, pilot, output, split, quota):
    data, source_hash = load_annotations(cache, split)
    annotations = defaultdict(list)
    for item in data['annotations']:
        annotations[item['image_id']].append(item)
    candidates = defaultdict(list)
    images = {i['id']: i for i in data['images']}
    classes = {}
    for image_id, items in annotations.items():
        if any(a['iscrowd'] for a in items):
            continue
        selected = [a for a in items if a['category_id'] in TARGET]
        if selected:
            try:
                for a in selected:
                    yolo_box(a, images[image_id])
            except ValueError:
                continue
            classes[image_id] = {TARGET[a['category_id']] for a in selected}
            for cls in classes[image_id]:
                candidates[cls].append(image_id)
    rng = random.Random(42)
    counts = Counter()
    chosen = set()
    for cls in sorted(range(17), key=lambda c: len(candidates[c])):
        pool = sorted(candidates[cls]); rng.shuffle(pool)
        for image_id in pool:
            if counts[cls] >= quota:
                break
            if image_id not in chosen:
                chosen.add(image_id)
                counts.update(classes[image_id])
        if counts[cls] < quota:
            raise ValueError(f'{split}: class {cls} unavailable')
    boxes = Counter()
    records = []
    image_dir = output / 'images' / split
    label_dir = output / 'labels' / split
    image_dir.mkdir(parents=True, exist_ok=True)
    label_dir.mkdir(parents=True, exist_ok=True)

    def write_image(image_id):
        image = images[image_id]
        name = f'{image_id:012d}.jpg'
        destination = image_dir / name
        cached = pilot / 'images' / split / name
        if cached.exists() and not destination.exists():
            shutil.copyfile(cached, destination)
        download(f'{SOURCE}/{split}/{name}', destination)
        lines = []
        local = Counter()
        for item in annotations[image_id]:
            if item['category_id'] in TARGET:
                cls = TARGET[item['category_id']]
                lines.append(f'{cls} ' + yolo_box(item, image).split(' ', 1)[1])
                local[cls] += 1
        label = label_dir / f'{image_id:012d}.txt'
        label.write_text('\n'.join(lines) + '\n', encoding='utf-8')
        return ({**{key: image.get(key) for key in ('id', 'license', 'coco_url', 'flickr_url')},
                 'file': name, 'image_sha256': digest(destination), 'label_sha256': digest(label),
                 'review': 'pending'}, local)

    print(f'{split}: {len(chosen)} selected; downloading', flush=True)
    with ThreadPoolExecutor(max_workers=8) as pool:
        for record, local in pool.map(write_image, sorted(chosen)):
            records.append(record)
            boxes.update(local)
    return {'annotation_sha256': source_hash, 'licenses': data['licenses'], 'images': records,
            'image_counts': {NAMES[old]: counts[i] for i, old in enumerate(TARGET_IDS)},
            'box_counts': {NAMES[old]: boxes[i] for i, old in enumerate(TARGET_IDS)}}


def main():
    parser = ArgumentParser(description='17 hedefli COCO veri hazırlama')
    parser.add_argument('--cache', type=Path, required=True)
    parser.add_argument('--pilot', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--train-quota', type=int, default=50)
    parser.add_argument('--val-quota', type=int, default=15)
    args = parser.parse_args()
    if min(args.train_quota, args.val_quota) < 1:
        parser.error('Kotalar pozitif olmalı')
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    splits = {split: prepare(args.cache, args.pilot, output, split, quota)
              for split, quota in [('train2017', args.train_quota), ('val2017', args.val_quota)]}
    train, val = splits.values()
    for key in ('id', 'image_sha256'):
        if {x[key] for x in train['images']} & {x[key] for x in val['images']}:
            raise ValueError(f'Split overlap: {key}')
    names = [NAMES[i] for i in TARGET_IDS]
    manifest = {'schema': 1, 'label_version': 'coco17-v1', 'seed': 42,
                'source': SOURCE, 'crowd_policy': 'exclude-entire-image',
                'review': 'pending', 'classes': [{'id': i, 'name': name, 'coco_category_id': CATEGORY_IDS[old]}
                    for i, (name, old) in enumerate(zip(names, TARGET_IDS))], 'splits': splits}
    (output / 'manifest.json').write_text(json.dumps(manifest, indent=2), encoding='utf-8')
    (output / 'dataset.yaml').write_text(f'path: {json.dumps(output.as_posix())}\ntrain: images/train2017\nval: images/val2017\nnames:\n' + ''.join(f'  {i}: {json.dumps(name)}\n' for i, name in enumerate(names)), encoding='utf-8')
    print(json.dumps({s: {k: v[k] for k in ('image_counts', 'box_counts')} for s, v in splits.items()}, indent=2))


if __name__ == '__main__':
    main()
