"""Reproduce the optional fixed 238px Outdoor Small graph and compare to the pinned checkpoint."""
from pathlib import Path
import hashlib
import json
import shutil
import urllib.request

import numpy as np
import onnx
import onnxruntime as ort
from onnx import TensorProto as T, helper, numpy_helper
from PIL import Image,ImageOps
import torch
from transformers import DepthAnythingForDepthEstimation

MODEL="depth-anything/Depth-Anything-V2-Metric-Outdoor-Small-hf"
REV="fd2c22027eaf20374204f14099b8341e1925ad39"
SHA="ad065c77a7421ca55159a1f0db9433397a607690f2d76bb8a6fc54b1be7a3124"
ROOT=Path(".tools/metric-outdoor")
DEST=Path("app/src/main/assets/models/outdoor-238.onnx")


class Outdoor(torch.nn.Module):
    def __init__(self):
        super().__init__()
        self.network=DepthAnythingForDepthEstimation.from_pretrained(
            ROOT,local_files_only=True,use_safetensors=True,attn_implementation="eager")

    def forward(self,x):
        return self.network(pixel_values=x).predicted_depth


def export():
    ROOT.mkdir(parents=True,exist_ok=True)
    for name in ("model.safetensors","config.json","preprocessor_config.json"):
        path=ROOT/name
        if not path.exists():
            temp=path.with_suffix(".part")
            with urllib.request.urlopen(f"https://huggingface.co/{MODEL}/resolve/{REV}/{name}",timeout=90) as r,temp.open("wb") as f:
                shutil.copyfileobj(r,f,length=1024**2)
            temp.replace(path)
    if hashlib.sha256((ROOT/"model.safetensors").read_bytes()).hexdigest()!=SHA:
        raise ValueError("Unexpected checkpoint")
    torch.set_num_threads(3)
    net=Outdoor().eval()
    original=ROOT/"base.onnx"
    with torch.no_grad():
        torch.onnx.export(net,(torch.zeros((1,3,238,238)),),str(original),input_names=["rgb"],
                          output_names=["depth"],opset_version=17,dynamo=False)
    # Store large parameters in half precision. Arithmetic stays float32, including layer norm.
    model=onnx.load(original)
    nodes=[]
    for initializer in model.graph.initializer:
        if initializer.data_type!=T.FLOAT or np.prod(initializer.dims)<4096:
            continue
        target=initializer.name
        data=numpy_helper.to_array(initializer).astype(np.float16)
        initializer.CopyFrom(numpy_helper.from_array(data,name=target+"_half"))
        nodes.append(helper.make_node("Cast",[initializer.name],[target],to=T.FLOAT))
    for node in reversed(nodes):
        model.graph.node.insert(0,node)
    onnx.checker.check_model(model)
    packed=ROOT/"half.onnx"
    onnx.save(model,packed)
    opts=ort.SessionOptions()
    opts.intra_op_num_threads=2
    session=ort.InferenceSession(str(packed),opts,providers=["CPUExecutionProvider"])
    results=[]
    for frame in sorted(Path("reports/sanpo/reference/rgb").glob("*.jpg")):
        with Image.open(frame) as image:
            rgb=np.asarray(ImageOps.fit(image.convert('RGB'),(238,238),method=Image.Resampling.BILINEAR),np.float32)/255
        x=((rgb-[.485,.456,.406])/[.229,.224,.225]).transpose(2,0,1)[None].astype(np.float32)
        with torch.no_grad():
            reference=net(torch.from_numpy(x)).numpy()
        y=session.run(None,{"rgb":x})[0]
        if y.shape!=(1,238,238) or not np.isfinite(y).all() or np.ptp(y)<1e-6:
            raise ValueError("Bad depth output")
        delta=np.abs(y-reference)/np.maximum(reference,1e-5)
        p95=float(np.percentile(delta,95))
        print(frame.name,"P95 deviation",p95)
        if p95>.01:
            raise ValueError("Export deviates from original graph by >1% at P95")
        results.append(dict(frame=frame.name,mean_relative=float(delta.mean()),p95_relative=p95,max_relative=float(delta.max())))
    if not results:
        raise ValueError("Missing SANPO reference frames")
    report=dict(model=MODEL,revision=REV,checkpoint_sha256=SHA,sha256=hashlib.sha256(packed.read_bytes()).hexdigest(),
                device="CPU",comparison="PyTorch FP32 to ONNX half weights. No ground truth.",frames=results)
    Path("reports/outdoor-check.json").write_text(json.dumps(report,indent=2),encoding="utf8")
    DEST.parent.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(packed,DEST)


if __name__=="__main__":
    export()
