"""CPU equivalence test. Run paddle and torch halves in the respective environments."""
import sys, hashlib
from pathlib import Path
import numpy as np
tmp=Path('../.tools')
artifact=tmp/'pp_compare_ref.npz'
if sys.argv[1]=='paddle':
    import paddle
    import paddle.nn as nn
    import paddle.nn.functional as F
    from PIL import Image
    # The original modules, without registry, trainers or optional downloads.
    mob=(tmp/'pp_mob.py').read_text(encoding='utf8')
    exec(mob[mob.index('def _make_divisible'):mob.index('class MobileNetV3(')])
    exec(mob[mob.index('class Hardsigmoid'):mob.index('class SEModule')])
    DropPath=lambda p:nn.Identity() # inference only
    for name in ('strideformer','pp_mobileseg'):
        source=(tmp/(name+'.py')).read_text(encoding='utf8')
        exec('\n'.join(line for line in source.splitlines() if not line.startswith(('from paddleseg','@manager'))))
    model=PPMobileSeg(150,MobileSeg_Tiny(inj_type='AAM',out_feat_chs=[32,64,128]))
    params=paddle.load(str(tmp/'pp_tiny.pdparams'))
    assert not any(model.set_state_dict(params))
    model.eval()
    pics=sorted(Path('data/val').glob('*.jpg'))
    x=np.stack([np.array(Image.open(p).convert('RGB')) for p in [pics[0],pics[len(pics)//2],pics[-1]]]).astype('float32')/255
    x=((x-np.float32([.485,.456,.406]))/np.float32([.229,.224,.225])).transpose(0,3,1,2)
    with paddle.no_grad():
        y=model.decode_head(model.backbone(paddle.to_tensor(x))).numpy()
    np.savez(artifact,x=x,y=y)
else:
    from pp_tiny import *
    torch.set_num_threads(4)
    d=np.load(artifact)
    net=pretrained_pp(tmp/'pp_tiny.pdparams',150).eval()
    with torch.no_grad():
        y=net(torch.from_numpy(d['x'])).numpy()
    print(y.shape,np.abs(y-d['y']).max(),np.abs(y-d['y']).mean(),(y.argmax(1)==d['y'].argmax(1)).mean())
    assert np.allclose(y,d['y'],rtol=1e-4,atol=2e-4)

