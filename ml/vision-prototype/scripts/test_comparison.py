"""Protocol + real offline GPU integration checks. Run with the base .venv."""
import json
import math
import threading
import unittest
from unittest.mock import patch
from pathlib import Path
import cv2
import numpy as np
from PIL import Image
from common import ROOT, sha256, write_json
from comparison_catalog import CATALOG, DEFAULT_MODELS, status
from comparison_runner import run_comparison, prepare_frames, sample_indices, read_json


class ComparisonTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.area = ROOT / 'reports/comparison-tests'
        cls.area.mkdir(exist_ok=True)
        cls.photo = ROOT / 'data/images/bus.jpg'
        cls.street = ROOT / 'vendor/PIDNet/samples/frankfurt_000000_003025_leftImg8bit.png'
        cls.video = cls.area / 'Türkçe kısa video.mp4'
        original = cv2.imdecode(np.fromfile(cls.photo, dtype=np.uint8), cv2.IMREAD_COLOR)
        writer = cv2.VideoWriter(str(cls.video), cv2.VideoWriter_fourcc(*'mp4v'), 4, (320, 240))
        assert writer.isOpened()
        for i in range(12):
            writer.write(cv2.resize(original, (320, 240)))
        writer.release()

    def test_01_sampling_covers_full_clip(self):
        self.assertEqual(sample_indices(300, 30, 1, 30), list(range(0, 300, 30)))
        self.assertEqual(sample_indices(3000, 30, 1, 3), [0, 1500, 2999])
        self.assertEqual(sample_indices(1, 30, 1, 30), [0])
        for fps in [0, float('nan'), float('inf')]:
            with self.assertRaises(ValueError):
                sample_indices(100, fps, 1, 30)

    def test_02_exif_and_cached_input(self):
        from tempfile import TemporaryDirectory
        with TemporaryDirectory(dir=self.area) as temp:
            folder = Path(temp)
            source = folder / 'döndürülmüş.jpg'
            image = Image.new('RGB', (200, 100), 'red')
            exif = Image.Exif(); exif[274] = 6
            image.save(source, exif=exif)
            sources, frames = prepare_frames([source], folder, {}, threading.Event(), lambda _: None)
            self.assertEqual((frames[0]['width'], frames[0]['height']), (100, 200))
            self.assertEqual(frames[0]['sha256'], sha256(folder / frames[0]['file']))
            self.assertEqual(sources[0]['sha256'], sha256(source))

    def test_03_all_models_offline_image_and_video(self):
        self.assertTrue(all(status(verify=True).values()))
        run = run_comparison([self.photo, self.street, self.video], list(CATALOG),
                             {'repeats': 3, 'max_video_frames': 2}, output_root=self.area / 'runs',
                             emit=lambda e: print(e, flush=True))
        report = read_json(run / 'manifest.json')
        self.assertEqual(report['status'], 'complete')
        self.assertEqual(len(report['frames']), 4)
        self.assertIsNone(report['accuracy'])
        frame_ids = [f['id'] for f in report['frames']]
        for key, summary in report['results'].items():
            self.assertEqual(summary['frames'], frame_ids)
            self.assertEqual(summary['measured_calls'], 12)
            self.assertGreater(summary['mean_ms'], 0)
            for frame in report['frames']:
                self.assertEqual(sha256(run / frame['file']), frame['sha256'])
                folder = run / 'results' / key
                result = read_json(folder / (frame['id'] + '.json'))
                self.assertEqual(len(result['samples_ms']), 3)
                with Image.open(folder / result['visual']) as visual:
                    self.assertEqual(visual.size, (frame['width'], frame['height']))
                if 'detections' in result:
                    for d in result['detections']:
                        x1, y1, x2, y2 = d['xyxy']
                        self.assertTrue(0 <= x1 < x2 <= frame['width'])
                        self.assertTrue(0 <= y1 < y2 <= frame['height'])
                        self.assertTrue(.25 <= d['confidence'] <= 1)
                    if frame['id'] == 'f00000':
                        names = {d['class_name'] for d in result['detections']}
                        self.assertTrue({'person', 'bus'}.issubset(names), (key, names))
                elif 'mask_file' in result:
                    mask = np.array(Image.open(folder / result['mask_file']))
                    self.assertTrue(np.isin(mask, range(19)).all())
                    self.assertAlmostEqual(sum(d['percent'] for d in result['regions']), 100, delta=.1)
                else:
                    depth = np.load(folder / result['depth_file'], allow_pickle=False)
                    self.assertEqual(depth.shape, (frame['height'], frame['width']))
                    self.assertTrue(np.isfinite(depth).all() and (depth >= 0).all())
        self.assertTrue((run / 'sureler.csv').is_file())
        self.assertTrue((run / 'rapor.html').is_file())
        write_json(ROOT / 'reports/comparison-verified.json', {'run': str(run), 'models': list(CATALOG),
                   'checks': 'offline workers; 2 photos + 2 video frames; 3 repeats; labels/coordinates/maps/input hashes',
                   'accuracy_evaluated': False, 'results': report['results']})

    def test_04_cancel_preserves_completed_model(self):
        cancel = threading.Event()
        def emit(event):
            if event.get('stage') == 'Model tamamlandı':
                cancel.set()
        run = run_comparison([self.photo], ['yolo26n', 'rfdetrnano'], {'repeats': 1}, cancel, emit, self.area / 'cancel')
        report = read_json(run / 'manifest.json')
        self.assertEqual(report['status'], 'cancelled')
        self.assertEqual(report['results']['yolo26n']['status'], 'complete')
        self.assertNotIn('rfdetrnano', report['results'])
        self.assertTrue((run / 'rapor.html').is_file())

    def test_05_worker_failure_does_not_stop_other_models(self):
        with patch('comparison_runner.subprocess.Popen') as process:
            process.return_value.poll.return_value = 1
            run = run_comparison([self.photo], ['yolo26n', 'rfdetrnano'], output_root=self.area / 'failure')
        report = read_json(run / 'manifest.json')
        self.assertEqual(process.call_count, 2)
        self.assertEqual(report['status'], 'partial')
        self.assertTrue(all(s['status'] == 'error' for s in report['results'].values()))

    def test_06_bad_input_is_reported(self):
        with self.assertRaises(FileNotFoundError):
            run_comparison([self.area / 'missing.jpg'], ['yolo26n'], output_root=self.area / 'bad-input')
        manifest = sorted((self.area / 'bad-input').glob('*/manifest.json'))[-1]
        self.assertEqual(read_json(manifest)['status'], 'error')

    def test_07_active_worker_cancels(self):
        cancel = threading.Event()
        def emit(event):
            if event.get('stage') == 'Model açılıyor':
                cancel.set()
        run = run_comparison([self.photo], ['yolo26n'], cancel=cancel, emit=emit, output_root=self.area / 'active-cancel')
        report = read_json(run / 'manifest.json')
        self.assertEqual(report['status'], 'cancelled')
        self.assertEqual(report['results']['yolo26n']['status'], 'cancelled')

    def test_08_transient_windows_json_lock(self):
        import os
        from comparison_worker import atomic_json
        target = self.area / 'atomic.json'
        atomic_json(target, {'value': 'before'})
        replace = os.replace
        attempts = []
        def transient(source, destination):
            attempts.append(1)
            if len(attempts) == 1:
                self.assertEqual(read_json(target)['value'], 'before')
                raise PermissionError('simulated Windows reader lock')
            replace(source, destination)
        with patch('comparison_worker.os.replace', side_effect=transient):
            atomic_json(target, {'value': 'after'})
        self.assertEqual(len(attempts), 2)
        self.assertEqual(read_json(target)['value'], 'after')


if __name__ == '__main__':
    unittest.main(verbosity=2)
