"""Synthetic semantic masks and local photos for integration testing only."""
import json,tempfile,io,zipfile
import numpy as np
from PIL import Image
from pathlib import Path
import torch
import vistas_data as vd
import vistas_pp as pp

def fixtures(p):
    cfg={'labels':[{'name':'test'} for _ in range(66)]}
    for k,(name,_) in vd.SOURCE.items():cfg['labels'][k]['name']='test--'+name
    assert vd.validate_labels(cfg)
    with zipfile.ZipFile(p,'w') as z:
        z.writestr('test/config_v1.2.json',json.dumps(cfg))
        z.writestr('test/config_v2.0.json',json.dumps({'labels':[{}]*124}))
        for group,num,src in [('training',16,'train'),('validation',4,'val')]:
            for i,f in enumerate(sorted((vd.BASE/'sanpo_colab/data'/src).glob('*.jpg'))[:num]):
                key=f'{src}_{i}'
                with Image.open(f) as x:w,h=x.size
                labels=np.array([0,2,8,9,13,15,23,29,36,41,65],np.uint8)
                y=Image.fromarray(np.tile(labels[np.arange(w)*len(labels)//w],(h,1)))
                y.putpalette([j for j in range(256) for _ in range(3)])
                b=io.BytesIO()
                y.save(b,format='PNG')
                z.write(f,f'test/{group}/images/{key}.jpg')
                z.writestr(f'test/{group}/v1.2/labels/{key}.png',b.getvalue())
                z.writestr(f'test/{group}/v2.0/labels/{key}.png',b'invalid')
def main():
    assert abs(pp.lr(1499,225000)-.0006)<1e-10 and pp.lr(0,225000)==1e-6 and pp.lr(224999,225000)>0
    assert vd.LUT[[0,29,13,2,9,15,8,23,36,41,65,255]].tolist()==[0,1,2,3,4,5,6,7,8,8,255,255]
    x=torch.tensor([[[1,2],[5,255]]])
    z=torch.nn.functional.one_hot(x.clamp(max=8),9).permute(0,3,1,2).float()*100
    assert pp.lovasz(z,x)<1e-6 and pp.lovasz(-z,x)>.99
    z[:,:,1,1]=0
    assert pp.lovasz(z,x)<1e-6
    with tempfile.TemporaryDirectory() as t:
        root=Path(t)
        p=root/'mapillary-vistas-dataset_public_v1.2.zip'
        fixtures(p)
        (root/'mapillary-vistas-dataset_public_v2.0.zip').touch()
        from unittest.mock import patch
        with patch.object(vd,'DATA',root),patch.object(Path,'home',return_value=root):
            assert vd.discover()==p
        items,digest=vd.prepare(p,True,root,(16,4))
        vd.preview(items['validation'],root/'kontrol.png')
        assert set(np.unique(np.load(items['training'][0])[:,:,3]))==set(range(9))|{255}
        assert vd.prepare(p,True,root,(16,4))[1]==digest
        out=root/'smoke'
        assert len(pp.fit(items,digest,out,1,2,True))==1
        assert len(pp.fit(items,digest,out,2,0,True))==2
        ck=torch.load(out/'last.pt',map_location='cpu',weights_only=True)
        assert ck['metrics']['epoch']==2 and len(ck['confusion'])==9
        assert (out/'metrics.csv').exists()
        print('OK · 480x480, 9 classes, v1.2, CUDA, training, validation, resume',torch.cuda.max_memory_allocated()//2**20,'MiB')
if __name__=='__main__':main()
