"""Offline candidate only. Calibrate on train, compare to FP32 on unseen portrait crops."""
from pathlib import Path
import json
import time
import numpy as np
from PIL import Image,ImageOps
import onnx
import onnxruntime as ort
from onnxruntime.quantization import CalibrationDataReader,QuantFormat,QuantType,quantize_static

ROOT=Path("sanpo_colab/data")
SRC=Path("app/src/main/assets/models/swift-e10-256.onnx")
OUT=Path(".tools/sanpo_mobile")
PREP=OUT/"swift256-prepared.onnx"
CANDIDATE=OUT/"swift256-int8.onnx"


def examples(split,n):
    files=sorted((ROOT/split).glob("*.jpg"))
    assert len(files)>=n
    for idx in np.linspace(0,len(files)-1,n,dtype=int):
        f=files[idx]
        with Image.open(f) as src:
            im=ImageOps.fit(src.convert("RGB"),(192,256),method=Image.Resampling.BILINEAR)
        padded=Image.new('RGB',(256,256),(114,)*3)
        padded.paste(im,(32,0))
        x=(np.asarray(padded,dtype=np.float32)/255-np.float32([.485,.456,.406]))/np.float32([.229,.224,.225])
        yield f,{"rgb":x.transpose(2,0,1)[None].copy()}


class Reader(CalibrationDataReader):
    def __init__(self):
        self.items=(x for _,x in examples("train",48))

    def get_next(self):
        return next(self.items,None)


def run():
    # Pyramid Resize nodes reuse weights across three different spatial shapes.
    # Derive actual fixed shapes from one training sample before inserting QDQ pairs.
    graph=onnx.load(SRC)
    del graph.graph.value_info[:]
    targets=sorted({name for node in graph.graph.node if node.op_type=='Conv'
                    for name in [node.input[0],node.output[0]] if name!='rgb'})
    for name in targets:
        graph.graph.output.append(onnx.helper.make_tensor_value_info(name,onnx.TensorProto.FLOAT,None))
    session=ort.InferenceSession(graph.SerializeToString(),providers=['CPUExecutionProvider'])
    values=session.run(targets,next(examples('train',1))[1])
    del graph.graph.output[1:]
    for name,x in zip(targets,values):
        graph.graph.value_info.append(onnx.helper.make_tensor_value_info(name,onnx.TensorProto.FLOAT,x.shape))
    onnx.save(graph,PREP)
    del session,graph,values
    quantize_static(str(PREP),str(CANDIDATE),Reader(),quant_format=QuantFormat.QDQ,
                    op_types_to_quantize=['Conv'],per_channel=True,activation_type=QuantType.QInt8,
                    weight_type=QuantType.QInt8)
    opt=ort.SessionOptions()
    opt.intra_op_num_threads=4
    opt.add_session_config_entry("session.intra_op.allow_spinning","0")
    sessions=[ort.InferenceSession(str(path),opt,providers=["CPUExecutionProvider"]) for path in [SRC,CANDIDATE]]
    scores={}
    for split in ("val","stress"):
        matrices=np.zeros((2,8,8),np.int64)
        agree=[]
        elapsed=[[],[]]
        for i,(path,inputs) in enumerate(examples(split,64)):
            with Image.open(path.with_suffix(".png")) as m:
                gt=np.asarray(ImageOps.fit(m,(192,256),method=Image.Resampling.NEAREST),dtype=np.int64)
            preds=[None,None]
            for j in (i%2,1-i%2):
                start=time.perf_counter()
                y=sessions[j].run(None,inputs)[0][0,:,32:-32]
                elapsed[j].append(1000*(time.perf_counter()-start))
                preds[j]=y
                matrices[j]+=np.bincount((gt*8+y)[gt<8],minlength=64).reshape(8,8)
            agree.append((preds[0]==preds[1]).mean())
        result=dict(mean_agreement=float(np.mean(agree)),min_agreement=float(min(agree)))
        for name,cm,t in zip(("fp32","int8"),matrices,elapsed):
            tp=cm.diagonal()
            result[name]=dict(p50_ms=float(np.median(t[3:])),miou=float(np.nanmean(tp/(cm.sum(0)+cm.sum(1)-tp))),
                              road_to_sidewalk=float(cm[1,2]/cm[1].sum()))
        scores[split]=result
        print(split,result,flush=True)
    Path("reports/swift-int8-09.json").write_text(json.dumps(scores,indent=2))


if __name__=="__main__":
    run()
