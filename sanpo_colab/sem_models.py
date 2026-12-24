import hashlib, sys, importlib.util, types
from pathlib import Path
import torch
from torch import nn
import torch.nn.functional as F
import requests
from types import SimpleNamespace

WEIGHTS={
    'YOLO26n-sem':('yolo26n-sem.pt','https://github.com/ultralytics/assets/releases/download/v8.4.0/yolo26n-sem.pt',
                   'f3f293cca764de1f93044030d8d5612de9c5ffbf37c9c8ea1b69418b73038999'),
    'SwiftNet-R18':('psn-r18-mvd.pth','https://drive.usercontent.google.com/download?id=1jtFZ5MNWCIA7KGns3tEQrBob0_eKSE_a&export=download&confirm=t',
                    '54a18e75237bf56b8497dde797a65e6c071bad58732388d7255ae301d37408d8')}
SWIFT='https://raw.githubusercontent.com/jsaric/panoptic-swiftnet/d1040549e20d734567076a85ecac54faf86f95b2/'
FILES=[
 ('swiftnet_util','model/swiftnet_util.py','46d25881b2395432f61d1f1f1a0b8d526286351aade80bd1eb959cde1e89126c'),
 ('resnet','model/backbone/resnet.py','3def65a24c592ce9128d2d7fab8f92f5c0e49834f527d6c5fccefcccf4c330f0'),
 ('psn_modules','model/psn_modules.py','75a1e7b33204b783f1858d786e2bb31b93a9b1d628f9186fc57a1590530c6015')]

def fetch_checked(path,url,digest):
    if path.is_file():
        if hashlib.sha256(path.read_bytes()).hexdigest()!=digest:raise ValueError(f'{path} farklı bir dosya, üzerine yazılmadı.')
        return path
    path.parent.mkdir(parents=True,exist_ok=True)
    for i in range(3):
        try:
            r=requests.get(url,timeout=(15,100))
            r.raise_for_status()
            if hashlib.sha256(r.content).hexdigest()!=digest:raise ValueError('Dosya özeti farklı.')
            temp=path.with_suffix(path.suffix+'.part')
            temp.write_bytes(r.content)
            temp.replace(path)
            return path
        except (requests.RequestException,ValueError) as exc:
            if i==2:raise RuntimeError(f'İndirilemedi. Bilgisayardaki aynı dosyayı şu konuma kopyalayıp tekrar dene: {path}') from exc

def swift_modules(cache):
    package='sanpo_swift'
    sys.modules[package]=types.ModuleType(package)
    parts={}
    for name,rel,digest in FILES:
        path=fetch_checked(cache/rel.replace('/','_'),SWIFT+rel,digest)
        key=package+'.'+name
        spec=importlib.util.spec_from_file_location(key,path)
        module=importlib.util.module_from_spec(spec)
        sys.modules[key]=module
        exec(compile(path.read_text(encoding='utf8').replace('from model.swiftnet_util import','from sanpo_swift.swiftnet_util import'),str(path),'exec'),module.__dict__)
        parts[name]=module
    # Saved per-level BN buffers already have the final names. Avoid legacy key remapping.
    parts['swiftnet_util'].MultiLevelNorm._load_from_state_dict=nn.Module._load_from_state_dict
    return SimpleNamespace(**parts)

class SwiftEight(nn.Module):
    def __init__(self,path,mods):
        super().__init__()
        self.backbone=mods.resnet.resnet18(num_levels=3)
        self.decoder=mods.psn_modules.PanopticSwiftNetDecoder(
            'SHARED',512,'res5_2',[[512,256],[512,256,128],[256,128,64],[128,64],64],
            [['res5o_1','res4o_2'],['res5o_0','res4o_1','res3o_2'],
             ['res4o_0','res3o_1','res2o_2'],['res3o_0','res2o_1'],'res2o_0'],256,3)
        self.sem_seg_head=mods.psn_modules.FastPanopticSwiftNetHead(256,[65],['sem_seg'])
        state=torch.load(path,map_location='cpu',weights_only=True)['model']
        self.load_state_dict({k:v for k,v in state.items() if not k.startswith('ins_embed_head.')},strict=True)
        self.sem_seg_head.classifier['sem_seg'][-1]=nn.Conv2d(256,8,1)
    @property
    def head8(self):return self.sem_seg_head.classifier['sem_seg'][-1]
    def forward(self,x):
        # Three pyramid scales require divisibility by 128. Remove symmetric padding at stride 4.
        assert x.shape[-2:]==(288,512)
        padded=F.pad(x,(0,0,48,48))
        z=self.decoder(self.backbone(padded))['semantic_features']
        y=self.sem_seg_head(z)['sem_seg']
        assert y.shape[-2:]==(96,128)
        return y[:,:,12:-12,:]

class YoloEight(nn.Module):
    def __init__(self,path):
        super().__init__()
        from ultralytics import YOLO
        self.net=YOLO(str(path),task='semantic').model.float()
        assert self.net.__class__.__name__=='SemanticSegmentationModel'
        last=self.net.model[-1]
        assert last.nc==19 and self.net.names[0]=='road' and self.net.names[1]=='sidewalk'
        last.classifier[-1]=nn.Conv2d(last.classifier[-1].in_channels,8,1)
        last.aux_head=None
        last.nc=8
        self.net.nc=8
        self.net.names=dict(enumerate(['other','road','sidewalk','curb','crosswalk','paved_trail','terrain','stairs']))
        self.net.requires_grad_(True)
        self.register_buffer('std',torch.tensor([.229,.224,.225])[None,:,None,None])
        self.register_buffer('mean',torch.tensor([.485,.456,.406])[None,:,None,None])
    @property
    def head8(self):return self.net.model[-1].classifier[-1]
    def forward(self,x):
        # MainSet returns ImageNet-normalized RGB, YOLO expects RGB in [0,1].
        y=self.net((x*self.std+self.mean).clamp(0,1))
        assert y.ndim==4 and y.shape[1]==8
        return y

def prepare_arch(arch,cache):
    filename,url,digest=WEIGHTS[arch]
    path=fetch_checked(cache/filename,url,digest)
    if arch=='SwiftNet-R18':
        mods=swift_modules(cache)
        return lambda:SwiftEight(path,mods)
    return lambda:YoloEight(path)
