"""Gerçek GPU ile fotoğraf, video, iptal ve hata yollarının bütünleşme testleri."""
import json
import threading
import unittest
from pathlib import Path

import cv2
import numpy as np

from common import ROOT, write_json
from media_runner import check_installation, media_kind, preview_file, run_media


class MediaTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.area = ROOT / "reports" / "interface_tests"
        cls.area.mkdir(parents=True, exist_ok=True)
        cls.installation = check_installation()
        cls.sample = ROOT / "data/images/bus.jpg"
        cls.video = cls.area / "örnek video.mp4"
        original = cv2.imdecode(np.fromfile(cls.sample, dtype=np.uint8), cv2.IMREAD_COLOR)
        frame = cv2.resize(original, (240, 320))
        writer = cv2.VideoWriter(str(cls.video), cv2.VideoWriter_fourcc(*"mp4v"), 6, (240, 320))
        if not writer.isOpened():
            raise RuntimeError("Test video yazıcısı açılamadı")
        for _ in range(4):
            writer.write(frame)
        writer.release()
        cls.results = {}

    def run_input(self, path, names, save_depth=False, callback=None):
        cancel = threading.Event()
        def notify(event):
            if callback:
                callback(event, cancel)
        return run_media(path, names, 0.25, save_depth, self.installation["device"],
                         notify, cancel, self.area / "outputs")

    def test_01_installation(self):
        self.assertTrue(self.installation["yolo"])
        self.assertTrue(self.installation["depth"])
        self.assertEqual(self.installation["device"], "cuda:0")

    def test_02_photo_both(self):
        output, report = self.run_input(self.sample, ["yolo", "depth"])
        self.assertEqual(report["status"], "complete")
        self.assertTrue((output / "yolo.png").is_file())
        self.assertTrue((output / "depth.png").is_file())
        depth = np.load(output / "depth_m.npy", allow_pickle=False)
        self.assertEqual(depth.shape, (1080, 810))
        self.assertEqual(depth.dtype, np.float32)
        self.assertTrue(np.isfinite(depth).all())
        self.assertGreater(np.unique(depth).size, 256)
        self.assertIn("bus", [d["class_name"] for d in report["result"]["yolo"]["detections"]])
        self.results["photo"] = str(output)

    def test_03_video_both_and_raw(self):
        output, report = self.run_input(self.video, ["yolo", "depth"], save_depth=True)
        self.assertEqual(report["status"], "complete")
        self.assertEqual(report["processed_frames"], 4)
        for name in ("yolo", "depth"):
            capture = cv2.VideoCapture(str(output / f"{name}.mp4"))
            try:
                self.assertEqual(round(capture.get(cv2.CAP_PROP_FPS)), 6)
                frames = 0
                while capture.read()[0]:
                    frames += 1
                self.assertEqual(frames, 4)
            finally:
                capture.release()
        self.assertEqual(len((output / "frames.jsonl").read_text(encoding="utf-8").splitlines()), 4)
        arrays = list((output / "depth_arrays").glob("*.npz"))
        self.assertEqual(len(arrays), 4)
        with np.load(arrays[0], allow_pickle=False) as data:
            self.assertEqual(data["aligned_m"].shape, (320, 240))
        self.results["video"] = str(output)

    def test_04_cancel_releases_video(self):
        def cancel_after_first(event, cancel):
            if event["type"] == "preview":
                cancel.set()
        output, report = self.run_input(self.video, ["yolo"], callback=cancel_after_first)
        self.assertEqual(report["status"], "cancelled")
        self.assertEqual(report["processed_frames"], 1)
        capture = cv2.VideoCapture(str(output / "yolo.mp4"))
        try:
            self.assertTrue(capture.read()[0])
        finally:
            capture.release()
        self.results["cancelled"] = str(output)

    def test_05_bad_inputs(self):
        with self.assertRaises(FileNotFoundError):
            media_kind(self.area / "yok.jpg")
        invalid = self.area / "bozuk.mp4"
        invalid.write_bytes(b"not a video")
        with self.assertRaises(ValueError):
            preview_file(invalid)
        with self.assertRaises(ValueError):
            self.run_input(self.sample, [])

    def test_06_depth_alone(self):
        output, report = self.run_input(self.sample, ["depth"])
        self.assertEqual(report["status"], "complete")
        self.assertFalse((output / "yolo.png").exists())
        self.assertTrue((output / "depth_m.npy").exists())
        self.results["depth_only"] = str(output)

    @classmethod
    def tearDownClass(cls):
        write_json(cls.area / "results.json", cls.results)


if __name__ == "__main__":
    unittest.main(verbosity=2)
