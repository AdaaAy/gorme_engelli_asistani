"""Run the phone's SwiftNet model on SANPO samples or an explicitly supplied local RGB clip."""
from pathlib import Path
import argparse
import json
import numpy as np
import onnxruntime as ort
from PIL import Image, ImageOps
from mapillary_review import LABELS


def check(folder,out,fixture,size):
    options=ort.SessionOptions()
    options.intra_op_num_threads=4
    session=ort.InferenceSession("app/src/main/assets/models/walk8.onnx",options,providers=["CPUExecutionProvider"])
    def predict(rgb):
        x=np.asarray(rgb,np.float32)/255
        x=(x-np.float32([.485,.456,.406]))/np.float32([.229,.224,.225])
        y=session.run(None,{'rgb':np.ascontiguousarray(x.transpose(2,0,1)[None])})[0]
        if y.shape!=(1,rgb.height,rgb.width) or y.dtype!=np.int32 or y.min()<0 or y.max()>8:
            raise ValueError("Invalid SwiftNet mask")
        return y[0].astype(np.uint8)
    if fixture:
        targets=Path("app/src/androidTest/assets/reference")
        with Image.open(targets/"rgb_512.png") as im:
            data=predict(im.convert("RGB"))
        (targets/"WALK8.bin").write_bytes(data[1::2,1::2].tobytes())
    results=[]
    out.mkdir(exist_ok=True,parents=True)
    for path in sorted(folder.glob("*.jpg")):
        with Image.open(path) as im:
            resized=ImageOps.contain(im.convert('RGB'),(size,size),Image.Resampling.BILINEAR)
            l,t=(size-resized.width)//2,(size-resized.height)//2
            canvas=Image.new("RGB",(size,size),(114,114,114))
            canvas.paste(resized,(l,t))
        y=predict(canvas)[t:t+resized.height,l:l+resized.width]
        Image.fromarray(y).save(out/(path.stem+".png"))
        row=dict(file=path.name,counts=dict(zip(LABELS,np.bincount(y.ravel(),minlength=9).tolist())))
        reference=folder.parent/"labels"/(path.stem+".png")
        if reference.exists():
            with Image.open(reference) as gt:
                walk=np.asarray(Image.fromarray(y).resize(gt.size,Image.Resampling.NEAREST))==2
                truth=np.asarray(gt)
                if truth.shape!=walk.shape or not np.isin(truth,[0,1,2,3]).all():
                    raise ValueError("Expected a single channel common label image")
                for k,key in [(1,"road_as_sidewalk"),(2,"sidewalk_recall")]:
                    row[key]=float(walk[truth==k].mean()) if np.any(truth==k) else None
        print(path.name,row.get('road_as_sidewalk'),row.get('sidewalk_recall'))
        results.append(row)
    if not results:
        raise ValueError("No JPEG frames")
    (out/"check.json").write_text(json.dumps(results,indent=2),encoding="utf8")


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("--rgb",type=Path,default=Path("reports/sanpo/reference/rgb"))
    cli.add_argument("--out",type=Path,default=Path("reports/walk8/check"))
    cli.add_argument("--fixture",action="store_true")
    cli.add_argument("--size",type=int,choices=(384,512),default=512)
    args=cli.parse_args()
    check(args.rgb,args.out,args.fixture,args.size)
