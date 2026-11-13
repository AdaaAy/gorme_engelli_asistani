"""Freeze the input frames once, then run independent models sequentially."""
import csv
import html
import json
import math
import os
import subprocess
import threading
from datetime import datetime, timezone
from pathlib import Path
from common import ROOT, load_image, sha256
from comparison_catalog import CATALOG, LOCK_PATH, BASE_PYTHON, COMPARE_PYTHON, VENDOR_COMMITS, status
from comparison_worker import atomic_json


class Cancelled(Exception):
    pass


def check_cancel(cancel):
    if cancel.is_set():
        raise Cancelled('İşlem durduruldu; tamamlanan sonuçlar saklandı.')


def sample_indices(count, fps, interval, limit):
    """Nominal frame times; cap evenly across the entire clip, never only its start."""
    if count <= 0 or not math.isfinite(fps) or fps <= 0:
        raise ValueError('Videonun kare sayısı veya FPS bilgisi okunamadı.')
    step = max(1, round(fps * interval))
    size = (count - 1) // step + 1
    if size <= limit:
        return list(range(0, count, step))
    if limit == 1:
        return [0]
    return sorted({round(i * (count - 1) / (limit - 1)) for i in range(limit)})


def prepare_frames(paths, run, settings, cancel, emit):
    import cv2
    from PIL import Image
    from media_runner import media_kind, video_capture
    frames, sources = [], []
    directory = run / 'inputs'
    directory.mkdir()
    def save(image, source_id, **extra):
        check_cancel(cancel)
        original_size = list(image.size)
        image.thumbnail((1280, 1280), Image.Resampling.LANCZOS)
        key = f'f{len(frames):05d}'
        path = directory / (key + '.png')
        image.save(path)
        frames.append(dict(id=key, source_id=source_id, file='inputs/' + path.name,
                           width=image.width, height=image.height, original_size=original_size,
                           sha256=sha256(path), **extra))
    for i, path in enumerate(paths):
        check_cancel(cancel)
        emit({'stage': f'Görüntüler hazırlanıyor: {path.name}', 'done': i, 'total': len(paths)})
        kind = media_kind(path)
        sources.append({'path': str(path), 'name': path.name, 'kind': kind, 'sha256': sha256(path)})
        if kind == 'image':
            image, _ = load_image(path)
            save(image, i, time_s=None, exif_orientation_applied=True)
            continue
        capture = video_capture(path)
        try:
            fps = capture.get(cv2.CAP_PROP_FPS)
            count = int(capture.get(cv2.CAP_PROP_FRAME_COUNT))
            indices = sample_indices(count, fps, settings['video_interval_s'], settings['max_video_frames'])
            sources[-1].update(nominal_fps=fps, frame_count=count, sampled_indices=indices,
                               timestamp_basis='frame index / reported FPS; approximate for variable FPS')
            for index in indices:
                check_cancel(cancel)
                capture.set(cv2.CAP_PROP_POS_FRAMES, index)
                ok, frame = capture.read()
                if not ok:
                    raise ValueError(f'{path.name}: {index}. kare okunamadı.')
                actual = capture.get(cv2.CAP_PROP_POS_FRAMES) - 1
                save(Image.fromarray(cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)), i,
                     frame_index=index, decoder_frame_index=actual, time_s=index / fps)
        finally:
            capture.release()
    if not frames:
        raise ValueError('Analiz edilecek görüntü bulunamadı.')
    return sources, frames


def read_json(path, default=None):
    try:
        return json.loads(Path(path).read_text(encoding='utf-8'))
    except (OSError, ValueError):
        return default


def export_report(run):
    """Offline, portable report; no libraries, scripts or uploaded images."""
    manifest = read_json(run / 'manifest.json')
    summaries = manifest.get('results', {})
    with (run / 'sureler.csv').open('w', newline='', encoding='utf-8-sig') as handle:
        writer = csv.writer(handle, delimiter=';')
        writer.writerow(['kare', 'kaynak', 'video_saniye', 'model', 'gorev', 'ortalama_ms', 'tespit_sayisi', 'tekrar_ms'])
        for f in manifest.get('frames', []):
            for key in manifest['models']:
                r = read_json(run / 'results' / key / (f['id'] + '.json'))
                if r:
                    writer.writerow([f['id'], manifest['sources'][f['source_id']]['name'], f['time_s'], key, CATALOG[key]['task'],
                                     round(r['mean_ms'], 3), len(r['detections']) if 'detections' in r else '', json.dumps(r['samples_ms'])])
    esc = html.escape
    parts = ['<!doctype html><html lang="tr"><meta charset="utf-8"><title>Görme Asistanı · Karşılaştırma</title>',
             '<style>body{font:16px system-ui;background:#f0f4f8;color:#172b42;margin:28px}h1{font-size:26px}.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(300px,1fr));gap:16px}article{background:white;padding:16px;border-radius:12px}img{width:100%;max-height:430px;object-fit:contain}table{border-collapse:collapse;background:white}td,th{padding:10px;border:1px solid #ddd}p{line-height:1.5}small{color:#46576b}</style>',
             '<h1>Görme Asistanı · Model karşılaştırması</h1>',
             '<p>Bu ölçümler bilgisayara aittir. Telefon hızı değildir. Etiketli doğruluk testi yapılmadı; tespit sayısı ve modelin güven puanı başarı oranı değildir.</p>',
             '<p>Süre: ön işleme + model + sonuçları CPU’ya alma. Dosya okuma, çizim, kayıt, model açılışı ve 3 ısınma çağrısı hariç. Her kare aynı RGB kaynaktan; FP32, batch 1. Video kareleri örneklenir; bu bir canlı kamera testi değildir.</p>',
             '<p><a href="sureler.csv">Süre tablosu (CSV)</a> · <a href="manifest.json">Deney ayarları ve kaynaklar</a> · Notlar: reviews.json</p>',
             '<table><tr><th>Model</th><th>Durum</th><th>Ortalama / p95 (ms)</th><th>Açılış (s)</th></tr>']
    for key in manifest['models']:
        s = summaries.get(key, {})
        timing = f"{s['mean_ms']:.1f} / {s['p95_ms']:.1f}" if s.get('status') == 'complete' else '—'
        parts.append(f'<tr><td>{esc(CATALOG[key]["name"])}</td><td>{esc(s.get("status", "bekliyor"))}</td><td>{timing}</td><td>{s.get("load_ms",0)/1000:.1f}</td></tr>')
    parts.append('</table>')
    for f in manifest.get('frames', []):
        source = manifest['sources'][f['source_id']]['name']
        moment = '' if f['time_s'] is None else f" · ~{f['time_s']:.1f} s"
        parts.append(f'<h2>{esc(source + moment)} · {f["id"]}</h2><div class="grid"><article><h3>Orijinal</h3><img src="{f["file"]}" alt="Orijinal görüntü"></article>')
        for key in manifest['models']:
            r = read_json(run / 'results' / key / (f['id'] + '.json'))
            if not r:
                continue
            details = ''
            if 'detections' in r:
                details = ', '.join(f'{d["label"]} %{d["confidence"]*100:.0f}' for d in r['detections']) or 'Eşiği geçen tespit yok.'
            elif 'regions' in r:
                details = ' '.join(f'<span style="border-bottom:5px solid rgb({",".join(map(str,d["color"]))})">{esc(d["label"])} %{d["percent"]:.1f}</span> ' for d in r['regions'])
            else:
                details = f'Tahmini derinlik; merkez {r["center_m"]:.1f} m. Renk ölçeği 0–20 m; üstü aynı renkte. Nokta değerini uygulamada okuyabilirsin.'
            if 'regions' not in r:
                details = esc(details)
            parts.append(f'<article><h3>{esc(CATALOG[key]["name"])}</h3><p>{r["mean_ms"]:.1f} ms</p><img src="results/{key}/{r["visual"]}" alt="Model sonucu"><p>{details}</p></article>')
        parts.append('</div>')
    parts.append('</html>')
    (run / 'rapor.html').write_text('\n'.join(parts), encoding='utf-8')


def run_comparison(paths, models, settings=None, cancel=None, emit=None, output_root=None):
    cancel = cancel or threading.Event()
    emit = emit or (lambda _: None)
    settings = dict({'threshold': .25, 'repeats': 3, 'video_interval_s': 1., 'max_video_frames': 30}, **(settings or {}))
    if not 0 < settings['threshold'] < 1 or not 1 <= settings['repeats'] <= 10 or not 1 <= settings['max_video_frames'] <= 120 or not .1 <= settings['video_interval_s'] <= 60:
        raise ValueError('Geçersiz karşılaştırma ayarları.')
    paths = list(dict.fromkeys(Path(p).resolve() for p in paths))
    models = list(dict.fromkeys(models))
    if not paths or not models:
        raise ValueError('En az bir dosya ve bir model seç.')
    emit({'stage': 'Model dosyalarının bütünlüğü kontrol ediliyor'})
    available = status(verify=True)
    if any(not available.get(k) for k in models):
        raise ValueError('Seçilen modellerden biri kurulu değil.')
    # OS-held lock is released even if a process crashes. No stale lock ownership.
    import msvcrt
    lock_path = ROOT / 'reports/comparison-running.lock'
    lock_path.parent.mkdir(exist_ok=True)
    with lock_path.open('a+b') as lock:
        lock.seek(0)
        if lock_path.stat().st_size == 0:
            lock.write(b'0'); lock.flush(); lock.seek(0)
        try:
            msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
        except OSError as exc:
            raise ValueError('Başka bir karşılaştırma çalışıyor. Önce onu durdur veya bitmesini bekle.') from exc
        try:
            return _run(paths, models, settings, cancel, emit, output_root)
        finally:
            lock.seek(0)
            msvcrt.locking(lock.fileno(), msvcrt.LK_UNLCK, 1)


def _run(paths, models, settings, cancel, emit, output_root):
    stamp = datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%S_%fZ')
    run = (Path(output_root or ROOT / 'outputs/karsilastirma') / stamp).resolve()
    run.mkdir(parents=True)
    manifest = dict(schema=1, created_utc=stamp, status='preparing', models=models, settings=settings,
                    model_catalog={k: CATALOG[k] for k in models}, model_sources=read_json(LOCK_PATH),
                    vendor_commits=VENDOR_COMMITS, sources=[], frames=[], results={}, accuracy=None,
                    protocol={'common_input':'EXIF corrected RGB, max long side 1280, cached lossless PNG',
                              'timing':'FP32; batch=1; preprocess+inference+postprocess+CPU copy; no drawing/I/O/load; 3 warmup calls',
                              'comparability':'native input protocols differ; no TensorRT/ONNX; desktop only',
                              'video':'sampled frames, not continuous camera; nominal timestamps',
                              'accuracy':'unscored; counts/confidence are not accuracy'})
    manifest['implementation'] = {
        name: sha256(ROOT / 'scripts' / name)
        for name in ('comparison_catalog.py', 'comparison_adapters.py', 'comparison_worker.py', 'comparison_runner.py')
    }
    atomic_json(run / 'manifest.json', manifest)
    emit({'stage': 'Deney oluşturuldu', 'run': str(run)})
    try:
        manifest['sources'], manifest['frames'] = prepare_frames(paths, run, settings, cancel, emit)
        manifest['status'] = 'running'
        atomic_json(run / 'manifest.json', manifest)
        for key in models:
            check_cancel(cancel)
            directory = run / 'results' / key
            directory.mkdir(parents=True)
            atomic_json(run / 'progress.json', {'model': key, 'stage': 'Çalışma ortamı açılıyor', 'done': 0, 'total': len(manifest['frames'])})
            interpreter = BASE_PYTHON if key == 'depthv2' else COMPARE_PYTHON
            env = dict(os.environ, PYTHONUTF8='1', HF_HUB_OFFLINE='1', TRANSFORMERS_OFFLINE='1',
                       YOLO_AUTOINSTALL='false', YOLO_OFFLINE='true', HF_HUB_DISABLE_TELEMETRY='1',
                       DO_NOT_TRACK='1', WANDB_MODE='disabled')
            with (directory / 'worker.log').open('w', encoding='utf-8') as log:
                proc = subprocess.Popen([str(interpreter), str(ROOT / 'scripts/comparison_worker.py'), '--run', str(run), '--model', key],
                                        cwd=ROOT, env=env, stdout=log, stderr=subprocess.STDOUT,
                                        creationflags=getattr(subprocess, 'CREATE_NO_WINDOW', 0))
                previous = None
                try:
                    while proc.poll() is None:
                        check_cancel(cancel)
                        progress = read_json(run / 'progress.json', {})
                        if progress != previous:
                            emit(progress)
                            previous = progress
                        cancel.wait(.2)
                finally:
                    if proc.poll() is None:
                        proc.terminate()
                        try:
                            proc.wait(timeout=5)
                        except subprocess.TimeoutExpired:
                            proc.kill(); proc.wait(timeout=5)
            result = read_json(directory / 'summary.json', {'model': key, 'status': 'error', 'error': 'İşlem beklenmedik biçimde kapandı. worker.log dosyasına bakın.'})
            manifest['results'][key] = result
            atomic_json(run / 'manifest.json', manifest)
            emit({'stage': 'Model tamamlandı' if result['status'] == 'complete' else 'Model hatası; diğerine geçiliyor', 'model': key})
        manifest['status'] = 'complete' if all(r['status'] == 'complete' for r in manifest['results'].values()) else 'partial'
    except Cancelled:
        manifest['status'] = 'cancelled'
        for key in models:
            directory = run / 'results' / key
            if directory.exists() and key not in manifest['results']:
                manifest['results'][key] = read_json(directory / 'summary.json', {'model': key, 'status': 'cancelled',
                    'frames': [p.stem for p in sorted(directory.glob('f*.json'))]})
    except Exception as exc:
        manifest.update(status='error', error=str(exc))
        raise
    finally:
        atomic_json(run / 'manifest.json', manifest)
        export_report(run)
    return run
