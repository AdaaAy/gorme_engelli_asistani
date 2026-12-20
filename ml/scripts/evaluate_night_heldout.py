"""Evaluate frozen validation-selected candidates on disjoint COCO source images."""
import json
from pathlib import Path
from ultralytics import YOLO, YOLOE
from controlled_training import evaluate
from evaluate_target_recall import evaluate as target_recall

ROOT=Path(__file__).resolve().parents[2]
C=ROOT/"ml/night-runs/controlled"


def main():
    decision=json.loads((C/"selection.json").read_text(encoding="utf-8"))
    for kind,config,model_type,batch in [
        ("detect",ROOT/"ml/datasets/coco-target-expansion/combined.yaml",YOLO,2),
        ("segment",ROOT/"ml/datasets/coco-seg-expanded/dataset.yaml",YOLOE,1)
    ]:
        for role in ("original","selected"):
            data=decision[role][kind]
            weights=Path(data["weights"])
            prefix=f"heldout-{kind}-{role}"
            if not (C/f"{prefix}.json").exists():
                evaluate(weights,config,prefix,model_type,batch,split="test")
            path=C/f"{prefix}-target-recall.json"
            if not path.exists():
                values=target_recall(weights,config,"test",kind=="segment")
                path.write_text(json.dumps(values,indent=2),encoding="utf-8")


if __name__=="__main__":
    main()
