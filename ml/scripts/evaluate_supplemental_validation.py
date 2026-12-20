"""Score all completed sources/candidates on the same frozen larger validation split."""
import argparse
import json
from pathlib import Path
from ultralytics import YOLO, YOLOE
from controlled_training import evaluate
from evaluate_target_recall import evaluate as target_recall

ROOT=Path(__file__).resolve().parents[2]
RUN=ROOT/"ml/night-runs"
C=RUN/"controlled"


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--recall-only',action='store_true')
    parser.add_argument('--names',nargs='*')
    args=parser.parse_args()
    candidates=[
        ("original-yolo26n",RUN/"yolo26n.pt",False),
        ("pilot-yolo26n",RUN/"yolo26n-coco-pilot/weights/best.pt",False),
        ("original-yoloe",RUN/"yoloe-26n-seg.pt",True),
        ("pilot-yoloe",RUN/"yoloe-coco-seg-pilot/weights/best.pt",True),
    ]
    for path in sorted(C.glob("*-manifest.json")):
        manifest=json.loads(path.read_text(encoding="utf-8"))
        name=path.name.removesuffix("-manifest.json")
        if manifest["status"]=="complete":
            candidates.append((name,Path(manifest["best"]),name.startswith("yoloe")))
    for name,weights,segment in candidates:
        if args.names and name not in args.names:
            continue
        dataset=ROOT/"ml/datasets"/("coco-seg-validation-expanded" if segment else "coco-validation-expanded")/"dataset.yaml"
        tag=f"supplemental-{name}"
        if not args.recall_only and not (C/f"{tag}.json").exists():
            evaluate(weights,dataset,tag,YOLOE if segment else YOLO,1 if segment else 2)
        file=C/f"{tag}-target-recall.json"
        if not file.exists():
            result=target_recall(weights,dataset,"val",segment)
            file.write_text(json.dumps(result,indent=2),encoding="utf-8")
            print(name,result["target_coco_recall"],result["target_coco_fn"],flush=True)


if __name__=="__main__":
    main()
