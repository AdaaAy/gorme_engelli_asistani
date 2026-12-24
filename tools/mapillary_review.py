"""Optional, computer-only transfer check. Predictions are never ground truth."""
import argparse
import hashlib
from pathlib import Path
import shutil
import urllib.request
import json

REV = "4772b6bf101d91f2534c106dc524d906aeb3c68a"
MODEL = "facebook/mask2former-swin-large-mapillary-vistas-semantic"
CACHE = Path(".tools/mapillary-reference")
LABELS = ["other","road","sidewalk","plain_crossing","striped_crossing","curb","curb_cut","terrain","cover"]
MAPPING = {13:1,15:2,8:3,23:4,2:5,9:6,29:7,36:8,41:8}


def prepare():
    CACHE.mkdir(exist_ok=True, parents=True)
    for name in ("config.json","preprocessor_config.json","model.safetensors"):
        path=CACHE/name
        if not path.exists():
            part=path.with_suffix(".part")
            with urllib.request.urlopen(f"https://huggingface.co/{MODEL}/resolve/{REV}/{name}",timeout=60) as r,part.open("wb") as f:
                shutil.copyfileobj(r,f,length=1024**2)
            part.replace(path)
        if name.endswith("safetensors"):
            with path.open("rb") as f:
                digest=hashlib.file_digest(f,'sha256').hexdigest()
            if digest!="72721afb6894c0b1239b9259c428996d9ca0aecbebc4efb4a2deaae0403e2ea7":
                raise ValueError("Unexpected model digest")


def review(folder,out):
    import torch
    import numpy as np
    from PIL import Image
    from transformers import Mask2FormerForUniversalSegmentation, Mask2FormerImageProcessor
    torch.set_num_threads(4)
    proc=Mask2FormerImageProcessor.from_pretrained(CACHE,local_files_only=True)
    net=Mask2FormerForUniversalSegmentation.from_pretrained(CACHE,local_files_only=True,use_safetensors=True).eval()
    out.mkdir(parents=True,exist_ok=True)
    series={}
    lut=np.zeros(256,dtype=np.uint8)
    for key,value in MAPPING.items():
        lut[key]=value
    for path in sorted(folder.glob("*.jpg")):
        with Image.open(path) as src,torch.inference_mode():
            image=src.convert("RGB")
            batch=proc(images=image,return_tensors="pt")
            y=proc.post_process_semantic_segmentation(net(**batch),target_sizes=[(image.height,image.width)])[0].numpy()
            labels=lut[y]
            Image.fromarray(labels).save(out/(path.stem+".png"))
            series[path.name]=dict(zip(LABELS,np.bincount(labels.ravel(),minlength=9).tolist()))
            print(path.name,series[path.name],flush=True)
    if not series:
        raise ValueError("No JPEG frames in input folder")
    (out/"predictions.json").write_text(json.dumps(dict(source=MODEL,revision=REV,reference_labels=False,
        mapping=MAPPING,frames=series),indent=2),encoding='utf8')


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("--prepare",action="store_true")
    cli.add_argument("--rgb",type=Path)
    cli.add_argument("--out",type=Path,default=Path("reports/mapillary"))
    args=cli.parse_args()
    if args.prepare:
        prepare()
    if args.rgb:
        review(args.rgb,args.out)
