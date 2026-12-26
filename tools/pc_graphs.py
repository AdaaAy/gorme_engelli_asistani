"""CPU-only service time of the packaged graphs. The result is not phone latency."""
import json
from pathlib import Path
import time

import numpy as np
from PIL import Image
import onnxruntime as ort


def benchmark():
    models={}
    for name,threads,width,height in [("efficientvit-b1-cityscapes-512",4,512,288),("efficientvit-b1-cityscapes-256",4,256,256),("yolo-vistas62-sanpo07-mixed10",4,512,288),
                                       ("pp-vistas50-sanpo09-portrait10",4,512,288),("pidnet-sanpo-e05",4,512,288),("outdoor-238",2,238,238),("dav2-q8",2,210,280)]:
        opts=ort.SessionOptions()
        opts.intra_op_num_threads=threads
        session=ort.InferenceSession(f"app/src/main/assets/models/{name}.onnx",opts,providers=["CPUExecutionProvider"])
        fixture="rgb_sanpo.png"
        with Image.open(Path("app/src/androidTest/assets/reference")/fixture) as image:
            rgb=image.convert("RGB").resize((width,height))
        x=((np.asarray(rgb,np.float32)/255-[.485,.456,.406])/[.229,.224,.225]).transpose(2,0,1)[None].astype("float32")
        data={session.get_inputs()[0].name:x}
        times=[]
        for i in range(11):
            start=time.perf_counter()
            session.run(None,data)
            if i>=3:
                times.append((time.perf_counter()-start)*1000)
        key=f"{name} {width}x{height}"
        models[key]=dict(threads=threads,ms=times,median_ms=float(np.median(times)))
        print(key,threads,round(float(np.median(times)),1))
    info=dict(device="Windows CPU, one repeated input, no camera, 3 warmup + 8 graph runs",
              runtime=ort.__version__,models=models)
    Path("reports").mkdir(exist_ok=True)
    Path("reports/pc-graphs-local4.json").write_text(json.dumps(info,indent=2),encoding="utf8")


if __name__=="__main__":
    benchmark()
