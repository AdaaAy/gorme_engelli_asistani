"""Measure same-threshold object misses and false positives on labeled COCO data."""
import argparse
import json
from collections import Counter
from pathlib import Path

import numpy as np
from PIL import Image
import torch
import yaml
from ultralytics import YOLO, YOLOE

from audit_training_data import TARGET_COCO


def iou(box, targets):
    left=np.maximum(box[:2],targets[:,:2])
    right=np.minimum(box[2:],targets[:,2:])
    overlap=np.maximum(right-left,0).prod(axis=1)
    area=np.maximum(box[2:]-box[:2],0).prod()
    other=np.maximum(targets[:,2:]-targets[:,:2],0).prod(axis=1)
    return overlap/np.maximum(area+other-overlap,1e-9)


def evaluate(weights, config, split, segment=False, conf=.25, imgsz=320):
    torch.set_num_threads(2)
    data=yaml.safe_load(config.read_text(encoding="utf-8"))
    names=data["names"]
    names=dict(enumerate(names)) if isinstance(names,list) else names
    images=Path(data["path"])/data[split]
    files=sorted(images.glob("*.jpg"))
    if not files:
        raise ValueError("No images")
    model=(YOLOE if segment else YOLO)(str(weights))
    if segment and not model.model.model[-1].is_fused:
        prompts=list(names.values())
        model.set_classes(prompts,model.get_text_pe(prompts))
    if model.names != names:
        raise ValueError("Class mismatch")
    total,matched,predicted=Counter(),Counter(),Counter()
    for file in files:
        label=images.parent.parent/"labels"/images.name/f"{file.stem}.txt"
        with Image.open(file) as image:
            width,height=image.size
        truth=[]
        for line in label.read_text().splitlines():
            cls,*values=map(float,line.split())
            if segment:
                xs,ys=values[::2],values[1::2]
                box=[min(xs)*width,min(ys)*height,max(xs)*width,max(ys)*height]
            else:
                x,y,w,h=values
                box=[(x-w/2)*width,(y-h/2)*height,(x+w/2)*width,(y+h/2)*height]
            truth.append((int(cls),box))
            total[int(cls)]+=1
        out=model.predict(str(file),imgsz=imgsz,conf=conf,iou=.7,device="cpu",verbose=False,rect=False)[0]
        boxes=out.boxes.data.cpu().numpy()
        boxes=boxes[np.argsort(-boxes[:,4])]
        for cls in names:
            targets=np.array([box for c,box in truth if c==cls],dtype=float).reshape(-1,4)
            detections=boxes[boxes[:,5].astype(int)==cls]
            predicted[cls]+=len(detections)
            used=set()
            for detection in detections:
                if not len(targets):
                    continue
                overlaps=iou(detection[:4],targets)
                for index in used:
                    overlaps[index]=-1
                index=int(overlaps.argmax())
                if overlaps[index]>=.5:
                    used.add(index)
                    matched[cls]+=1
    per_class={}
    for cls,name in names.items():
        per_class[name]={"gt":total[cls],"tp":matched[cls],"fn":total[cls]-matched[cls],
                         "fp":predicted[cls]-matched[cls],
                         "recall":matched[cls]/total[cls] if total[cls] else None}
    gt=sum(total[i] for i in TARGET_COCO)
    tp=sum(matched[i] for i in TARGET_COCO)
    return {"weights":str(weights),"split":split,"images":len(files),"imgsz":imgsz,"confidence":conf,
            "match_iou":.5,"target_coco_gt":gt,"target_coco_tp":tp,"target_coco_fn":gt-tp,
            "target_coco_recall":tp/gt if gt else None,"per_class":per_class}


if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("weights",type=Path)
    parser.add_argument("config",type=Path)
    parser.add_argument("output",type=Path)
    parser.add_argument("--split",choices=("val","test"),default="val")
    parser.add_argument("--segment",action="store_true")
    parser.add_argument("--imgsz",type=int,default=320)
    args=parser.parse_args()
    if args.output.exists():
        raise ValueError("Output exists")
    result=evaluate(args.weights,args.config,args.split,args.segment,imgsz=args.imgsz)
    args.output.write_text(json.dumps(result,indent=2),encoding="utf-8")
    print(f"Target recall: {result['target_coco_recall']}; misses: {result['target_coco_fn']}",flush=True)
