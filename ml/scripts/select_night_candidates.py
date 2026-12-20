"""Freeze validation-based choice before using an independent COCO test split."""
import argparse
import hashlib
import json
from pathlib import Path

from audit_training_data import TARGET_COCO

ROOT=Path(__file__).resolve().parents[2]
RUN=ROOT/"ml/night-runs"
C=RUN/"controlled"
DATA=Path(r"C:\Users\ada ay\Desktop\bitirme_projesi\ml\datasets\coco-pilot\dataset.yaml")


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def score(name, weights):
    metrics=read(C/f"supplemental-{name}-target-recall.json")
    classes=metrics["per_class"]
    from prepare_coco import NAMES
    recalls=[classes[NAMES[i]]["recall"] for i in TARGET_COCO if classes[NAMES[i]]["recall"] is not None]
    return {"name":name,"weights":str(weights),"sha256":hashlib.sha256(weights.read_bytes()).hexdigest(),
            "recall":metrics["target_coco_recall"],"missed":metrics["target_coco_fn"],
            "ground_truth":metrics["target_coco_gt"],"macro_recall":sum(recalls)/len(recalls),
            "per_class":{NAMES[i]:classes[NAMES[i]] for i in TARGET_COCO}}


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--output",type=Path,default=C/"selection.json")
    args=parser.parse_args()
    if args.output.exists():
        raise ValueError("Validation selection already frozen")
    original={
        "detect":score("original-yolo26n",RUN/"yolo26n.pt"),
        "segment":score("original-yoloe",RUN/"yoloe-26n-seg.pt")
    }
    candidates={
        "detect":[score("pilot-yolo26n",RUN/"yolo26n-coco-pilot/weights/best.pt")],
        "segment":[score("pilot-yoloe",RUN/"yoloe-coco-seg-pilot/weights/best.pt")]
    }
    for path in sorted(C.glob("*-manifest.json")):
        manifest=read(path)
        name=path.name.removesuffix("-manifest.json")
        if manifest["status"]!="complete":
            continue
        kind="segment" if name.startswith("yoloe") else "detect"
        candidates[kind].append(score(name,Path(manifest["best"])))
    winners={kind:max(values,key=lambda row:(row["recall"],row["macro_recall"])) for kind,values in candidates.items()}
    result={"selection_basis":"frozen common supplemental validation only: highest fixed threshold target recall, then target macro recall",
            "confidence":.25,"iou":.5,"original":original,"candidates":candidates,"selected":winners,
            "note":"selection of trained research candidate, deployment requires independent safety and device evidence"}
    with args.output.open("x",encoding="utf-8") as stream:
        json.dump(result,stream,indent=2)
    for kind,winner in winners.items():
        print(kind,winner["name"],winner["recall"],winner["macro_recall"])


if __name__=="__main__":
    main()
