"""Selection, label ambiguity and v3 checkpoint/data binding regression tests."""
import hashlib
import json
from pathlib import Path
import platform
import shutil
import tempfile
from types import SimpleNamespace
import unittest
import zipfile

import numpy as np
from PIL import Image

from expand_sanpo import CLASSES, POLICY, diverse_order, spaced_frames, strict_boxes, candidate
from prepare_kaggle_expanded import build
from sanpo_boxes import AmbiguousInstanceError, mask_boxes, SANPO


class SelectionTests(unittest.TestCase):
    def test_unlabeled_people_regions_exclude_entire_frame_and_old_cache_is_rechecked(self):
        with tempfile.TemporaryDirectory() as temp:
            cache = Path(temp)
            mask = np.zeros((40,40,3),dtype=np.uint8)
            mask[:,:,0] = 1  # Fully labelled road background.
            mask[:10,:10] = 0  # Unknown foreground must not become detector negatives.
            path = cache / "session/camera_head/left/segmentation_masks/000000.png"
            path.parent.mkdir(parents=True)
            Image.fromarray(mask).save(path)
            old = cache / "frame-audits/sanpo_session_camera_head_000000.json"
            old.parent.mkdir()
            old.write_text(json.dumps(dict(action="eligible")))
            report = candidate(("session","camera_head",0,cache))
            self.assertEqual(report["action"],"excluded_unlabeled_region")
            self.assertAlmostEqual(report["unlabeled_fraction"],.0625)

    def test_grouped_box_extrema_match_reference_pixel_regions(self):
        rng = np.random.default_rng(42)
        mask = np.zeros((90,120,3),dtype=np.uint8)
        mask[:,:,0] = rng.choice(list(SANPO),size=(90,120))
        mask[:,:,1] = rng.integers(0,3,size=(90,120))
        mask[:,:,2] = rng.integers(1,5,size=(90,120))
        instance = mask[:,:,1].astype(np.int32)*256+mask[:,:,2]
        expected = []
        for source_id,class_id in SANPO.items():
            for identifier in np.unique(instance[mask[:,:,0]==source_id]).tolist():
                ys,xs = np.where((mask[:,:,0]==source_id)&(instance==identifier))
                if len(xs)>=20:
                    expected.append(dict(class_id=class_id,source_id=source_id,instance_id=identifier,
                                         xyxy=[int(xs.min()),int(ys.min()),int(xs.max())+1,int(ys.max())+1],pixels=len(xs)))
        self.assertEqual(mask_boxes(mask),expected)

    def test_human_frame_spacing_covers_session(self):
        frames = list(range(0, 450, 6))
        result = spaced_frames(frames)
        self.assertTrue(set(result) <= set(frames))
        self.assertTrue(all(b-a >= 18 for a,b in zip(result,result[1:])))
        self.assertEqual(result[0], 0)
        self.assertGreater(result[-1], 420)

    def test_all_six_panoptic_classes_reject_ambiguous_zero_ids(self):
        for source_id in (12,23,24,28,5,15):
            mask = np.zeros((40,40,3), dtype=np.uint8)
            mask[5:15,5:15] = [source_id,0,0]
            with self.subTest(source=source_id), self.assertRaises(AmbiguousInstanceError):
                strict_boxes(mask)

    def test_occluded_valid_instance_remains_one_box(self):
        mask = np.zeros((40,40,3), dtype=np.uint8)
        mask[:5,:5] = [28,1,1]
        mask[20:25,20:25] = [28,1,1]
        result = strict_boxes(mask)
        self.assertEqual(len(result),1)
        self.assertEqual(result[0]["xyxy"],[0,0,25,25])

    def test_rare_scene_tags_selected_before_repeated_tags(self):
        rows = [dict(session=str(i),tags=["urban","sunny"]) for i in range(10)]
        rows += [dict(session="rare",tags=["rural","cloudy","stairs"])]
        result = diverse_order(rows)
        self.assertEqual(result[0]["session"], "rare")
        self.assertEqual(result, diverse_order(rows))


class NotebookTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        root = Path(self.temp.name)
        self.data = root / "input/data"
        (self.data / "audit").mkdir(parents=True)
        (self.data / "reference").mkdir()
        (self.data / "reference/previous-best.pt").write_bytes(b"reference")
        (self.data / "yolo26n.pt").write_bytes(b"base")
        (self.data / "manifest.json").write_text(json.dumps(dict(classes=CLASSES,label_policy=POLICY)))
        counts = dict(train=1,val=1,test=1)
        (self.data / "audit/verification.json").write_text(json.dumps(dict(status="passed",counts=counts)))
        (self.data / "audit/expansion-summary.json").write_text(json.dumps(dict(sanpo_counts=dict(train=1,val=1))))
        (self.data / "frozen-v2-val.txt").write_text("./images/val/a.jpg\n")
        for split in counts:
            (self.data / "images" / split).mkdir(parents=True)
            (self.data / "labels" / split).mkdir(parents=True)
            (self.data / "images" / split / "a.jpg").write_bytes(b"image-" + split.encode())
            (self.data / "labels" / split / "a.txt").write_text("0 0.5 0.5 0.2 0.2")
        self.nb = build(self.data, root / "v3.ipynb")
        self.env = dict(Path=Path, json=json, zipfile=zipfile, shutil=shutil, hashlib=hashlib, platform=platform,
                        INPUT=root / "input", WORK=root / "work", ROOT=root / "work/data", RUN=root / "work/runs/v3",
                        DATA_DIR=str(self.data), ARCHIVE_PATH="", RESUME_CHECKPOINT="")
        exec(self.code(2),self.env)

    def code(self,index):
        return "".join(self.nb["cells"][index]["source"])

    def checkpoint(self, with_metadata=True):
        source = Path(self.temp.name) / "input/previous/weights/last.pt"
        source.parent.mkdir(parents=True)
        source.write_bytes(b"checkpoint")
        if with_metadata:
            metadata = dict(dataset_sha256=self.env["dataset_sha256"](self.data))
            (source.parent.parent / "kaggle-run.json").write_text(json.dumps(metadata))
        self.env["RESUME_CHECKPOINT"] = str(source)
        return source

    def run_training(self, state=None):
        calls = []
        class FakeYOLO:
            def __init__(self,path):
                self.names = dict(enumerate(CLASSES))
                self.ckpt = state
                self.callbacks = {}
            def add_callback(self,event,callback):
                self.callbacks[event] = callback
            def train(self,**kwargs):
                calls.append(kwargs)
                destination = Path(kwargs.get("save_dir") or Path(kwargs["project"])/kwargs["name"])
                destination.mkdir(parents=True,exist_ok=True)
                self.callbacks["on_train_start"](SimpleNamespace(save_dir=destination))
        self.env.update(YOLO=FakeYOLO,
                        torch=SimpleNamespace(__version__="fake",cuda=SimpleNamespace(get_device_name=lambda i:"fake GPU")),
                        ultralytics=SimpleNamespace(__version__="8.4.189"))
        exec(self.code(5),self.env)
        return calls

    def test_new_run_binds_hash_and_creates_frozen_config(self):
        exec(self.code(3),self.env)
        self.assertTrue(self.env["frozen_config"].is_file())
        self.assertIn("frozen-v2-val.txt",self.env["frozen_config"].read_text())
        self.assertIsNone(self.env["resume_source"])
        calls = self.run_training()
        self.assertEqual((calls[0]["epochs"],calls[0]["imgsz"],calls[0]["batch"],calls[0]["patience"]),(50,640,8,10))
        metadata = json.loads(self.env["metadata_path"].read_text())
        self.assertEqual(metadata["initial_checkpoint_sha256"],hashlib.sha256(b"base").hexdigest())
        self.assertIsNone(metadata["resume_checkpoint_sha256"])

    def test_changed_data_is_rejected_even_for_fresh_training(self):
        (self.data / "images/train/a.jpg").write_bytes(b"modified")
        with self.assertRaises(AssertionError):
            exec(self.code(3),self.env)

    def test_v2_checkpoint_without_v3_metadata_is_rejected(self):
        self.checkpoint(with_metadata=False)
        with self.assertRaisesRegex(ValueError,"kaggle-run.json"):
            exec(self.code(3),self.env)

    def test_matching_v3_checkpoint_is_restored(self):
        source = self.checkpoint()
        exec(self.code(3),self.env)
        self.assertEqual(self.env["last"].read_bytes(),source.read_bytes())
        calls = self.run_training(dict(epoch=4,optimizer={},train_args=dict(epochs=50)))
        self.assertTrue(calls[0]["resume"])
        self.assertEqual(calls[0]["data"],str(self.env["config"]))
        metadata = json.loads(self.env["metadata_path"].read_text())
        self.assertEqual(metadata["resume_checkpoint_sha256"],hashlib.sha256(b"checkpoint").hexdigest())

    def test_foreign_run_metadata_is_rejected(self):
        source = self.checkpoint()
        (source.parent.parent / "kaggle-run.json").write_text(json.dumps(dict(dataset_sha256="different")))
        with self.assertRaises(AssertionError):
            exec(self.code(3),self.env)


if __name__ == "__main__":
    unittest.main()
