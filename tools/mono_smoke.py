"""Exercise the exact packaged relative depth graph. No metric ground truth is assumed."""
from pathlib import Path
import hashlib
import json
from PIL import Image
import numpy as np
import onnxruntime as ort


def smoke():
    path=Path("app/src/main/assets/models/dav2-q8.onnx")
    options=ort.SessionOptions()
    options.intra_op_num_threads=2
    session=ort.InferenceSession(str(path),options,providers=["CPUExecutionProvider"])
    results=[]
    for frame in sorted(Path("reports/sanpo/reference/rgb").glob("*.jpg")):
        with Image.open(frame) as src:
            src=src.convert("RGB")
            for turn in (False,True):
                image=src.transpose(Image.Transpose.ROTATE_270) if turn else src
                scale=20/max(image.size)
                dims=tuple(14*max(4,min(20,int(n*scale+.5))) for n in image.size)
                x=np.asarray(image.resize(dims,Image.Resampling.BILINEAR),np.float32)/255
                x=((x-[.485,.456,.406])/[.229,.224,.225]).transpose(2,0,1)[None].astype('float32')
                y=session.run(None,{session.get_inputs()[0].name:x})[0]
                if y.shape!=(1,dims[1],dims[0]) or not np.isfinite(y).all() or np.ptp(y)<1e-6:
                    raise ValueError(f"Bad prediction on {frame.name} at {dims}")
                results.append(dict(frame=frame.name,rotate=turn,size=dims,minimum=float(y.min()),maximum=float(y.max())))
    if not results:
        raise ValueError("Missing reference frames")
    report=dict(sha256=hashlib.sha256(path.read_bytes()).hexdigest(),device="PC CPU",
                metric_depth=False,results=results)
    Path("reports/mono-smoke.json").write_text(json.dumps(report,indent=2),encoding="utf8")
    print(f"{len(results)} graph checks passed. No depth accuracy inferred.")


if __name__=="__main__":
    smoke()
