"""SANPO portrait fine-tuning branch for Vistas 50 + SANPO 9, independent of app assets."""
import argparse
import csv
from concurrent.futures import ThreadPoolExecutor
import hashlib
import io
import math
import os
import time
import json
from pathlib import Path

import numpy as np
import torch
import torch.nn.functional as F
from pp_tiny import PPTiny
from prepare import rows
from train import save
from v2_data import atomic_bytes, read_pair, stem
import fast_pair as fp
import portrait_eval as portrait

ROOT = Path(__file__).resolve().parents[1]
PARENT = ROOT/'reports/vistas_sanpo/pp50_s12'
SRC = PARENT/'epoch_09.pt'
SHA = '13d3d7adb9fbaaa9453b297a203caa9abc4fc12562718d87a6b29fe58af43fb6'
OUT = ROOT/'reports/pp_portrait/v50_s09'
ARCH = 'PP-MobileSeg-Tiny'
BATCH = 24
RATES = [1e-5, 5e-5]


KEYS = ('road_to_sidewalk', 'sidewalk_recall', 'sidewalk_precision', 'mIoU')


def write(path, data):
    atomic_bytes(path, json.dumps(data, ensure_ascii=False, indent=2, allow_nan=False).encode())


def pack(items):
    buf = torch.empty((len(items), 288, 512, 4), dtype=torch.uint8)
    dest = buf.numpy()

    def load(pair):
        i, row = pair
        x, y = read_pair(stem(row))
        assert x.size == (512, 288)
        dest[i, ..., :3], dest[i, ..., 3] = np.asarray(x), np.asarray(y)

    with ThreadPoolExecutor(6) as pool:
        for _ in pool.map(load, enumerate(items)):
            pass
    return buf


def mixed(batch):
    # Shuffled, even-sized batches including the final 10 frames.
    n = len(batch) // 2
    assert n * 2 == len(batch)
    flip = torch.rand(len(batch), device=batch.device) < .5
    batch = torch.where(flip[:, None, None, None], batch.flip(2), batch)
    for band in (batch[:n, :, :148], batch[:n, :, 364:]):
        band[..., :3] = 114
        band[..., 3] = 255
    return batch


def passes(r):
    return bool(r['road_to_sidewalk'] <= .08 and r['sidewalk_recall'] >= .85)


def load(path):
    return torch.load(path, map_location='cpu', weights_only=True)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def fit_epoch(net, train, opt, scaler, extra):
    torch.manual_seed(42 + extra)
    net.train()
    original = net.decode_head.conv_seg.weight.detach().clone()
    steps = torch.randperm(len(train)).split(BATCH)
    total = torch.zeros((), device='cuda')
    n = 0
    for j, ids in enumerate(steps):
        if (OUT/'DUR').exists():
            raise KeyboardInterrupt
        batch = mixed(train.index_select(0, ids).cuda())
        half = len(ids)//2
        n += half
        x = batch[..., :3].permute(0, 3, 1, 2).float()/255
        x = ((x - fp.MEAN)/fp.STD).contiguous(memory_format=torch.channels_last)
        y = batch[..., 3].long()
        opt.zero_grad(set_to_none=True)
        with torch.autocast('cuda'):
            z = net(x)
        # Give equal weight to the two views despite the smaller portrait area.
        loss = .5*fp.fast_loss(z[:half], y[:half]) + .5*fp.fast_loss(z[half:], y[half:])
        scaler.scale(loss).backward()
        scaler.unscale_(opt)
        torch.nn.utils.clip_grad_norm_(net.parameters(), 5.)
        scaler.step(opt)
        scaler.update()
        total += loss.detach()*len(ids)
        if j % 50 == 0 or j+1 == len(steps):
            avg = total.item() / min(len(train), (j+1)*BATCH)
            if not math.isfinite(avg) or scaler.get_scale() < 1e-6:
                raise FloatingPointError('training diverged')
            print(time.strftime('%H:%M:%S'), 'extra', extra, 'batch', j+1, '/', len(steps),
                  'loss', round(avg, 5), flush=True)
    assert n == 3557 and not torch.equal(original, net.decode_head.conv_seg.weight)
    return avg


def restore(previous, config, net, opt, scaler, out):
    """Verify the original split, weights and optimiser before extending the branch."""
    assert json.loads((previous/'config.json').read_bytes()) == config
    checkpoint = previous/'extra_05.pt'
    saved = load(checkpoint)
    state = load(previous/'optimizer.pt')
    assert saved['config'] == config and saved['metrics']['extra'] == 5
    assert state['epoch'] == saved['metrics']['epoch'] == 14
    assert state['checkpoint'] == digest(checkpoint)
    with (previous/'metrics.csv').open() as f:
        data = list(csv.DictReader(f))
    assert len(data) == 6
    history = []
    for i, row in enumerate(data):
        val = previous/f'val_{i:02}.json'
        stats = json.loads(val.read_bytes())['portrait']
        path = previous/f'extra_{i:02}.pt' if i else SRC
        assert int(row['extra']) == i and stats['sha256'] == digest(path)
        assert all(float(row['portrait_'+k]) == stats[k] for k in KEYS)
        history.append({k: i if k == 'extra' else passes(stats) if k == 'passed'
                        else float(v) if v else None for k,v in row.items()})
        atomic_bytes(out/val.name, val.read_bytes())
        if i:
            atomic_bytes(out/path.name, path.read_bytes())
    atomic_bytes(out/'metrics.csv', (previous/'metrics.csv').read_bytes())
    net.load_state_dict(saved['model'], strict=True)
    opt.load_state_dict(state['optimizer'])
    scaler.load_state_dict(state['scaler'])
    rates = [r / 2 for r in config['rates']]
    for group, rate in zip(opt.param_groups, rates):
        group['lr'] = rate
    config.update(max_extra=10, rates=rates, schedule='half from extra 6',
                  resumed_from=state['checkpoint'], previous_rates=RATES, patience=3)
    return history


def main(previous=None):
    os.chdir(ROOT/'sanpo_colab')
    torch.set_num_threads(4)
    torch.backends.cudnn.allow_tf32 = False
    torch.manual_seed(42)
    assert digest(SRC) == SHA
    with (ROOT/'docs/results/pp-vistas/dikey-vistas.csv').open(encoding='utf-8-sig') as f:
        parent = next(r for r in csv.DictReader(f) if r['epoch'] == '9')
    ck = load(SRC)
    cfg = ck['config']
    assert ck['metrics']['epoch'] == 9 and cfg['architecture'] == ARCH
    assert cfg['classes'] == portrait.names and cfg['size'] == [512, 288]
    items = rows(False)
    tr, va = [[r for r in items if r[0] == k] for k in ('train', 'val')]
    manifest = hashlib.sha256('\n'.join(stem(r).as_posix() for r in tr+va).encode()).hexdigest()
    assert cfg['manifest'] == manifest == portrait.MANIFEST
    print(time.strftime('%H:%M:%S'), SRC, SHA, len(tr), len(va), torch.cuda.get_device_name(), flush=True)
    net = PPTiny()
    net.load_state_dict(ck['model'], strict=True)
    net.to('cuda', memory_format=torch.channels_last)
    head = net.decode_head.conv_seg
    body = [p for k,p in net.named_parameters() if not k.startswith('decode_head.conv_seg.')]
    opt = torch.optim.AdamW([dict(params=body, lr=RATES[0]), dict(params=head.parameters(), lr=RATES[1])],
                            weight_decay=.01, fused=True)
    scaler = torch.amp.GradScaler('cuda', init_scale=256.)
    fp.np, fp.F, fp.measure = np, F, lambda cm: portrait.scores(cm.numpy())
    fp.MEAN, fp.STD = [torch.tensor(cfg[k], device='cuda')[None,:,None,None] for k in ('mean','std')]
    fp.LABELS = torch.arange(8, device='cuda')
    fp.W = torch.tensor(cfg['weights'], device='cuda')
    train, val = pack(tr), pack(va)
    x, y, crop_digest, sessions = portrait.validation()
    assert crop_digest == json.loads((ROOT/'docs/results/sanpo/dikey_dogrulama.json').read_bytes())['crop_digest']
    assert np.array_equal(val.numpy()[:, :, 148:364, :3], x)
    assert np.array_equal(val.numpy()[:, :, 148:364, 3], y)
    config = {k:cfg[k] for k in ('architecture','manifest','classes','size','weights','mean','std','amp','dice','weight_decay')}
    config.update(initial=str(SRC.relative_to(ROOT)), initial_sha=SHA, initial_epoch=9, seed=42,
                  version='pp_portrait_v1', batch=BATCH, max_extra=5, rates=RATES, schedule='constant',
                  train=len(tr), val=len(va), portrait_per_epoch=len(tr)//2, flip=.5,
                  crop=[148,0,364,288], fill=114, ignore=255, crop_digest=crop_digest,
                  portrait_loss_weight=.5, max_road_error=.08, min_recall=.85)
    OUT.mkdir(parents=True, exist_ok=False)
    history = restore(previous, config, net, opt, scaler, OUT) if previous else []
    write(OUT/'config.json', config)
    best_recall = max((r['portrait_sidewalk_recall'] for r in history if r['portrait_road_to_sidewalk'] <= .08), default=0)
    stale = 0
    reason = 'limit'
    for extra in range(len(history), config['max_extra'] + 1):
        started = time.monotonic()
        epoch = 9 + extra
        path = SRC
        loss = None
        if extra:
            loss = fit_epoch(net, train, opt, scaler, extra)
            path = OUT/f'extra_{extra:02}.pt'
            save(dict(model=net.state_dict(), config=config, metrics=dict(epoch=epoch, extra=extra, loss=loss)), path)
            save(dict(epoch=epoch, checkpoint=digest(path), optimizer=opt.state_dict(), scaler=scaler.state_dict()),
                 OUT/'optimizer.pt')
        print(time.strftime('%H:%M:%S'), 'portrait_eval', extra, flush=True)
        vertical = portrait.infer((ARCH, epoch, path, digest(path)), x, y, sessions, 'cuda')
        horizontal, cm = fp.assess(net, val, 16)
        if not extra:
            grid = vertical['android_grid']
            fields = ['portrait_error','portrait_recall','portrait_precision','portrait_mIoU']
            assert all(abs(grid[k]-float(parent[field])) < .0001 for k,field in zip(KEYS,fields))
            assert all(abs(horizontal[k]-ck['metrics'][k]) < .0001 for k in KEYS)
        write(OUT/f'val_{extra:02}.json', dict(portrait=vertical, landscape=dict(horizontal, confusion=cm)))
        row = dict(extra=extra, loss=loss, seconds=round(time.monotonic()-started,1), passed=passes(vertical))
        for label, stats in [('portrait',vertical), ('android',vertical['android_grid']), ('landscape',horizontal)]:
            row.update({label+'_'+k: float(stats[k]) for k in KEYS})
        history.append(row)
        stream = io.StringIO()
        writer = csv.DictWriter(stream, fieldnames=row.keys())
        writer.writeheader()
        writer.writerows(history)
        atomic_bytes(OUT/'metrics.csv', stream.getvalue().encode())
        print(time.strftime('%H:%M:%S'), 'result', extra, row, flush=True)
        ok = [r for r in history[1:] if r['passed']]
        if extra >= 3 and ok:
            reason = 'target'
            break
        if previous:
            if vertical['road_to_sidewalk'] <= .08 and vertical['sidewalk_recall'] > best_recall:
                best_recall = vertical['sidewalk_recall']
                stale = 0
            else:
                stale += 1
            print('patience', stale, '/', config['patience'], flush=True)
            if stale >= config['patience']:
                reason = 'patience'
                break
    chosen = min(ok, key=lambda r:(r['portrait_road_to_sidewalk'],-r['portrait_sidewalk_recall'])) if ok else None
    write(OUT/'selection.json', dict(completed=len(history)-1, selected=chosen, reason=reason))
    print('Done', len(history)-1, 'selected', chosen, flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--continue-from-five', action='store_true',
                        help='Restore +5 and train through +10 in a separate directory.')
    if parser.parse_args().continue_from_five:
        first = OUT
        OUT = first.with_name('v50_s09_to10')
        main(previous=first)
    else:
        main()
