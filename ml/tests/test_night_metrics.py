import csv
import json
import sys
import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"scripts"))
from audit_training_data import audit
from evaluate_eshot_ocr import FIELDS, evaluate, read_manifest
from evaluate_target_recall import iou
from train_ground_segmentation import metrics


class NightMetricsTest(unittest.TestCase):
    def test_iou_and_class_iou(self):
        np.testing.assert_allclose(iou(np.array([0,0,2,2]),np.array([[0,0,2,2],[1,1,3,3]])),[1,1/7])
        matrix=np.zeros((19,19),dtype=int)
        matrix[0,0]=3
        matrix[0,1]=1
        matrix[1,1]=2
        result=metrics(matrix)
        self.assertAlmostEqual(result["iou"]["road"],.75)
        self.assertAlmostEqual(result["iou"]["sidewalk"],2/3)
        self.assertIsNone(result["iou"]["building"])

    def test_ocr_unrecorded_and_ambiguous_count(self):
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory)
            manifest=root/"manifest.csv"
            with manifest.open("w",newline="",encoding="utf-8") as stream:
                writer=csv.writer(stream)
                writer.writerow(FIELDS)
                for i in range(3):
                    Image.new("RGB",(16,16),(i*60,0,0)).save(root/f"{i}.png")
                    writer.writerow([str(i),f"{i}.png","619",f"s{i}","test","day","front","near","owner permission"])
            path=root/"test.jsonl"
            rows=[
                {"sample_id":"uuid-0","sample_name":"0","expected_line":"619","candidates":["619"],"outcome":"EXACT_MATCH","photo_read_elapsed_ms":10},
                {"sample_id":"uuid-1","sample_name":"1","expected_line":"619","candidates":["619","12"],"outcome":"AMBIGUOUS","photo_read_elapsed_ms":20},
            ]
            path.write_text("\n".join(json.dumps(row) for row in rows))
            result=evaluate(read_manifest(manifest),[path],"test")
            self.assertEqual(result["outcomes"]["UNRECORDED"],1)
            self.assertAlmostEqual(result["exact_match_all_expected"],1/3)
            self.assertEqual(result["p95_ms"],20)

    def test_cross_split_duplicate_and_invalid_box(self):
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory)
            for split in ("train2017","val2017"):
                (root/"images"/split).mkdir(parents=True)
                (root/"labels"/split).mkdir(parents=True)
                Image.new("RGB",(16,16)).save(root/"images"/split/"1.jpg")
                (root/"labels"/split/"1.txt").write_text("0 0.5 0.5 1.5 1\n")
            # Audit targets use the full COCO label order, regardless of split coverage.
            from prepare_coco import NAMES
            config=root/"data.yaml"
            config.write_text(json.dumps({"path":str(root),"train":"images/train2017","val":"images/val2017","names":NAMES}))
            result=audit(config)
            self.assertEqual(len(result["errors"]),2)
            self.assertEqual(len(result["duplicate_images"]),1)
            self.assertIn("1",result["cross_split_ids"])


if __name__=="__main__":
    unittest.main()
