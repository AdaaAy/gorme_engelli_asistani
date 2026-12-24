"""Export the four reviewed SANPO checkpoints. Run from the project root, without Drive credentials."""
import hashlib
import json
from pathlib import Path
import sys
import tempfile

import numpy as np
import onnx
import onnxruntime as ort
from PIL import Image, ImageOps
import torch
from torch import nn
import torch.nn.functional as F

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "sanpo_colab"))
from pidnet import PIDNet
from pp_tiny import PPTiny
from sem_models import WEIGHTS, prepare_arch
from split_models import split_yolo

WORK = Path(".tools/sanpo_mobile")
ASSETS = Path("app/src/main/assets/models")
FIXTURES = Path("app/src/androidTest/assets/reference")
CLASSES = ['diğer','taşıt yolu','kaldırım','bordür','yaya geçidi','kaplamalı patika','arazi','merdiven']
COMMON = np.array([0,1,2,5,11,10,7,9], dtype=np.uint8)
SIZE = (512,288)
MEAN, STD = [.485,.456,.406], [.229,.224,.225]
MANIFEST = "ae03a3e4dcbfdbe0b9e076434eb58a4db5348f03cf384ff10609057f13be346f"
ARCHES = {'SWIFT':'SwiftNet-R18','YOLO':'YOLO26n-sem'}
MODELS = {
    'YOLO': ('yolo07.pt', 7, 'fast1', 'yolo-sanpo-e07.onnx',
             'a879815a9b349b1e9305e81ac8a3dc9a2f789fd1fdc7cdd57714c9e7f51adb46'),
    'SWIFT': ('swift10.pt', 10, 'fast1', 'swift-sanpo-e10.onnx',
              '5bc6081ca88c89aa5f424aaa77ce4ee13a25d1760add0f0b95df1b69e134da16'),
    'PID': ('pid05.pt', 5, 'v2.1', 'pidnet-sanpo-e05.onnx',
            '8229df730802f2dea0e6e90be054c1bfc83713c16cce8baaa3137a28ee2f1e48'),
    'PP': ('pp03.pt', 3, 'pp_tiny_1', 'pp-sanpo-e03.onnx',
           '8042aca401e1f794b8607fd723c413f6e20ba7ea56b21a483afb65544e3f6a8a'),
}


def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f,"sha256").hexdigest()


def labels(scores):
    # train.logits resizes scores before argmax. Preserve that order for small classes.
    return F.interpolate(scores, size=SIZE[::-1], mode='bilinear', align_corners=False).argmax(1).int()


class Classifier(nn.Module):
    def __init__(self, net):
        super().__init__()
        self.net = net

    def forward(self, x):
        return labels(self.net(x))


class PPSecond(nn.Module):
    def __init__(self, net):
        super().__init__()
        self.backbone = net.backbone
        self.head = net.decode_head

    def forward(self, a):
        body = self.backbone
        b = body.trans1(body.smb3(a))
        c = body.trans2(body.smb4(b))
        return labels(self.head(body.inj_module(a,b,c)))


def export(net, x, path, src='rgb', dst='labels', *, fold=True):
    torch.onnx.export(net.eval(), (x,), str(path), input_names=[src], output_names=[dst],
                      opset_version=17, dynamo=False, do_constant_folding=fold)
    onnx.checker.check_model(str(path))
    options=ort.SessionOptions()
    options.intra_op_num_threads=4
    return ort.InferenceSession(str(path),options,providers=['CPUExecutionProvider'])


def samples():
    files=sorted(Path("reports/sanpo/reference/rgb").glob("*.jpg"))
    if len(files)<4:
        raise FileNotFoundError("Önce tools/smoke.py ile SANPO örneklerini hazırlayın.")
    for file in files[:4]:
        with Image.open(file) as image:
            for portrait in (False,True):
                frame=image.convert('RGB')
                if portrait:
                    frame=ImageOps.fit(frame,(384,512),method=Image.Resampling.BILINEAR)
                picture=ImageOps.pad(frame,SIZE,method=Image.Resampling.BILINEAR,color=(114,114,114))
                x=(np.asarray(picture,np.float32)/255-np.float32(MEAN))/np.float32(STD)
                content=ImageOps.contain(frame,SIZE,method=Image.Resampling.BILINEAR)
                yield file.stem+('_portrait' if portrait else ''),picture,content,np.ascontiguousarray(x.transpose(2,0,1)[None])


@torch.inference_mode()
def convert(name, out):
    checkpoint,epoch,version,filename,expected=MODELS[name]
    path=WORK/checkpoint
    if digest(path)!=expected:
        raise ValueError(f"Beklenmeyen eğitim dosyası {path}")
    ck=torch.load(path,map_location='cpu',weights_only=True)
    cfg=ck['config']
    if (cfg['classes']!=CLASSES or tuple(cfg['size'])!=SIZE or
        cfg['version']!=version or ck['metrics']['epoch']!=epoch or cfg['manifest']!=MANIFEST):
        raise ValueError(f"Model sözleşmesi uyuşmuyor {path}")
    if name in ARCHES:
        arch=ARCHES[name]
        if cfg['architecture']!=arch or cfg['pretrain']!=WEIGHTS[arch][2]:
            raise ValueError(f"Beklenmeyen mimari {arch}")
        net=prepare_arch(arch,Path('.tools/swift'))()
        if name=='YOLO':
            for key,values in [('mean',MEAN),('std',STD)]:
                if not torch.equal(ck['model'][key].flatten(),torch.tensor(values)):
                    raise ValueError("YOLO normalizasyonu farklı")
    else:
        if ck['classes']!=CLASSES or cfg['mean']!=MEAN or cfg['std']!=STD:
            raise ValueError(f"Beklenmeyen sınıflar veya normalizasyon {path}")
        net = PIDNet(planes=32,num_classes=8,augment=False) if name=='PID' else PPTiny()
    net.load_state_dict(ck['model'],strict=True)
    net.eval()
    x0=torch.zeros(1,3,*SIZE[::-1])
    # Folding scale-specific batch norms into the shared SwiftNet backbone would triple its kernels.
    full=export(Classifier(net),x0,out/filename,fold=name!='SWIFT')
    if name=='PP':
        first=nn.Sequential(net.backbone.smb1,net.backbone.smb2).eval()
        stage1=export(first,x0,out/'PP-1.onnx',dst='features')
        stage2=export(PPSecond(net),first(x0),out/'PP-2.onnx',src='features')
    elif name=='YOLO':
        stage1,stage2=split_yolo(out/filename)
    tests=[]
    for key,frame,content,x in samples():
        scores=net(torch.from_numpy(x))
        if not torch.isfinite(scores).all():
            raise ValueError("Geçersiz PyTorch çıktısı")
        ref=labels(scores).numpy()
        actual=full.run(None,{'rgb':x})[0]
        if actual.shape!=(1,288,512) or actual.dtype!=np.int32 or actual.min()<0 or actual.max()>7:
            raise ValueError("ONNX çıktı biçimi geçersiz")
        row=dict(frame=key,onnx_agreement=float((ref==actual).mean()))
        if name in ('PP','YOLO'):
            features=stage1.run(None,{'rgb':x})[0]
            split=stage2.run(None,{stage2.get_inputs()[0].name:features})[0]
            row.update(split_agreement=float((ref==split).mean()))
        if min(v for k,v in row.items() if k!='frame')<.999:
            raise ValueError(row)
        tests.append(row)
        if key in ('0003','0003_portrait'):
            portrait=key.endswith('_portrait')
            suffix='_portrait' if portrait else ''
            # Test the exact unpadded source. Verify that it reconstructs the training input.
            left,top=(SIZE[0]-content.width)//2,(SIZE[1]-content.height)//2
            canvas=Image.new("RGB",SIZE,(114,114,114))
            canvas.paste(content,(left,top))
            if canvas.tobytes()!=frame.tobytes():
                raise ValueError("Test girdisi ve model dolgusu eşleşmiyor")
            mask=COMMON[ref[0,top:top+content.height,left:left+content.width]]
            content.save(out/('rgb_sanpo'+suffix+'.png'))
            h,w=mask.shape
            mw,mh=[max(1,int(d*256/max(w,h)+.5)) for d in (w,h)]
            xs=((np.arange(mw)+.5)*w/mw).astype(int)
            ys=((np.arange(mh)+.5)*h/mh).astype(int)
            (out/(name+suffix+'.bin')).write_bytes(mask[np.ix_(ys,xs)].tobytes())
    print(name,filename,tests,flush=True)
    return dict(epoch=epoch,checkpoint_sha256=expected,asset=filename,metrics=ck['metrics'],tests=tests)


def main():
    torch.set_num_threads(4)
    WORK.mkdir(exist_ok=True,parents=True)
    FIXTURES.mkdir(exist_ok=True,parents=True)
    ASSETS.mkdir(exist_ok=True,parents=True)
    with tempfile.TemporaryDirectory(dir=WORK) as folder:
        out=Path(folder)
        models={name:convert(name,out) for name in MODELS}
        report=dict(classes=CLASSES,common=COMMON.tolist(),size=SIZE,manifest=MANIFEST,
                    torch=torch.__version__,onnxruntime=ort.__version__,models=models,
                    graphs={f.name:digest(f) for f in sorted(out.glob("*.onnx"))})
        # No published asset is touched until all models and both split paths pass.
        for f in out.iterdir():
            dest=ASSETS if f.suffix=='.onnx' else FIXTURES
            f.replace(dest/f.name)
        path=Path('reports/sanpo/mobile-export.json')
        path.write_text(json.dumps(report,indent=2,ensure_ascii=False)+'\n',encoding='utf8')
        print(path)


if __name__=='__main__':
    main()
