"""Notebook dosya/resume akışını GPU, torch veya Kaggle ağı olmadan doğrular."""
import hashlib
import json
import platform
import shutil
import tempfile
import unittest
import zipfile
from pathlib import Path
from types import SimpleNamespace

NOTEBOOK = Path(__file__).with_name("kaggle-yolo-sanpo.ipynb")
CLASSES = ["person", "traffic light", "pole", "tree", "crosswalk", "stairs"]


class KaggleNotebookTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        root = Path(self.temp.name)
        self.input = root / "input"
        self.input.mkdir()
        self.work = root / "working"
        self.work.mkdir()
        self.nb = json.loads(NOTEBOOK.read_text(encoding="utf-8"))
        self.code = lambda i: "".join(self.nb["cells"][i]["source"])
        self.env = dict(Path=Path, json=json, zipfile=zipfile, shutil=shutil,
                        hashlib=hashlib, platform=platform, INPUT=self.input,
                        WORK=self.work, ROOT=self.work / "sanpo-yolo",
                        RUN=self.work / "yolo-sanpo-six" / "pilot",
                        DATA_DIR="", ARCHIVE_PATH="", RESUME_CHECKPOINT="")
        exec(self.code(2), self.env)
        with zipfile.ZipFile(self.input / "sanpo-yolo-colab.zip", "w") as z:
            z.writestr("manifest.json", json.dumps({"classes": CLASSES}))
            z.writestr("yolo26n.pt", "fake base model")
            for split in ("train", "val", "test"):
                z.writestr(f"images/{split}/a.jpg", b"fake image")
                z.writestr(f"labels/{split}/a.txt", "0 0.5 0.5 0.2 0.2")

    def checkpoint(self):
        run = self.input / "previous" / "pilot"
        weights = run / "weights"
        weights.mkdir(parents=True)
        (weights / "last.pt").write_bytes(b"fake checkpoint")
        (weights / "best.pt").write_bytes(b"fake best")
        (run / "results.csv").write_text("epoch,time\n1,12\n")
        return weights / "last.pt"

    def run_training(self, state=None):
        calls = []
        run = self.env["RUN"]
        class FakeYOLO:
            def __init__(self, path):
                self.ckpt = state
                self.names = dict(enumerate(CLASSES))
                self.callbacks = {}
            def add_callback(self, event, fn):
                self.callbacks[event] = fn
            def train(self, **kwargs):
                calls.append(kwargs)
                output = Path(kwargs["save_dir"]) if "save_dir" in kwargs else Path(kwargs["project"]) / kwargs["name"]
                output.mkdir(parents=True, exist_ok=True)
                self.callbacks["on_train_start"](SimpleNamespace(save_dir=output))
        self.env.update(YOLO=FakeYOLO,
                        torch=SimpleNamespace(__version__="fake", cuda=SimpleNamespace(get_device_name=lambda i: "fake GPU")),
                        ultralytics=SimpleNamespace(__version__="8.4.189"))
        exec(self.code(4), self.env)
        return calls

    def test_cells_compile(self):
        for i, cell in enumerate(self.nb["cells"]):
            if cell["cell_type"] == "code":
                compile(self.code(i), f"cell-{i}", "exec")

    def test_fresh_run_uses_original_settings_and_writable_yaml(self):
        exec(self.code(3), self.env)
        config = self.env["config"].read_text()
        self.assertIn("\ntrain: images/train\n", config)
        self.assertNotIn("/content/", config)
        calls = self.run_training()
        self.assertEqual(len(calls), 1)
        self.assertEqual((calls[0]["epochs"], calls[0]["imgsz"], calls[0]["batch"]), (20, 640, 8))
        self.assertEqual(calls[0]["save_period"], 1)
        self.assertTrue(self.env["metadata_path"].is_file())

    def test_colab_checkpoint_is_copied_and_resumed_with_new_paths(self):
        source = self.checkpoint()
        self.env["RESUME_CHECKPOINT"] = str(source)
        exec(self.code(3), self.env)
        self.assertEqual(self.env["last"].read_bytes(), source.read_bytes())
        self.assertTrue((self.env["RUN"] / "results.csv").exists())
        self.assertTrue((self.env["last"].parent / "best.pt").exists())
        calls = self.run_training({"epoch": 4, "optimizer": {"state": {}}, "train_args": {"epochs": 20}})
        self.assertTrue(calls[0]["resume"])
        self.assertEqual(calls[0]["data"], str(self.env["config"]))
        self.assertEqual(calls[0]["save_dir"], str(self.env["RUN"]))
        self.assertEqual(source.read_bytes(), b"fake checkpoint")

    def test_finished_checkpoint_never_starts_new_training(self):
        source = self.checkpoint()
        self.env["RESUME_CHECKPOINT"] = str(source)
        exec(self.code(3), self.env)
        calls = self.run_training({"epoch": -1, "optimizer": None, "train_args": {"epochs": 20}})
        self.assertEqual(calls, [])

    def test_ambiguous_checkpoints_require_explicit_selection(self):
        first = self.checkpoint()
        other = self.input / "other" / "last.pt"
        other.parent.mkdir()
        other.write_bytes(b"other")
        with self.assertRaises(ValueError):
            self.env["select_input"]("", "last.pt")
        self.assertEqual(self.env["select_input"](str(first), "last.pt"), first)

    def test_changed_dataset_is_rejected_before_resume(self):
        source = self.checkpoint()
        self.env["RESUME_CHECKPOINT"] = str(source)
        (source.parent.parent / "kaggle-run.json").write_text(json.dumps({"archive_sha256": "different"}))
        with self.assertRaises(AssertionError):
            exec(self.code(3), self.env)

    def unpack_input(self):
        archive = self.input / "sanpo-yolo-colab.zip"
        source = self.input / "datasets" / "adaaayy" / "sanpo-yolo"
        with zipfile.ZipFile(archive) as z:
            z.extractall(source)
        archive.unlink()
        return source

    def test_unpacked_kaggle_dataset_is_automatically_copied(self):
        source = self.unpack_input()
        exec(self.code(3), self.env)
        self.assertIsNone(self.env["archive_hash"])
        self.assertTrue(self.env["config"].is_file())
        self.assertFalse((source / "dataset.yaml").exists())
        self.assertEqual(len(self.run_training()), 1)

    def test_zip_and_unpacked_data_have_identical_resume_hash(self):
        exec(self.code(3), self.env)
        expected = self.env["data_hash"]
        source = self.unpack_input()
        checkpoint = self.checkpoint()
        self.env["RESUME_CHECKPOINT"] = str(checkpoint)
        (self.input / "previous" / "pilot" / "kaggle-run.json").write_text(json.dumps({"dataset_sha256": expected}))
        self.env["DATA_DIR"] = str(source)
        exec(self.code(3), self.env)
        self.assertEqual(self.env["data_hash"], expected)
        self.assertEqual(len(self.run_training({"epoch": 4, "optimizer": {}, "train_args": {"epochs": 20}})), 1)

    def test_changed_image_is_rejected_when_resuming_unpacked_data(self):
        source = self.unpack_input()
        before = self.env["dataset_sha256"](source)
        checkpoint = self.checkpoint()
        self.env["RESUME_CHECKPOINT"] = str(checkpoint)
        (checkpoint.parent.parent / "kaggle-run.json").write_text(json.dumps({"dataset_sha256": before}))
        (source / "images/train/a.jpg").write_bytes(b"changed image")
        with self.assertRaises(AssertionError):
            exec(self.code(3), self.env)

    def test_unrelated_input_checkpoint_is_not_automatically_selected(self):
        self.checkpoint()
        exec(self.code(3), self.env)
        self.assertIsNone(self.env["resume_source"])
        self.assertFalse(self.env["last"].exists())
        self.assertEqual(len(self.run_training()), 1)

    def test_archive_cannot_write_outside_data_directory(self):
        archive = self.input / "unsafe.zip"
        with zipfile.ZipFile(archive, "w") as z:
            z.writestr("../escaped.txt", "outside")
        with self.assertRaises(ValueError):
            self.env["extract_data"](archive, self.env["ROOT"])
        self.assertFalse((self.work / "escaped.txt").exists())

    def test_existing_incomplete_output_is_not_silently_overwritten(self):
        exec(self.code(3), self.env)
        self.env["RUN"].mkdir(parents=True)
        (self.env["RUN"] / "args.yaml").write_text("previous")
        with self.assertRaises(RuntimeError):
            self.run_training()


if __name__ == "__main__":
    unittest.main()
