"""SwiftNet E10, same weights with a square input for portrait camera experiments."""
import argparse
import hashlib
import json
from pathlib import Path
import sys
import numpy as np
from PIL import Image, ImageOps
import torch
import torch.nn.functional as F

sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'sanpo_colab'))
from sem_models import prepare_arch

CHECKPOINT = Path('.tools/sanpo_mobile/swift10.pt')
EXPECTED = '5bc6081ca88c89aa5f424aaa77ce4ee13a25d1760add0f0b95df1b69e134da16'
OUT = Path('app/src/main/assets/models/swift-e10-256.onnx')
MEAN = np.float32([.485,.456,.406])
STD = np.float32([.229,.224,.225])


class Square(torch.nn.Module):
    def __init__(self, net):
        super().__init__()
        self.net = net

    def forward(self,x):
        # 256 is divisible by 128. All three scales remain active, no internal border.
        n = self.net
        features = n.decoder(n.backbone(x))['semantic_features']
        scores = n.sem_seg_head(features)['sem_seg']
        return F.interpolate(scores,(256,256),mode='bilinear',align_corners=False).argmax(1).int()


def rgb(im):
    return ((np.asarray(im,np.float32)/255-MEAN)/STD).transpose(2,0,1).copy()


def export(net):
    import onnx
    import onnxruntime as ort
    model=Square(net).eval()
    local=CHECKPOINT.parent/OUT.name
    torch.onnx.export(model,torch.zeros((1,3,256,256)),str(local),input_names=['rgb'],
                      output_names=['labels'],opset_version=17,dynamo=False,do_constant_folding=False)
    onnx.checker.check_model(str(local))
    sess=ort.InferenceSession(str(local),providers=['CPUExecutionProvider'])
    files=sorted(Path('reports/sanpo/reference/rgb').glob('*.jpg'))[:4]
    assert len(files)==4
    for file in files:
        for size in [(512,288),(216,288)]:
            frame=ImageOps.fit(Image.open(file).convert('RGB'),size,method=Image.Resampling.BILINEAR)
            x=rgb(ImageOps.pad(frame,(256,256),method=Image.Resampling.BILINEAR,color=(114,)*3))[None]
            y=sess.run(None,{'rgb':x})[0]
            assert y.shape==(1,256,256) and y.dtype==np.int32 and 0<=y.min()<=y.max()<8
            assert (y==model(torch.from_numpy(x)).numpy()).mean()>=.999
    OUT.write_bytes(local.read_bytes())
    print(OUT,hashlib.sha256(OUT.read_bytes()).hexdigest())


def evaluate(net):
    # Use identical center crops of labelled validation images. Neither model sees test labels.
    device='cuda' if torch.cuda.is_available() else 'cpu'
    net=net.to(device)
    small=Square(net).eval()
    scores={}
    for split in ['val','stress']:
        files=sorted(Path('sanpo_colab/data',split).glob('*.jpg'))
        assert len(files)==dict(val=1870,stress=419)[split]
        conf={k:np.zeros((8,8),dtype=np.int64) for k in ['full','square']}
        for i in range(0,len(files),8):
            src=[]
            labels=[]
            for file in files[i:i+8]:
                src.append(np.asarray(ImageOps.fit(Image.open(file).convert('RGB'),(216,288),method=Image.Resampling.BILINEAR)))
                labels.append(np.asarray(ImageOps.fit(Image.open(file.with_suffix('.png')),(216,288),method=Image.Resampling.NEAREST)))
            gt=np.stack(labels)
            x=torch.from_numpy(np.stack(src)).to(device).permute(0,3,1,2).float()
            def normalize(x):
                return ((x/255-torch.as_tensor(MEAN,device=device)[None,:,None,None])/
                        torch.as_tensor(STD,device=device)[None,:,None,None])
            a=normalize(F.pad(x,(148,148,0,0),value=114))
            b=normalize(F.pad(F.interpolate(x,(256,192),mode='bilinear',align_corners=False,antialias=True).round(),(32,32,0,0),value=114))
            full=F.interpolate(net(a),(288,512),mode='bilinear',align_corners=False).argmax(1)[:,:,148:-148]
            square=F.interpolate(small(b)[:,None,:,32:-32].float(),(288,216),mode='nearest-exact')[:,0].long()
            for key,pred in [('full',full),('square',square)]:
                conf[key]+=np.bincount((8*gt.astype(np.int64)+pred.cpu().numpy())[gt<8],minlength=64).reshape(8,8)
        scores[split]={}
        for name,cm in conf.items():
            tp=cm.diagonal()
            data=dict(frames=len(files),miou=float(np.nanmean(tp/(cm.sum(0)+cm.sum(1)-tp))),
                      road_to_sidewalk=float(cm[1,2]/cm[1].sum()),confusion=cm.tolist())
            scores[split][name]=data
            print(split,name,data['miou'],data['road_to_sidewalk'],flush=True)
    Path('reports/swift-portrait-09.json').write_text(json.dumps(scores,indent=2))


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--evaluate',action='store_true')
    args=parser.parse_args()
    torch.set_num_threads(4)
    if hashlib.sha256(CHECKPOINT.read_bytes()).hexdigest()!=EXPECTED:
        raise ValueError('Wrong SwiftNet checkpoint')
    net=prepare_arch('SwiftNet-R18',Path('.tools/swift'))()
    net.load_state_dict(torch.load(CHECKPOINT,map_location='cpu',weights_only=True)['model'],strict=True)
    with torch.inference_mode():
        (evaluate if args.evaluate else export)(net.eval())
