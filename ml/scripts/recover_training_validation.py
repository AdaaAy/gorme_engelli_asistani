"""Recover post-training validation without retraining a completed checkpoint."""
import argparse
import json
import time
from pathlib import Path

import torch
from ultralytics import YOLO, YOLOE
from controlled_training import OUTPUT, evaluate, write_json, digest
from evaluate_target_recall import evaluate as target_recall


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("name")
    args=parser.parse_args()
    name=args.name
    path=OUTPUT/f"{name}-manifest.json"
    previous=json.loads(path.read_text(encoding="utf-8"))
    if previous["status"]!="failed":
        raise ValueError("Expected post-training failure manifest")
    checkpoint=OUTPUT/name/"weights/best.pt"
    last=OUTPUT/name/"weights/last.pt"
    state=torch.load(last,map_location="cpu",weights_only=False)
    if state.get("optimizer") is not None or state.get("epoch",-1)>=0:
        raise ValueError("Last checkpoint appears resumable; do not mark training complete")
    del state
    original=OUTPUT/f"{name}-before-validation-recovery.json"
    if not original.exists():
        write_json(original,previous)
    start=time.time()
    params=previous["params"]
    data=Path(params["data"])
    segment=name.startswith("yoloe")
    model_type=YOLOE if segment else YOLO
    evaluate(checkpoint,data,name+"-val320",model_type,params["batch"])
    # Both original segmentation validation variants contain byte-identical val images/labels.
    result=target_recall(checkpoint,data,"val",segment)
    write_json(OUTPUT/f"{name}-target-recall.json",result)
    previous.update(status="complete",best=str(checkpoint),best_sha256=digest(checkpoint),
                    validation_recovery_seconds=time.time()-start,previous_error=previous.pop("error"))
    write_json(path,previous)
    print(f"Recovered validation for {name}; target recall {result['target_coco_recall']}")


if __name__=="__main__":
    main()
