import io
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import numpy as np
from PIL import Image
from sanpo_boxes import AmbiguousInstanceError, mask_boxes, yolo_lines
from rebuild_sanpo_labels import rebuild


class SanpoBoxesTest(unittest.TestCase):
    def test_zero_id_poles_are_rejected_instead_of_one_frame_wide_box(self):
        mask = np.zeros((40, 40, 3), dtype=np.uint8)
        mask[0:10, 1:3] = [24, 0, 0]
        mask[20:30, 35:37] = [24, 0, 0]
        with self.assertRaises(AmbiguousInstanceError):
            mask_boxes(mask)

    def test_zero_id_tree_is_also_rejected(self):
        mask = np.zeros((20, 20, 3), dtype=np.uint8)
        mask[0:10, 0:5] = [28, 0, 0]
        with self.assertRaises(AmbiguousInstanceError):
            yolo_lines(mask)

    def test_valid_occluded_tree_instance_is_not_split(self):
        mask = np.zeros((40, 40, 3), dtype=np.uint8)
        mask[0:5, 0:5] = [28, 0, 1]
        mask[20:25, 10:15] = [28, 0, 1]
        boxes = mask_boxes(mask)
        self.assertEqual(len(boxes), 1)
        self.assertEqual(boxes[0]["xyxy"], [0, 0, 15, 25])
        self.assertEqual(boxes[0]["class_id"], 3)

    def test_high_byte_instance_ids_remain_distinct(self):
        mask = np.zeros((30, 30, 3), dtype=np.uint8)
        mask[0:5, 0:5] = [24, 1, 1]
        mask[20:25, 20:25] = [24, 2, 1]
        self.assertEqual([b["instance_id"] for b in mask_boxes(mask)], [257, 513])

    def test_minimum_area_and_frame_edge_coordinates(self):
        mask = np.zeros((20, 20, 3), dtype=np.uint8)
        mask[0:4, 0:5] = [28, 0, 1]
        mask[19:20, 1:20] = [24, 0, 2]
        boxes = mask_boxes(mask)
        self.assertEqual(len(boxes), 1)
        self.assertEqual(yolo_lines(mask), ["3 0.12500000 0.10000000 0.25000000 0.20000000"])

    def test_entire_ambiguous_frame_is_excluded_and_test_is_unchanged(self):
        with tempfile.TemporaryDirectory() as temp:
            source = Path(temp) / "source"
            output = Path(temp) / "output"
            rows = []
            for split in ("train", "val", "test"):
                (source / "images" / split).mkdir(parents=True)
                (source / "labels" / split).mkdir(parents=True)
            (source / "source-masks").mkdir()
            for split, session, ambiguous in [("train", "a", True), ("val", "b", False)]:
                stem = f"sanpo_{session}_000000"
                im = Image.new("RGB", (40, 40), "red" if ambiguous else "blue")
                im.save(source / "images" / split / (stem + ".png"))
                mask = np.zeros((40, 40, 3), dtype=np.uint8)
                mask[:5, :5] = [24, 0, 0 if ambiguous else 1]
                mask[10:15, 10:15] = [12, 0, 1]
                Image.fromarray(mask).save(source / "source-masks" / (stem + ".png"))
                label = "2 0.0625 0.0625 0.125 0.125" if ambiguous else "\n".join(yolo_lines(mask))
                (source / "labels" / split / (stem + ".txt")).write_text(label)
                rows.append(dict(id=stem, source="SANPO-Real", split=split, session=session,
                                 camera="camera_head", mask_url=f"https://example.test/{session}/segmentation_masks/000000.png"))
            Image.new("RGB", (40, 40), "green").save(source / "images/test/test.png")
            test_label = source / "labels/test/test.txt"
            test_label.write_text("0 0.5 0.5 0.2 0.2")
            rows.append(dict(id="test.png", source="COCO", split="test"))
            classes = ["person", "traffic light", "pole", "tree", "crosswalk", "stairs"]
            (source / "manifest.json").write_text(json.dumps({"classes": classes, "provenance": rows}))
            (source / "base-source-manifest.json").write_text("{}")
            def fetch(url, **kwargs):
                if url.endswith("labelmap.json"):
                    value = {"pole": 24, "tree": 28}
                elif url.endswith("labeltype.json"):
                    value = {"pole": "panoptic", "tree": "panoptic"}
                elif url.endswith(".py"):
                    return io.BytesIO(b"# official decoder fixture")
                else:
                    value = {"0": "HUMAN_ANNOTATED"}
                return io.BytesIO(json.dumps(value).encode())
            with patch("rebuild_sanpo_labels.urllib.request.urlopen", side_effect=fetch):
                summary = rebuild(source, output)
            self.assertEqual(summary["excluded_frames"], 1)
            self.assertEqual(list((output / "images/train").iterdir()), [])
            self.assertEqual(list((output / "labels/train").iterdir()), [])
            self.assertTrue((source / "images/train/sanpo_a_000000.png").exists())
            self.assertEqual((output / "labels/test/test.txt").read_bytes(), test_label.read_bytes())
            self.assertEqual((output / "labels/val/sanpo_b_000000.txt").read_bytes(), (source / "labels/val/sanpo_b_000000.txt").read_bytes())


if __name__ == "__main__":
    unittest.main()
