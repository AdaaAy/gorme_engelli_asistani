"""Manifesti doğrular ve etiket denetimi için kutulu görüntü sayfaları üretir."""
import argparse
from collections import Counter
import csv
import hashlib
import json
from pathlib import Path
from PIL import Image, ImageDraw


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('dataset', type=Path)
    args = parser.parse_args()
    root = args.dataset
    manifest = json.loads((root / 'manifest.json').read_text())
    names = [item['name'] for item in manifest['classes']]
    review = root / 'review'
    review.mkdir(exist_ok=True)
    summary = {}
    review_rows = []
    for split, data in manifest['splits'].items():
        records = data['images']
        image_counts = Counter()
        box_counts = Counter()
        assert {p.stem for p in (root / 'images' / split).glob('*.jpg')} == {Path(r['file']).stem for r in records}
        assert {p.stem for p in (root / 'labels' / split).glob('*.txt')} == {Path(r['file']).stem for r in records}
        for index, record in enumerate(records):
            image_path = root / 'images' / split / record['file']
            label_path = root / 'labels' / split / (image_path.stem + '.txt')
            assert digest(image_path) == record['image_sha256']
            assert digest(label_path) == record['label_sha256']
            with Image.open(image_path) as image:
                image.verify()
            with Image.open(image_path) as image:
                image = image.convert('RGB')
                image.thumbnail((300, 220))
            draw = ImageDraw.Draw(image)
            classes = set()
            for line in label_path.read_text().splitlines():
                cls, x, y, w, h = line.split()
                cls = int(cls)
                x, y, w, h = map(float, (x, y, w, h))
                assert 0 <= cls < len(names) and w > 0 and h > 0
                assert -1e-7 <= x-w/2 <= x+w/2 <= 1+1e-7
                assert -1e-7 <= y-h/2 <= y+h/2 <= 1+1e-7
                left, top, right, bottom = ((x-w/2)*image.width, (y-h/2)*image.height,
                                             (x+w/2)*image.width, (y+h/2)*image.height)
                draw.rectangle((left, top, right, bottom), outline='yellow', width=2)
                draw.text((left, top), str(cls), fill='black', stroke_width=2, stroke_fill='yellow')
                classes.add(names[cls])
                box_counts[names[cls]] += 1
            image_counts.update(classes)
            if index % 12 == 0:
                sheet = Image.new('RGB', (960, 990), '#202020')
            row, col = divmod(index % 12, 3)
            x, y = col * 320 + 10, row * 247 + 5
            sheet.paste(image, (x, y))
            ImageDraw.Draw(sheet).text((x, y+222), image_path.stem, fill='white')
            if index % 12 == 11 or index == len(records)-1:
                sheet.save(review / f'{split}-{index//12:03d}.jpg', quality=90)
            review_rows.append((split, record['id'], ', '.join(sorted(classes)), 'pending', ''))
        assert {name: image_counts[name] for name in names} == data['image_counts']
        assert {name: box_counts[name] for name in names} == data['box_counts']
        summary[split] = {'images': len(records), 'boxes': sum(box_counts.values())}
    assert not list(root.rglob('*.part'))
    review_csv = review / 'review.csv'
    if not review_csv.exists():
        with review_csv.open('w', encoding='utf-8-sig', newline='') as stream:
            writer = csv.writer(stream)
            writer.writerow(('split', 'image_id', 'classes', 'status', 'notes'))
            writer.writerows(review_rows)
    (review / 'verification.json').write_text(json.dumps(summary, indent=2))
    print(summary)


if __name__ == '__main__':
    main()
