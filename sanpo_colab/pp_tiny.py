# Copyright (c) 2023 PaddlePaddle Authors. Apache License 2.0, see PP_LICENSE.txt.
# PyTorch adaptation of PaddleSeg revision 3c4db66de1d9d59d0628ed87590b6308a2f4aa2a
# strideformer.py and pp_mobileseg.py. Tiny / AAM only, returns pre-resize logits.
import torch
import torch.nn as nn
import torch.nn.functional as F
from collections import OrderedDict

def cb(ci,co,k=1,s=1,g=1,act=None,key='c'):
    return nn.Sequential(OrderedDict([(key,nn.Conv2d(ci,co,k,s,k//2,groups=g,bias=False)),
        ('bn',nn.BatchNorm2d(co)),('act',act() if act else nn.Identity())]))

class SE(nn.Module):
    def __init__(self,c):
        super().__init__()
        self.conv1=nn.Conv2d(c,c//4,1)
        self.conv2=nn.Conv2d(c//4,c,1)
    def forward(self,x):
        w=self.conv2(F.relu(self.conv1(x.mean((2,3),keepdim=True))))
        return x*(w*.2+.5).clamp(0,1)

class Unit(nn.Module):
    def __init__(self,c,k,m,n,se,act,s):
        super().__init__()
        self.expand_conv=cb(c,m,act=act)
        self.bottleneck_conv=cb(m,m,k,s,m,act)
        self.mid_se=SE(m) if se else nn.Identity()
        self.linear_conv=cb(m,n)
        self.skip=s==1 and c==n
    def forward(self,x):
        y=self.linear_conv(self.mid_se(self.bottleneck_conv(self.expand_conv(x))))
        return x+y if self.skip else y

class Stage(nn.Module):
    def __init__(self,c,blocks,stem=False):
        super().__init__()
        self.conv=cb(3,c,3,2,act=nn.Hardswish) if stem else nn.Identity()
        layers=[]
        for spec in blocks:
            layers.append(Unit(c,*spec))
            c=spec[2]
        self.blocks=nn.Sequential(*layers)
    def forward(self,x):return self.blocks(self.conv(x))

class Position(nn.Module):
    def __init__(self,d):
        super().__init__()
        self.pos_embed=nn.Parameter(torch.zeros(1,d,16))
    def forward(self,x):
        return x+F.interpolate(self.pos_embed,size=x.shape[-1],mode='linear',align_corners=False)

def resize(x,hw):return F.interpolate(x,size=hw,mode='bilinear',align_corners=False)

class Axial(nn.Module):
    def __init__(self,c,key):
        super().__init__()
        d=4*key
        self.scale=key**-.5
        self.stride_conv=nn.Sequential(nn.Conv2d(c,c,3,2,1,groups=c),nn.BatchNorm2d(c))
        self.to_q=cb(c,d)
        self.to_k=cb(c,d)
        self.to_v=cb(c,2*d)
        self.proj=nn.Sequential(nn.ReLU6(),cb(2*d,c))
        for axis in ('row','column'):
            setattr(self,'proj_encode_'+axis,nn.Sequential(nn.ReLU6(),cb(2*d,2*d)))
            for name in ('q','k'):setattr(self,'pos_emb_'+axis+name,Position(d))
        self.dwconv=cb(4*d,4*d,3,g=4*d)
        self.pwconv=cb(4*d,c)
    def axis(self,q,k,v,dim,name):
        b=q.shape[0]
        def heads(x):
            return x.reshape(b,4,-1,x.shape[-1])
        q=heads(getattr(self,'pos_emb_'+name+'q')(q.mean(dim)))
        k=heads(getattr(self,'pos_emb_'+name+'k')(k.mean(dim)))
        v=heads(v.mean(dim))
        attn=((q.transpose(-2,-1)@k)*self.scale).softmax(-1)
        y=(attn@v.transpose(-2,-1)).transpose(-2,-1).flatten(1,2).unsqueeze(dim)
        return getattr(self,'proj_encode_'+name)(y)
    def forward(self,x):
        hw=x.shape[-2:]
        x=self.stride_conv(x)
        q,k,v=self.to_q(x),self.to_k(x),self.to_v(x)
        detail=self.pwconv(F.relu6(self.dwconv(torch.cat([q,k,v],1))))
        context=self.axis(q,k,v,-1,'row')+self.axis(q,k,v,-2,'column')
        return resize(F.hardsigmoid(self.proj(v+context))*detail,hw)

class FFN(nn.Module):
    def __init__(self,c,h):
        super().__init__()
        self.fc1=cb(c,h)
        self.dwconv=nn.Conv2d(h,h,3,1,1,groups=h)
        self.fc2=cb(h,c)
    def forward(self,x):return self.fc2(F.relu6(self.dwconv(self.fc1(x))))

class Block(nn.Module):
    def __init__(self,c,key,m,p):
        super().__init__()
        self.attn=Axial(c,key)
        self.mlp=FFN(c,c*m)
        self.p=p
    def drop(self,x):
        if not self.training or not self.p:return x
        return x*x.new_empty(x.shape[0],1,1,1).bernoulli_(1-self.p)/(1-self.p)
    def forward(self,x):
        x=x+self.drop(self.attn(x))
        return x+self.drop(self.mlp(x))

class Transformer(nn.Module):
    def __init__(self,c,key,m):
        super().__init__()
        self.transformer_blocks=nn.Sequential(*(Block(c,key,m,p) for p in (0.,.1)))
    def forward(self,x):return self.transformer_blocks(x)

class AAM(nn.Module):
    def __init__(self):
        super().__init__()
        for name in ('embedding_list','act_embedding_list'):
            setattr(self,name,nn.ModuleList(cb(c,256,key='conv') for c in (32,64,128)))
    def forward(self,a,b,c):
        size=b.shape[-2:]
        inputs=[resize(a,size),b,c]
        f=[layer(x) for layer,x in zip(self.embedding_list,inputs)]
        g=[layer(x).sigmoid() for layer,x in zip(self.act_embedding_list,inputs)]
        return g[0]*g[1]*resize(g[2],size)*(f[0]+f[1])+resize(f[2],size)

class StrideTiny(nn.Module):
    def __init__(self):
        super().__init__()
        self.smb1=Stage(16,[(3,16,16,True,nn.ReLU,1),(3,64,32,False,nn.ReLU,2),(3,48,24,False,nn.ReLU,1)],True)
        for i,(ci,k,m,n) in enumerate([(24,5,96,32),(32,5,160,64),(64,3,384,128)],2):
            setattr(self,f'smb{i}',Stage(ci,[(k,m,n,True,nn.Hardswish,s) for s in (2,1)]))
        self.trans1=Transformer(64,16,2)
        self.trans2=Transformer(128,24,4)
        self.inj_module=AAM()
    def forward(self,x):
        a=self.smb2(self.smb1(x))
        b=self.trans1(self.smb3(a))
        c=self.trans2(self.smb4(b))
        return self.inj_module(a,b,c)

class PPTiny(nn.Module):
    def __init__(self,classes=8):
        super().__init__()
        self.backbone=StrideTiny()
        self.decode_head=nn.Sequential(OrderedDict([
            ('linear_fuse',cb(256,256,g=256,act=nn.ReLU,key='conv')),
            ('dropout',nn.Dropout2d(.1)),('conv_seg',nn.Conv2d(256,classes,1))]))
    def forward(self,x):return self.decode_head(self.backbone(x))


PP_URL='https://bj.bcebos.com/paddleseg/dygraph/ade20k/pp_mobileseg_tiny/model.pdparams'
PP_SHA='e42f1aa5ee52baa3ad561f1a720e27e8becd5a12fa88e4b4e4b77055a4ba39ed'

def pretrained_pp(path,classes=8):
    import hashlib,pickle,numpy as np
    raw=path.read_bytes()
    if hashlib.sha256(raw).hexdigest()!=PP_SHA:raise ValueError('ADE20K dosya özeti uyuşmuyor.')
    src=pickle.loads(raw)
    net=PPTiny(classes)
    state={k.replace('._mean','.running_mean').replace('._variance','.running_var'):torch.from_numpy(v)
           for k,v in src.items() if isinstance(v,np.ndarray)}
    skip={'decode_head.conv_seg.weight','decode_head.conv_seg.bias'} if classes in (8,9) else set()
    assert len(state)==453
    for key in skip:del state[key]
    missing,extra=net.load_state_dict(state,strict=False)
    assert not extra and set(missing)==skip
    print(len(state),'ADE20K tensörü yüklendi ·',classes,'sınıf')
    return net
