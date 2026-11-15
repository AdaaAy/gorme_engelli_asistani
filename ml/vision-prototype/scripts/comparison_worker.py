"""Isolated inference process: no UI, no downloads, one resident model at a time."""
import argparse
import json
import os
import platform
import traceback
from pathlib import Path
from time import perf_counter, sleep
from importlib.metadata import version
from common import ROOT


def atomic_json(path, value):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    temp = path.with_suffix(path.suffix + '.tmp')
    temp.write_text(json.dumps(value, ensure_ascii=False, indent=2, allow_nan=False), encoding='utf-8')
    # Windows readers/AV can briefly hold the destination without delete sharing.
    # Keep the previous complete JSON readable and retry the atomic replacement.
    for attempt in range(20):
        try:
            os.replace(temp, path)
            break
        except PermissionError:
            if attempt == 19:
                raise
            sleep(.025 * (attempt + 1))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--run', type=Path, required=True)
    parser.add_argument('--model', required=True)
    args = parser.parse_args()
    run, key = args.run, args.model
    output = run / 'results' / key
    output.mkdir(parents=True, exist_ok=True)
    progress = run / 'progress.json'
    summary = {'model': key, 'status': 'running', 'frames': [], 'accuracy': None}
    try:
        import torch
        import numpy as np
        from PIL import Image
        from comparison_adapters import Adapter, render_and_save
        manifest = json.loads((run / 'manifest.json').read_text(encoding='utf-8'))
        settings = manifest['settings']
        torch.set_num_threads(4)
        torch.backends.cudnn.benchmark = False
        torch.backends.cudnn.allow_tf32 = False
        torch.backends.cuda.matmul.allow_tf32 = False
        torch.manual_seed(0)
        device = 'cuda:0' if torch.cuda.is_available() else 'cpu'
        def sync():
            if device.startswith('cuda'):
                torch.cuda.synchronize()
        summary['hardware'] = {'device': device, 'name': torch.cuda.get_device_name(0) if device.startswith('cuda') else platform.processor(),
                               'cpu_threads': 4, 'python': platform.python_version()}
        summary['versions'] = {n: version(n) for n in ['torch', 'torchvision', 'transformers', 'ultralytics', 'numpy', 'Pillow']}
        if key == 'rfdetrnano':
            summary['versions']['rfdetr'] = version('rfdetr')
        atomic_json(progress, {'model': key, 'stage': 'Model açılıyor', 'done': 0, 'total': len(manifest['frames'])})
        start = perf_counter()
        adapter = Adapter(key, device)
        sync()
        summary['load_ms'] = (perf_counter() - start) * 1000
        summary['adapter'] = adapter.metadata
        first = Image.open(run / manifest['frames'][0]['file']).convert('RGB')
        atomic_json(progress, {'model': key, 'stage': 'İlk çalıştırma / ısınma', 'done': 0, 'total': len(manifest['frames'])})
        start = perf_counter()
        for _ in range(3):
            adapter.predict(first, settings['threshold'])
        sync()
        summary['warmup_ms'] = (perf_counter() - start) * 1000
        summary['warmup_calls'] = 3
        latencies = []
        wall = perf_counter()
        for i, frame in enumerate(manifest['frames']):
            with Image.open(run / frame['file']) as source:
                image = source.convert('RGB')
            elapsed = []
            for _ in range(settings['repeats']):
                sync()
                start = perf_counter()
                pred = adapter.predict(image, settings['threshold'])
                sync()
                elapsed.append((perf_counter() - start) * 1000)
            result = render_and_save(image, pred, output, frame['id'])
            result.update(frame_id=frame['id'], samples_ms=elapsed, mean_ms=float(np.mean(elapsed)))
            atomic_json(output / (frame['id'] + '.json'), result)
            summary['frames'].append(frame['id'])
            latencies.extend(elapsed)
            atomic_json(progress, {'model': key, 'stage': 'Analiz ediliyor', 'done': i + 1, 'total': len(manifest['frames'])})
        summary.update(status='complete', mean_ms=float(np.mean(latencies)), p50_ms=float(np.median(latencies)),
                       p95_ms=float(np.percentile(latencies, 95)), measured_calls=len(latencies),
                       processing_wall_ms=(perf_counter() - wall) * 1000)
    except Exception as exc:
        traceback.print_exc()
        summary.update(status='error', error=f'{type(exc).__name__}: {exc}')
    atomic_json(output / 'summary.json', summary)
    return 0 if summary['status'] == 'complete' else 1


if __name__ == '__main__':
    raise SystemExit(main())
