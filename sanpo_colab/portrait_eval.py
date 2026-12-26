"""Inference on the fixed SANPO validation manifest. No split selector."""
import csv
import hashlib
import json
from pathlib import Path

import numpy as np
import torch
from PIL import Image
from pidnet import PIDNet
from pp_tiny import PPTiny
from sem_models import prepare_arch
from train import logits, names

BASE = Path(__file__).resolve().parent
ROOT = BASE.parent
WEIGHTS = ROOT / '.tools/sanpo_mobile'
MANIFEST = 'ae03a3e4dcbfdbe0b9e076434eb58a4db5348f03cf384ff10609057f13be346f'
MODELS = [
    ('YOLO26n-sem', 7, WEIGHTS/'yolo07.pt', 'a879815a9b349b1e9305e81ac8a3dc9a2f789fd1fdc7cdd57714c9e7f51adb46'),
    ('YOLO26n-sem', 13, ROOT/'reports/gece/sanpo_v1/YOLO26n-sem/epoch_13.pt', 'ff41136fc19d1d2a320414e84818f8594750c36e86571ce2ef0311f21c562977'),
    ('SwiftNet-R18', 10, WEIGHTS/'swift10.pt', '5bc6081ca88c89aa5f424aaa77ce4ee13a25d1760add0f0b95df1b69e134da16'),
    ('PIDNet-S', 5, WEIGHTS/'pid05.pt', '8229df730802f2dea0e6e90be054c1bfc83713c16cce8baaa3137a28ee2f1e48'),
]


def validation():
    with (BASE/'frames.csv').open(encoding='utf-8-sig') as f:
        rows = [r for r in csv.DictReader(f) if r['split'] == 'val']
    files = [BASE/'data/val'/(r['session']+'_'+r['frame']) for r in rows]
    assert len(set(files)) == len(files) == 1870
    assert len({r['session'] for r in rows}) == 23
    assert all(p.parent == BASE/'data/val' for p in files)
    x = np.empty((len(files), 288, 216, 3), dtype=np.uint8)
    y = np.empty(x.shape[:3], dtype=np.uint8)
    digest = hashlib.sha256()
    for i, p in enumerate(files):
        with Image.open(p.with_suffix('.jpg')) as rgb, Image.open(p.with_suffix('.png')) as mask:
            assert rgb.size == mask.size == (512, 288) and mask.mode == 'L'
            box = (148, 0, 364, 288)
            x[i] = np.asarray(rgb.convert('RGB').crop(box))
            y[i] = np.asarray(mask.crop(box))
        digest.update(p.name.encode())
        digest.update(x[i])
        digest.update(y[i])
    assert ((y < 8) | (y == 255)).all()
    return x, y, digest.hexdigest(), [r['session'] for r in rows]


def scores(cm):
    gt, pred, tp = cm.sum(1), cm.sum(0), cm.diagonal()
    union = gt + pred - tp
    assert gt[1] and gt[2] and pred[2] and union.min() > 0
    return dict(road_to_sidewalk=cm[1, 2]/gt[1], sidewalk_precision=tp[2]/pred[2],
                mIoU=float((tp/union).mean()), sidewalk_recall=tp[2]/gt[2])


@torch.inference_mode()
def infer(spec, x, y, sessions, device):
    arch, epoch, path, sha = spec
    if hashlib.sha256(path.read_bytes()).hexdigest() != sha:
        raise ValueError(f'Unexpected checkpoint: {path.name}')
    ck = torch.load(path, map_location='cpu', weights_only=True)
    cfg = ck['config']
    assert cfg['classes'] == names and cfg['size'] == [512, 288]
    assert cfg['manifest'] == MANIFEST and ck['metrics']['epoch'] == epoch
    if arch == 'PP-MobileSeg-Tiny':
        net = PPTiny()
    elif arch == 'PIDNet-S':
        net = PIDNet(planes=32, num_classes=8, augment=False)
    else:
        net = prepare_arch(arch, ROOT/'.tools/swift')()
    net.load_state_dict(ck['model'], strict=True)
    net.eval().to(device)
    mean = torch.tensor([.485, .456, .406], device=device)[None, :, None, None]
    std = torch.tensor([.229, .224, .225], device=device)[None, :, None, None]
    cm = np.zeros((8, 8), np.int64)
    mobile = np.zeros_like(cm)
    per_session = {s: np.zeros_like(cm) for s in sorted(set(sessions))}
    # Fit.unpack uses nearest pixel centers after letterbox removal.
    xs = ((np.arange(192)+.5)*216/192).astype(int)
    ys = ((np.arange(256)+.5)*288/256).astype(int)
    for i in range(0, len(x), 4):
        src = torch.from_numpy(x[i:i+4]).to(device).permute(0, 3, 1, 2).float()
        src = torch.nn.functional.pad(src, (148, 148, 0, 0), value=114)
        z = logits(net, (src/255 - mean)/std)[:, :, :, 148:364]
        assert z.shape[1:] == (8, 288, 216)
        if not torch.isfinite(z).all():
            raise ValueError('Non-finite prediction')
        pred = z.argmax(1).cpu().numpy()
        gt = y[i:i+4]
        keep = gt != 255
        for j, valid in enumerate(keep):
            codes = 8*gt[j][valid] + pred[j][valid]
            batch_cm = np.bincount(codes, minlength=64).reshape(8, 8)
            per_session[sessions[i+j]] += batch_cm
            cm += batch_cm
        small_gt = gt[:, ys[:, None], xs]
        small_pred = pred[:, ys[:, None], xs]
        valid = small_gt != 255
        mobile += np.bincount(8*small_gt[valid] + small_pred[valid], minlength=64).reshape(8, 8)
    assert np.array_equal(cm.sum(1), np.bincount(y[y < 8], minlength=8))
    assert np.array_equal(sum(per_session.values()), cm)
    return dict(model=arch, epoch=epoch, sha256=sha, **scores(cm), confusion=cm.tolist(),
                android_grid=dict(**scores(mobile), confusion=mobile.tolist()),
                session_counts={s: [int(a[1,2]), int(a[1].sum())] for s,a in per_session.items()})


def write_csv(report, path):
    keys = ['road_to_sidewalk', 'sidewalk_precision', 'mIoU', 'sidewalk_recall']
    with path.open('w', encoding='utf-8', newline='') as f:
        writer = csv.writer(f, lineterminator='\n')
        writer.writerow(['model', 'epoch', 'grid_wh', 'frames', 'valid_pixels', *keys])
        for r in report['results']:
            for grid, obj in [('216x288', r), ('192x256', r['android_grid'])]:
                cm = np.array(obj['confusion'])
                values = scores(cm)
                assert all(abs(values[k]-obj[k]) < 1e-12 for k in keys)
                writer.writerow([r['model'], r['epoch'], grid, report['frames'],
                                 cm.sum(), *[values[k] for k in keys]])


def main():
    torch.set_num_threads(4)
    device = 'cuda' if torch.cuda.is_available() else 'cpu'
    torch.backends.cudnn.allow_tf32 = False
    x, y, digest, sessions = validation()
    print(device, len(x), digest, flush=True)
    results = []
    for spec in MODELS:
        result = infer(spec, x, y, sessions, device)
        print(spec[:2], result['road_to_sidewalk'], result['android_grid']['road_to_sidewalk'], flush=True)
        results.append(result)
    report = dict(split='val', frames=len(x), sessions=23, crop_xyxy=[148,0,364,288],
                  input_wh=[512,288], fill=114, ignore=255, classes=names,
                  crop_digest=digest, torch=torch.__version__, device=device, results=results)
    out = ROOT/'reports/portrait_val.json'
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(report, indent=2, ensure_ascii=False, allow_nan=False)+'\n', encoding='utf8')
    write_csv(report, out.with_suffix('.csv'))


if __name__ == '__main__':
    main()
