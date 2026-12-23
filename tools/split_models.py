"""Split at verified feature tensors. The two stages belong to the same input frame."""
from pathlib import Path
import onnx
import onnxruntime as ort
import numpy as np
from PIL import Image,ImageOps


def prepare_stages(root):
    for name,source,cut,size in [('PP','pp-tiny.onnx',['Add.15','batch_norm_17.tmp_3'],512),
                                  ('YOLO','yolo26n-sem.onnx',['/model.4/cv2/act/Mul_output_0'],1024)]:
        model=onnx.load(root/source)
        inputs=[v.name for v in model.graph.input]
        outputs=[v.name for v in model.graph.output]
        a,b=[root/f'{name}-{stage}.onnx' for stage in (1,2)]
        onnx.utils.extract_model(str(root/source),str(a),inputs,cut)
        onnx.utils.extract_model(str(root/source),str(b),cut,outputs)
        base,first,second=[ort.InferenceSession(str(f),providers=['CPUExecutionProvider']) for f in (root/source,a,b)]
        samples=list(Path("reports/sanpo/reference/rgb").glob("*.jpg"))
        for src in samples or [None]:
            if src:
                with Image.open(src) as image:
                    x=np.asarray(ImageOps.pad(image.convert('RGB'),(size,size),color=(114,114,114)),dtype=np.float32)/255
            else:
                x=np.random.default_rng(12).random((size,size,3),dtype=np.float32)
            if name=='PP':
                x=(x-[.485,.456,.406])/[.229,.224,.225]
            data={inputs[0]:x.transpose(2,0,1)[None].astype('float32')}
            y=base.run(None,data)[0]
            mid=first.run(cut,data)
            out=second.run(None,dict(zip(cut,mid)))[0]
            fraction=np.mean(out==y)
            print(name,src,round(float(fraction),7))
            if fraction<.999:
                raise ValueError('Unacceptable split model error')


if __name__=='__main__':
    prepare_stages(Path("app/src/main/assets/models"))
