from train import *
from prepare import hashlib
import zipfile
rows(False)
seen=set()
preview=Image.new('RGB',(768,1440))
n=0
for part in ['train','val']:
    data=Sanpo(part,True)
    counts=np.zeros(256,dtype=np.int64)
    sessions=set()
    for i,p in enumerate(data.paths):
        x,y=data.raw(i)
        h=hashlib.sha256(x.tobytes()).hexdigest()
        assert h not in seen
        seen.add(h)
        counts+=np.bincount(y.flatten(),minlength=256)
        s=p.stem[:-7]
        if s not in sessions:
            sessions.add(s)
            rgb=Image.fromarray(x)
            overlay=Image.blend(rgb,Image.fromarray(colors[y]),.45)
            for j,img in enumerate([rgb,overlay]):
                preview.paste(img.crop((0,160,512,352)).resize((384,144)),(384*j,144*n))
            n+=1
    assert not counts[8:255].any()
    print(part,len(sessions),len(data),counts[:8])
preview.save('kontrol.jpg',quality=93)
with zipfile.ZipFile('SANPO.zip','w',zipfile.ZIP_DEFLATED,compresslevel=2) as z:
    for f in ['frames.csv','train.py','prepare.py','pidnet.py','model_utils.py','LICENSE','city.pt','KAYNAK.txt']:
        z.write(f)
    for k,_,s,f in rows():
        for ext in ['jpg','png']:z.write(f'data/{k}/{s}_{f}.{ext}')
with zipfile.ZipFile('SANPO.zip') as z:assert z.testzip() is None
print(hashlib.sha256(Path('SANPO.zip').read_bytes()).hexdigest())
