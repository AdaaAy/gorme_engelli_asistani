"""Select a class-rich, human-annotated SANPO-Real head-camera sample. Train only."""
import csv
import hashlib
import io
import json
import re
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np
from PIL import Image
import requests

BASE = Path(__file__).resolve().parent
OUT = BASE.parent/'reports/pedestrian_120'
CACHE = OUT/'cache'
URL = 'https://storage.googleapis.com/gresearch/sanpo_dataset/v0/sanpo-real/'
LIC = 'https://creativecommons.org/licenses/by/4.0/'
SOURCE = 'https://google-research-datasets.github.io/sanpo_dataset/'
LOCAL = threading.local()
LUT = np.full(256, 255, np.uint8)
LUT[[1, 3, 2, 20]] = [1, 2, 3, 4]


def sha(data):
    return hashlib.sha256(data).hexdigest()


def get(path, url, optional=False):
    if path.exists():
        return path.read_bytes()
    if not hasattr(LOCAL, 'client'):
        LOCAL.client = requests.Session()
    for attempt in range(4):
        try:
            r = LOCAL.client.get(url, timeout=(10, 50))
            if optional and r.status_code == 404:
                return None
            r.raise_for_status()
            tmp = path.with_suffix('.part')
            tmp.write_bytes(r.content)
            tmp.replace(path)
            return r.content
        except requests.RequestException:
            if attempt == 3:
                raise
            time.sleep(2**attempt)


def camera(s):
    return URL + s + '/camera_head/left/'


def candidates(s):
    raw = get(CACHE/(s+'.json'), camera(s)+'frame_segmentation_annotation_type.json', True)
    if not raw:
        return []
    frames = sorted(int(k) for k, v in json.loads(raw).items() if v == 'HUMAN_ANNOTATED')
    if not frames:
        return []
    picks = []
    relevant = False
    for i, fraction in enumerate((.5, .1, .9, .3, .7, 0, .2, .4, .6, .8, .99,
                                  .05, .15, .25, .35, .45, .55, .65, .75, .85, .95)):
        if i >= 3 and not relevant:
            break
        number = frames[int(fraction*len(frames))]
        if any(abs(number-int(old)) < 18 for _, old in picks):
            continue
        f = f'{number:06d}'
        raw = get(CACHE/f'{s}_{f}.png', camera(s)+'segmentation_masks/'+f+'.png')
        with Image.open(io.BytesIO(raw)) as im:
            hist = im.getchannel('R').histogram()
            assert not any(hist[31:])
            counts = np.array(hist)[[1,3,2,20]]
            relevant |= bool(counts[0] and counts[1])
            if np.all(counts >= im.width*im.height*np.array([.01,.01,.0005,.0005])):
                picks.append((s, f))
                if len(picks) == 12:
                    break
    return picks


def materialize(pair):
    s, f = pair
    key = s+'_'+f
    image_url = camera(s)+'video_frames/'+f+'.png'
    label_url = camera(s)+'segmentation_masks/'+f+'.png'
    original = get(OUT/'rgb'/(key+'.png'), image_url)
    raw = get(CACHE/(key+'.png'), label_url)
    annotation = json.loads((CACHE/(s+'.json')).read_bytes())
    assert annotation[str(int(f))] == 'HUMAN_ANNOTATED'
    with Image.open(io.BytesIO(original)) as picture, Image.open(io.BytesIO(raw)) as mask:
        assert picture.size == mask.size and picture.mode == 'RGB'
        w, h = picture.size
        picture.load()
        y = LUT[np.asarray(mask.getchannel('R'))]
    counts = np.bincount(y.ravel(), minlength=256)
    assert min(counts[1:5]) > 0 and counts[1:5].sum() + counts[255] == w*h
    file = OUT/'labels'/(key+'.png')
    Image.fromarray(y).save(file)
    with Image.open(file) as check:
        assert np.array_equal(y, np.asarray(check))
    return dict(id=key, session=s, frame=f, split='train', camera='head/left',
                source=SOURCE, attribution='Waghmare et al. (SANPO-Real)', license='CC BY 4.0',
                license_url=LIC, image_url=image_url, mask_url=label_url,
                annotation_url=camera(s)+'frame_segmentation_annotation_type.json',
                annotation='HUMAN_ANNOTATED', mapping='1>1|3>2|2>3|20>4|other>255',
                width=w, height=h, road=counts[1], sidewalk=counts[2], curb=counts[3],
                obstacle=counts[4], ignore=counts[255], image_sha256=sha(original),
                source_mask_sha256=sha(raw), label_sha256=sha(file.read_bytes()))


def main():
    for folder in (CACHE, OUT/'rgb', OUT/'labels'):
        folder.mkdir(parents=True, exist_ok=True)
    train = get(CACHE/'train.txt', URL+'splits/train_session_ids.txt').decode().splitlines()
    with (BASE/'frames.csv').open(encoding='utf-8-sig') as f:
        used = {r['session'] for r in csv.DictReader(f)}
    eligible = [s for s in train if s not in used]
    assert len(set(eligible)) == len(eligible) and all(re.fullmatch(r'[\w-]+', s) for s in eligible)
    with ThreadPoolExecutor(8) as pool:
        groups = []
        for start in range(0, len(eligible), 24):
            batch = eligible[start:start+24]
            for found in pool.map(candidates, batch):
                if found:
                    groups.append(found)
            print('screened', start+len(batch), 'eligible', sum(map(len, groups)), flush=True)
        chosen = [g[i] for i in range(12) for g in groups if len(g)>i]
        assert len(chosen) >= 120, len(chosen)
        records = []
        for row in pool.map(materialize, chosen[:120]):
            records.append(row)
            if len(records) % 10 == 0:
                print('verified pairs', len(records), flush=True)
    assert len({r['image_sha256'] for r in records}) == len(records)
    assert not {r['session'] for r in records} & used
    with (OUT/'sources.csv').open('w', newline='', encoding='utf-8') as f:
        writer = csv.DictWriter(f, fieldnames=records[0].keys(), lineterminator='\n')
        writer.writeheader()
        writer.writerows(records)
    print('complete', len(records))


if __name__ == '__main__':
    main()
