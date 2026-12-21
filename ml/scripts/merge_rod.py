"""Görsel ROD kararlarını mevcut COCO+WOTR adayına ekler."""
import argparse
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
import hashlib
import io
import json
from pathlib import Path
import shutil
from zipfile import ZipFile

from PIL import Image, ImageOps

from prepare_coco17 import digest
from prepare_rod import (ARCHIVE_URL, MAPPING, SOURCE, SPLITS, TARGETS,
                         group_name, source_inventory)

NEW_NAMES = ('barrier', 'stairs', 'open manhole')
ACCEPTED = {'Guard rail': {'accept'}, 'Stairs': {'accept', 'merge_flight'},
            'Manhole': {'open', 'closed_negative'}}


def sha(data):
    return hashlib.sha256(data).hexdigest()


def perceptual_hashes(image_data):
    with Image.open(io.BytesIO(image_data)) as image:
        gray = image.convert('L').resize((9, 8))
    result = []
    for candidate in (gray, ImageOps.mirror(gray)):
        pixels = list(candidate.get_flattened_data())
        result.append(sum((pixels[r*9+c] > pixels[r*9+c+1]) << (r*8+c)
                          for r in range(8) for c in range(8)))
    return tuple(result)


def merge_flight(boxes):
    left = min(x-w/2 for x, y, w, h in boxes)
    top = min(y-h/2 for x, y, w, h in boxes)
    right = max(x+w/2 for x, y, w, h in boxes)
    bottom = max(y+h/2 for x, y, w, h in boxes)
    return ((left+right)/2, (top+bottom)/2, right-left, bottom-top)


def rod_labels(record, actions, names):
    required = {box['name'] for box in record['boxes']} & TARGETS.keys()
    if any(actions.get(name) not in ACCEPTED[name] for name in required):
        return None
    output = []
    flight = []
    for box in record['boxes']:
        name = box['name']
        if name in MAPPING:
            output.append((MAPPING[name], box['box']))
        elif name == 'Manhole':
            if actions[name] == 'open':
                output.append(('open manhole', box['box']))
        elif name == 'Stairs' and actions[name] == 'merge_flight':
            flight.append(box['box'])
        elif name in TARGETS:
            output.append((TARGETS[name], box['box']))
    if flight:
        output.append(('stairs', merge_flight(flight)))
    lines = [f'{names.index(name)} ' + ' '.join(f'{v:.8f}' for v in box) for name, box in output]
    return ('\n'.join(lines) + ('\n' if lines else '')).encode('utf-8')


def base_group(record):
    return group_name(record.get('original_name', record['file'].removeprefix('coco_')))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--archive', type=Path, required=True)
    parser.add_argument('--base', type=Path, required=True)
    parser.add_argument('--decisions', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    decisions = json.loads(args.decisions.read_text(encoding='utf-8'))
    source_hash = digest(args.archive)
    if source_hash != decisions['archive_sha256']:
        raise ValueError('review decisions belong to another archive')
    base = json.loads((args.base / 'manifest.json').read_text())
    names = [c['name'] for c in base['classes']] + list(NEW_NAMES)
    if len(names) != len(set(names)):
        raise ValueError('duplicate target names')
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    all_splits = {}
    seen_sha, seen_groups, earlier_hashes = set(), set(), []
    with ZipFile(args.archive) as archive:
        source, _ = source_inventory(archive)
        priority = defaultdict(set)
        for split in SPLITS:
            for record in source[split]:
                priority[record['group']].add(split)
            for record in base['splits'][split]['images']:
                priority[base_group(record)].add(split)
        for split in reversed(SPLITS):
            image_dir = output / 'images' / split
            label_dir = output / 'labels' / split
            image_dir.mkdir(parents=True); label_dir.mkdir(parents=True)
            accepted = []
            rejected = []
            counts, boxes = Counter(), Counter()
            current_hashes = []

            def inspect_base(record):
                image_path = args.base / 'images' / split / record['file']
                label_path = args.base / 'labels' / split / (image_path.stem + '.txt')
                image_data = image_path.read_bytes(); label_data = label_path.read_bytes()
                if sha(image_data) != record['image_sha256'] or sha(label_data) != record['label_sha256']:
                    raise ValueError(f'base hash mismatch {image_path}')
                return record, image_path, label_path, perceptual_hashes(image_data)

            def accept(record, group, image_hash, pair, source_name):
                if max(priority[group], key=SPLITS.index) != split:
                    reason = 'original_group_in_higher_source_split'
                elif image_hash in seen_sha or group in seen_groups:
                    reason = 'exact_or_original_group_duplicate'
                elif any((value ^ other).bit_count() <= 5 for value in pair for other, _ in earlier_hashes):
                    reason = 'near_duplicate_higher_split'
                elif source_name == 'ROD' and any((value ^ other).bit_count() <= 5 for value in pair for other, _ in current_hashes):
                    reason = 'near_duplicate_same_split_ROD'
                else:
                    seen_sha.add(image_hash); seen_groups.add(group)
                    current_hashes.append((pair[0], record['file']))
                    return True
                rejected.append({'id': record['id'], 'source': source_name, 'reason': reason})
                return False

            def copy_base(item):
                record, image_path, label_path = item
                shutil.copyfile(image_path, image_dir / record['file'])
                shutil.copyfile(label_path, label_dir / (image_path.stem + '.txt'))

            # Hashing and copying separate files can run concurrently; split decisions remain ordered.
            base_copies = []
            with ThreadPoolExecutor(max_workers=8) as pool:
                for rec, image_path, label_path, pair in pool.map(inspect_base, base['splits'][split]['images']):
                    if not accept(rec, base_group(rec), rec['image_sha256'], pair, rec['source']):
                        continue
                    base_copies.append((rec, image_path, label_path))
                    labels = [names[int(line.split()[0])] for line in label_path.read_text().splitlines()]
                    counts.update(set(labels)); boxes.update(labels)
                    accepted.append({**rec, 'review_new_rod_targets': 'pending'})
                list(pool.map(copy_base, base_copies))
            print(f'{split}: base {len(base_copies)}', flush=True)
            for rec in source[split]:
                decision = decisions['decisions'].get(rec['id'])
                if not decision or decision['split'] != split:
                    continue
                actions = decision['actions']
                if not any(action in ACCEPTED[name] for name, action in actions.items()):
                    continue
                label_data = rod_labels(rec, actions, names)
                if label_data is None:
                    rejected.append({'id': rec['id'], 'source': 'ROD', 'reason': 'unreviewed_priority_target'})
                    continue
                image_data = archive.read(rec['image']); image_hash = sha(image_data)
                with Image.open(io.BytesIO(image_data)) as image:
                    image.verify()
                pair = perceptual_hashes(image_data)
                filename = 'rod_' + Path(rec['image']).name
                record = {'id': rec['id'], 'file': filename, 'source': 'ROD', 'source_split': rec['source_split'],
                          'original_name': rec['original_name'], 'source_group': rec['group'], 'source_url': ARCHIVE_URL,
                          'license': 'ROD MIT; original collection terms pending', 'image_sha256': image_hash,
                          'label_sha256': sha(label_data), 'source_label_sha256': rec['source_label_sha256'],
                          'original_objects': rec['boxes'], 'priority_review': actions,
                          'review': 'priority_visual_review_complete_other_missing_targets_pending'}
                if not accept(record, rec['group'], image_hash, pair, 'ROD'):
                    continue
                (image_dir / filename).write_bytes(image_data)
                (label_dir / (Path(filename).stem + '.txt')).write_bytes(label_data)
                labels = [names[int(line.split()[0])] for line in label_data.decode().splitlines()]
                counts.update(set(labels)); boxes.update(labels)
                accepted.append(record)
            all_splits[split] = {'images': accepted, 'rejected': rejected,
                'image_counts': {n: counts[n] for n in names}, 'box_counts': {n: boxes[n] for n in names}}
            earlier_hashes.extend(current_hashes)
            print(f'{split}: {len(accepted)} total, {len(rejected)} rejected', flush=True)
    manifest = {'schema': 1, 'label_version': 'coco-wotr-rod26-v1', 'status': 'candidate_review_pending',
                'source': SOURCE, 'archive_url': ARCHIVE_URL, 'source_archive_sha256': source_hash,
                'base_manifest_sha256': digest(args.base / 'manifest.json'),
                'review_decisions_sha256': digest(args.decisions), 'dedup': 'source group, SHA256, dHash and horizontal flip <=5; test>val>train',
                'classes': [{'id': i, 'name': n} for i, n in enumerate(names)], 'splits': all_splits}
    (output / 'manifest.json').write_text(json.dumps(manifest, indent=2), encoding='utf-8')
    (output / 'candidate.yaml').write_text(f'path: {json.dumps(output.as_posix())}\ntrain: images/train\nval: images/val\ntest: images/test\nnames:\n' + ''.join(f'  {i}: {json.dumps(n)}\n' for i, n in enumerate(names)), encoding='utf-8')


if __name__ == '__main__':
    main()
