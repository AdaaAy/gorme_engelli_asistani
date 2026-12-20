"""Semantic ground segmentation baseline and small supervised fine-tuning."""
import argparse
import csv
import hashlib
import json
import random
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np
from PIL import Image
import torch
from torch.utils.data import Dataset, DataLoader
from torch.nn import functional as F

CITYSCAPES = ("road", "sidewalk", "building", "wall", "fence", "pole", "traffic light",
              "traffic sign", "vegetation", "terrain", "sky", "person", "rider", "car",
              "truck", "bus", "train", "motorcycle", "bicycle")
IGNORE = 255


class GroundDataset(Dataset):
    def __init__(self, rows, root, size):
        self.rows = rows
        self.root = root
        self.size = size

    def __len__(self):
        return len(self.rows)

    def __getitem__(self, index):
        row = self.rows[index]
        with Image.open(self.root / row["image"]) as image:
            rgb = np.array(image.convert("RGB").resize((self.size, self.size), Image.Resampling.BILINEAR),
                           dtype=np.float32) / 255
        rgb = (rgb - np.array([.485,.456,.406], np.float32)) / np.array([.229,.224,.225], np.float32)
        with Image.open(self.root / row["mask"]) as mask:
            target = np.array(mask.resize((self.size, self.size), Image.Resampling.NEAREST), dtype=np.int64)
        return torch.from_numpy(rgb.transpose(2,0,1)), torch.from_numpy(target)


def load_manifest(path):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        rows = list(csv.DictReader(stream))
    splits, sessions, hashes = defaultdict(list), defaultdict(set), set()
    for row in rows:
        if row["split"] not in {"train", "val", "test"} or not row["session"] or not row["license"]:
            raise ValueError("Missing split, session or license")
        image_path, mask_path = path.parent/row["image"], path.parent/row["mask"]
        digest = hashlib.sha256(image_path.read_bytes()).hexdigest()
        if digest in hashes:
            raise ValueError("Duplicate source image")
        hashes.add(digest)
        with Image.open(image_path) as image, Image.open(mask_path) as mask:
            image.load()
            target = np.array(mask)
            if image.size != mask.size or target.ndim != 2:
                raise ValueError("Mask/image size or format mismatch")
            if not set(np.unique(target)).issubset(set(range(len(CITYSCAPES))) | {IGNORE}):
                raise ValueError("Mask must be manually validated Cityscapes train IDs")
            if np.all(target == IGNORE):
                raise ValueError("All-ignore mask")
        sessions[row["session"]].add(row["split"])
        splits[row["split"]].append(row)
    if any(len(values) > 1 for values in sessions.values()):
        raise ValueError("Session appears in multiple splits")
    if not splits["train"] or not splits["val"]:
        raise ValueError("Nonempty train and validation splits required")
    return splits


def logits(model, image, key):
    output = model(image)
    raw = output.logits if key == "segformerb0" else output
    return F.interpolate(raw, size=image.shape[-2:], mode="bilinear", align_corners=False)


def metrics(matrix):
    union = matrix.sum(0) + matrix.sum(1) - matrix.diagonal()
    iou = {name: float(matrix[i,i]/union[i]) if union[i] else None for i,name in enumerate(CITYSCAPES)}
    observed = [v for v in iou.values() if v is not None]
    return {"miou": sum(observed)/len(observed) if observed else None, "iou": iou}


@torch.inference_mode()
def evaluate(model, loader, key, device):
    model.eval()
    matrix = np.zeros((len(CITYSCAPES), len(CITYSCAPES)), dtype=np.int64)
    for image,target in loader:
        pred = logits(model,image.to(device),key).argmax(1).cpu()
        valid = target != IGNORE
        index = target[valid]*len(CITYSCAPES)+pred[valid]
        matrix += torch.bincount(index,minlength=matrix.size).reshape(matrix.shape).numpy()
    return metrics(matrix)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("manifest",type=Path)
    parser.add_argument("model",choices=("pidnets","segformerb0"))
    parser.add_argument("output",type=Path)
    parser.add_argument("--epochs",type=int,default=5)
    parser.add_argument("--batch",type=int,default=2)
    parser.add_argument("--size",type=int,default=384)
    parser.add_argument("--device",default="cuda:0")
    args=parser.parse_args()
    splits=load_manifest(args.manifest)
    if args.output.exists():
        raise ValueError("Output exists")
    if args.size % 64:
        raise ValueError("Input size must be divisible by 64")
    sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"vision-prototype/scripts"))
    from comparison_adapters import Adapter
    torch.manual_seed(42)
    random.seed(42)
    np.random.seed(42)
    engine=Adapter(args.model,args.device)
    model=engine.model
    loaders={split:DataLoader(GroundDataset(splits[split],args.manifest.parent,args.size),
                   batch_size=args.batch,shuffle=split=="train",num_workers=0,drop_last=split=="train")
             for split in ("train","val")}
    if not len(loaders["train"]):
        raise ValueError("Training split smaller than batch")
    args.output.mkdir(parents=True)
    report={"seed":42,"classes":CITYSCAPES,"params":vars(args),"baseline":evaluate(model,loaders["val"],args.model,args.device),
            "epochs":[]}
    optimizer=torch.optim.AdamW(model.parameters(),lr=3e-5)
    best=report["baseline"]["miou"]
    for epoch in range(args.epochs):
        model.train()
        losses=[]
        for image,target in loaders["train"]:
            image,target=image.to(args.device),target.to(args.device)
            optimizer.zero_grad(set_to_none=True)
            loss=F.cross_entropy(logits(model,image,args.model),target,ignore_index=IGNORE)
            if not torch.isfinite(loss):
                raise ValueError("Non-finite loss")
            loss.backward()
            optimizer.step()
            losses.append(loss.item())
        result=evaluate(model,loaders["val"],args.model,args.device)
        report["epochs"].append({"epoch":epoch+1,"loss":sum(losses)/len(losses),**result})
        state={"epoch":epoch+1,"model":model.state_dict(),"optimizer":optimizer.state_dict(),"seed":42}
        torch.save(state,args.output/f"epoch-{epoch+1}.pt")
        if result["miou"] > best:
            best=result["miou"]
            torch.save(state,args.output/"best.pt")
        (args.output/"results.json").write_text(json.dumps(report,indent=2,default=str),encoding="utf-8")


if __name__=="__main__":
    main()
