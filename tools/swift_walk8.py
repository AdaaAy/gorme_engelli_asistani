"""Semantic-only Panoptic SwiftNet R18 MVD export using the authors' actual modules.
Upstream source is GPL-3.0. See the license downloaded alongside the pinned modules.
This experiment does not import Detectron2, custom CUDA postprocessing, or training code.
"""
from pathlib import Path
import hashlib
import importlib.util
import json
import shutil
import sys
import types
import urllib.request

import numpy as np
import onnx
import onnxruntime as ort
from PIL import Image,ImageOps
import torch
import torch.nn.functional as F
from mapillary_review import MAPPING,LABELS

REV="d1040549e20d734567076a85ecac54faf86f95b2"
BASE=f"https://raw.githubusercontent.com/jsaric/panoptic-swiftnet/{REV}/"
WEIGHTS="https://drive.usercontent.google.com/download?id=1jtFZ5MNWCIA7KGns3tEQrBob0_eKSE_a&export=download&confirm=t"
CHECKPOINT="54a18e75237bf56b8497dde797a65e6c071bad58732388d7255ae301d37408d8"
ROOT=Path(".tools/swift")
DEST=Path("app/src/main/assets/models/walk8.onnx")


def verified(file,url,digest):
    path=ROOT/file
    if not path.is_file():
        part=path.with_suffix(".part")
        with urllib.request.urlopen(url,timeout=120) as r,part.open("wb") as f:
            shutil.copyfileobj(r,f,length=1024**2)
        part.replace(path)
    with path.open("rb") as f:
        if hashlib.file_digest(f,"sha256").hexdigest()!=digest:
            raise ValueError(f"Unexpected file digest {file}")
    return path


def module(name,src,digest):
    path=verified(src.replace("/","_"),BASE+src,digest)
    spec=importlib.util.spec_from_file_location(name,path)
    obj=importlib.util.module_from_spec(spec)
    sys.modules[name]=obj
    spec.loader.exec_module(obj)
    return obj


def reference():
    ROOT.mkdir(parents=True,exist_ok=True)
    if not (ROOT/"LICENSE").exists():
        urllib.request.urlretrieve(BASE+"LICENSE",ROOT/"LICENSE")
    sys.modules["model"]=types.ModuleType("model")
    module("model.swiftnet_util","model/swiftnet_util.py","46d25881b2395432f61d1f1f1a0b8d526286351aade80bd1eb959cde1e89126c")
    resnet=module("model.resnet","model/backbone/resnet.py","3def65a24c592ce9128d2d7fab8f92f5c0e49834f527d6c5fccefcccf4c330f0")
    heads=module("model.psn_modules","model/psn_modules.py","75a1e7b33204b783f1858d786e2bb31b93a9b1d628f9186fc57a1590530c6015")

    class Semantic(torch.nn.Module):
        def __init__(self):
            super().__init__()
            self.backbone=resnet.resnet18(num_levels=3)
            self.decoder=heads.PanopticSwiftNetDecoder(
                "SHARED",512,"res5_2",[[512,256],[512,256,128],[256,128,64],[128,64],64],
                [["res5o_1","res4o_2"],["res5o_0","res4o_1","res3o_2"],
                 ["res4o_0","res3o_1","res2o_2"],["res3o_0","res2o_1"],"res2o_0"],256,3)
            self.sem_seg_head=heads.FastPanopticSwiftNetHead(256,[65],["sem_seg"])
            lookup=torch.zeros(65,dtype=torch.int32)
            for k,v in MAPPING.items():
                lookup[k]=v
            self.register_buffer("labels",lookup,persistent=False)

        def forward(self,rgb):
            decoder=self.decoder(self.backbone(rgb))["semantic_features"]
            classes=self.sem_seg_head(decoder)["sem_seg"]
            output=F.interpolate(classes,scale_factor=4,mode="bilinear",align_corners=False)
            return self.labels[output.argmax(dim=1)]

    path=verified("psn-r18-mvd.pth",WEIGHTS,CHECKPOINT)
    state=torch.load(path,map_location="cpu",weights_only=True)["model"]
    net=Semantic()
    branch={k:v for k,v in state.items() if not k.startswith("ins_embed_head.")}
    # MultiLevelNorm's legacy loader expects shared ImageNet BN keys. This checkpoint
    # already contains separate statistics per level. Require every exact key and shape.
    tensors=net.state_dict()
    if tensors.keys()!=branch.keys():
        raise ValueError(sorted(set(tensors)^set(branch))[:12])
    with torch.no_grad():
        for k,v in tensors.items():
            if v.shape!=branch[k].shape or v.dtype!=branch[k].dtype:
                raise ValueError("Tensor mismatch: "+k)
            v.copy_(branch[k])
    for k,v in net.state_dict().items():
        if not torch.equal(v,branch[k]):
            raise ValueError("Parameter mismatch: "+k)
    return net.eval()


def export():
    torch.set_num_threads(4)
    net=reference()
    path=ROOT/"dynamic.onnx"
    with torch.no_grad():
        torch.onnx.export(net,(torch.zeros((1,3,512,512)),),str(path),input_names=["rgb"],output_names=["surface"],
                          dynamic_axes={"rgb":{2:"height",3:"width"},"surface":{1:"height",2:"width"}},
                          opset_version=17,do_constant_folding=False,dynamo=False)
    onnx.checker.check_model(str(path))
    opts=ort.SessionOptions()
    opts.intra_op_num_threads=4
    session=ort.InferenceSession(str(path),opts,providers=["CPUExecutionProvider"])
    report={"revision":REV,"weights_sha256":CHECKPOINT,"mapping":MAPPING,"labels":LABELS,
            "reference":"Semantic branch of psn-r18-mvd. Same 512px inputs. No ground truth.","frames":[]}
    folder=Path("reports/walk8")
    folder.mkdir(exist_ok=True,parents=True)
    for frame in sorted(Path("reports/sanpo/reference/rgb").glob("*.jpg")):
        with Image.open(frame) as im:
            rgb=ImageOps.pad(im.convert('RGB'),(512,512),method=Image.Resampling.BILINEAR,color=(114,114,114))
            compact=ImageOps.pad(im.convert('RGB'),(384,384),method=Image.Resampling.BILINEAR,color=(114,114,114))
            scale=512/max(im.size)
            w,h=[round(n*scale) for n in im.size]
        small=((np.asarray(compact,np.float32)/255-[.485,.456,.406])/[.229,.224,.225]).transpose(2,0,1)[None].astype('float32')
        with torch.no_grad():
            short=net(torch.from_numpy(small)).numpy()
        check=session.run(None,{"rgb":small})[0]
        agreement=float(np.mean(short==check))
        if check.shape!=(1,384,384) or agreement<.999:
            raise ValueError("Compact export mismatch")
        print(frame.name,"384",agreement,flush=True)
        x=np.asarray(rgb,np.float32)/255
        x=((x-[.485,.456,.406])/[.229,.224,.225]).transpose(2,0,1)[None].astype('float32')
        with torch.no_grad():
            expected=net(torch.from_numpy(x)).numpy()
        data=session.run(None,{"rgb":x})[0]
        if data.dtype!=np.int32 or data.shape!=(1,512,512) or data.min()<0 or data.max()>8:
            raise ValueError("Bad surface graph output")
        match=float(np.mean(data==expected))
        if match<.999:
            raise ValueError(f"Output mismatch {match}")
        left,top=(512-w)//2,(512-h)//2
        labels=data[0,top:top+h,left:left+w].astype(np.uint8)
        hist=dict(zip(LABELS,np.bincount(labels.ravel(),minlength=9).tolist()))
        Image.fromarray(labels).save(folder/(frame.stem+".png"))
        print(frame.name,match,hist,flush=True)
        report["frames"].append(dict(file=frame.name,match=match,compact_match=agreement,counts=hist))
    if not report["frames"]:
        raise ValueError("Missing SANPO reference frames")
    report["sha256"]=hashlib.sha256(path.read_bytes()).hexdigest()
    (folder/"predictions.json").write_text(json.dumps(report,indent=2),encoding="utf8")
    DEST.parent.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(path,DEST)


if __name__=="__main__":
    export()
