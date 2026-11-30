import importlib.util
from contextlib import redirect_stderr, redirect_stdout
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch


spec = importlib.util.spec_from_file_location(
    "prepare_coco", Path(__file__).resolve().parents[1] / "scripts" / "prepare_coco.py")
coco = importlib.util.module_from_spec(spec)
spec.loader.exec_module(coco)


class CocoPreparationTest(unittest.TestCase):
    def test_sparse_category_ids_keep_yolo_class_identity(self):
        self.assertEqual(len(coco.CLASS_MAP), 80)
        for category, class_id, name in ((1, 0, "person"), (6, 5, "bus"),
                                         (33, 28, "suitcase"), (62, 56, "chair"),
                                         (90, 79, "toothbrush")):
            self.assertEqual(coco.CLASS_MAP[category], class_id)
            self.assertEqual(coco.NAMES[class_id], name)

    def test_boxes_normalized_and_clipped_to_image(self):
        image = {"width": 100, "height": 200}
        annotation = {"category_id": 6, "bbox": [10, 20, 40, 80]}
        self.assertEqual(coco.yolo_box(annotation, image),
                         "5 0.30000000 0.30000000 0.40000000 0.40000000")
        annotation["bbox"] = [-10, 180, 30, 40]
        self.assertEqual(coco.yolo_box(annotation, image),
                         "5 0.10000000 0.95000000 0.20000000 0.10000000")

    def test_invalid_boxes_fail_instead_of_becoming_background(self):
        for box in ([0, 0, 0, 10], [101, 0, 10, 10], [0, 0, float("nan"), 1]):
            with self.subTest(box=box), self.assertRaises(ValueError):
                coco.yolo_box({"category_id": 1, "bbox": box}, {"width": 100, "height": 100})

    def test_truncated_download_is_not_published(self):
        response = io.BytesIO(b"abc")
        response.headers = {"Content-Length": "10"}
        with tempfile.TemporaryDirectory() as directory:
            target = Path(directory) / "image.jpg"
            with patch.object(coco, "urlopen", return_value=response), \
                    redirect_stdout(io.StringIO()), self.assertRaises(OSError):
                coco.download("http://test/image.jpg", target)
            self.assertFalse(target.exists())
            self.assertTrue(target.with_suffix(".jpg.part").exists())

    def test_crowd_image_excluded_and_selection_repeatable(self):
        data = {"images": [{"id": n} for n in range(10)],
                "annotations": [{"image_id": 1, "iscrowd": 1},
                                {"image_id": 1, "iscrowd": 0}]}
        images, _ = coco.select_images(data, 9, 42)
        self.assertNotIn(1, [image["id"] for image in images])
        reverse = {**data, "images": list(reversed(data["images"]))}
        self.assertEqual(images, coco.select_images(reverse, 9, 42)[0])
        with self.assertRaises(ValueError):
            coco.select_images(data, 10, 42)

    def test_complete_pipeline_writes_separate_splits_manifest_and_config(self):
        def fake_annotations(cache, split):
            image_id = 10 if split == "train2017" else 20
            return {"images": [{"id": image_id, "width": 100, "height": 100,
                                "license": 1}],
                    "annotations": [{"image_id": image_id, "category_id": 6,
                                     "bbox": [0, 0, 50, 50]}]}, "test-sha256"

        def fake_download(url, target):
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(b"test-image")

        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "pilot"
            argv = ["prepare_coco.py", "--output", str(output),
                    "--train-count", "1", "--val-count", "1"]
            with patch("sys.argv", argv), patch.object(coco, "load_annotations", fake_annotations), \
                    patch.object(coco, "download", fake_download):
                with redirect_stdout(io.StringIO()):
                    coco.main()
                with self.assertRaises(SystemExit), redirect_stderr(io.StringIO()):
                    coco.main()  # Mevcut çıktıyla yeni seçimin karışmasına izin verme.
            report = json.loads((output / "manifest.json").read_text(encoding="utf-8"))
            self.assertEqual(len(report["classes"]), 80)
            self.assertEqual(report["splits"]["train2017"]["images"][0]["id"], 10)
            self.assertEqual(report["splits"]["val2017"]["images"][0]["id"], 20)
            self.assertEqual(report["splits"]["train2017"]["boxes_per_class"]["bus"], 1)
            self.assertEqual(report["splits"]["train2017"]["boxes_per_class"]["chair"], 0)
            self.assertIn("  56: \"chair\"", (output / "dataset.yaml").read_text(encoding="utf-8"))
            self.assertTrue((output / "labels/val2017/000000000020.txt").exists())


if __name__ == "__main__":
    unittest.main()
