"""Verify that the projection-only checkpoint changed the intended class parameters."""
import argparse
import json
from pathlib import Path
from types import SimpleNamespace

import torch
import yaml
from ultralytics import YOLO, YOLOE
from ultralytics.models.yolo.yoloe import YOLOEPESegTrainer


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("source",type=Path)
    parser.add_argument("candidate",type=Path)
    parser.add_argument("data",type=Path)
    parser.add_argument("manifest",type=Path)
    parser.add_argument("output",type=Path)
    parser.add_argument("--segment",action="store_true")
    args=parser.parse_args()
    torch.set_num_threads(2)
    source=(YOLOE if args.segment else YOLO)(str(args.source)).model
    candidate=(YOLOE if args.segment else YOLO)(str(args.candidate)).model
    names=yaml.safe_load(args.data.read_text(encoding="utf-8"))["names"]
    names=dict(enumerate(names)) if isinstance(names,list) else names
    if args.segment:
        context=SimpleNamespace(args=SimpleNamespace(task="segment"),
                                data={"channels":3,"nc":len(names),"names":names})
        source=YOLOEPESegTrainer.get_model(context,source.yaml,source,False)
        if not candidate.model[-1].is_fused:
            raise ValueError("PE checkpoint does not contain fused fixed vocabulary")
    if candidate.names!=names or source.names!=names:
        raise ValueError("Unexpected class order")
    manifest=json.loads(args.manifest.read_text(encoding="utf-8"))
    names_to_check=manifest["trainable_parameters"]
    source_params=dict(source.named_parameters())
    candidate_params=dict(candidate.named_parameters())
    changes=[]
    for name in names_to_check:
        # Ultralytics stores checkpoint model parameters in FP16; compare at this precision.
        original=source_params[name].detach().cpu().half().float()
        current=candidate_params[name].detach().cpu().half().float()
        if original.shape!=current.shape:
            raise ValueError(f"Shape mismatch {name}")
        delta=(current-original).abs()
        changes.append({"parameter":name,"elements":delta.numel(),"changed":int((delta>0).sum()),
                        "mean_abs_delta":float(delta.mean()),"max_abs_delta":float(delta.max())})
    result={"source":str(args.source),"candidate":str(args.candidate),"trainer":manifest["trainer"],
            "checkpoint_type":type(candidate).__name__,"class_count":len(names),
            "fixed_vocabulary_fused":bool(candidate.model[-1].is_fused) if args.segment else None,
            "changes":changes,"any_projection_changed":any(row["changed"] for row in changes)}
    args.output.write_text(json.dumps(result,indent=2),encoding="utf-8")
    print(f"{result['trainer']}: {sum(row['changed'] for row in changes)} changed FP16 projection values")


if __name__=="__main__":
    main()
