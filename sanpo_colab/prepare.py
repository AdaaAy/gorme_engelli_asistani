import requests, threading, time, hashlib, csv, io, json
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
from PIL import Image,ImageOps
import numpy as np
from tqdm.auto import tqdm
BASE='https://storage.googleapis.com/gresearch/sanpo_dataset/v0/sanpo-real/'
local=threading.local()
def fetch(path,optional=False):
    if not hasattr(local,'s'): local.s=requests.Session()
    for i in range(6):
        try:
            r=local.s.get(BASE+path,timeout=45)
            if optional and r.status_code==404:return None
            r.raise_for_status()
            return r.content
        except requests.RequestException:
            if i==5:raise
            time.sleep(2**i)
def root(s):return s+'/camera_chest/left/'
def manifest():
    ids,test=[fetch('splits/'+x+'_session_ids.txt').decode().splitlines() for x in ('train','test')]
    assert not set(ids)&set(test)
    def frames(s):
        a=fetch(root(s)+'frame_segmentation_annotation_type.json',True)
        return sorted(int(k) for k,v in json.loads(a or '{}').items() if v=='HUMAN_ANNOTATED')
    with ThreadPoolExecutor(12) as pool:
        groups={s:f for s,f in zip(ids,pool.map(frames,ids)) if f}
    assert hashlib.sha256('\n'.join(groups).encode()).hexdigest()=='e8894d8db7a9cb9e9523d232492a979929b79212e55e36afac4367e351cf861e'
    with open('frames.csv','w',newline='') as file:
        w=csv.writer(file)
        w.writerow(['split','pilot','session','frame'])
        for i,(s,fs) in enumerate(groups.items(),1):
            part='stress' if i in [8,9,23,51] else 'val' if i in [5,20,25,30,34,35,40,45,50,55,60,65,70,75,80,85,90,95,96,100,105,110,115] else 'train'
            for f in fs:w.writerow([part,int(i in [1,3,11,38,44,46,98,103,34,110]),s,f'{f:06}'])
LUT=np.array([255,1,3,2,0,4,5,0,0,0,0,0,0,0,0,7,0,255]+[0]*12+[6],dtype=np.uint8)
def pair(row):
    part,pilot,s,f=row
    p=Path('data')/part/(s+'_'+f)
    if p.with_suffix('.png').exists() and p.with_suffix('.jpg').exists():return
    def read(folder):
        x=Image.open(io.BytesIO(fetch(root(s)+folder+'/'+f+'.png')))
        assert x.mode in ('RGB','RGBA')
        return x.convert('RGB')
    m=read('segmentation_masks')
    x=read('video_frames')
    assert x.size==m.size and m.getchannel(0).getextrema()[1]<len(LUT)
    x=ImageOps.contain(x,(512,512),Image.Resampling.BILINEAR)
    m=Image.fromarray(LUT[np.asarray(m.getchannel(0).resize(x.size,Image.Resampling.NEAREST))])
    assert m.getextrema()[0]!=255
    for img,ext,fmt in [(x,'.jpg','JPEG'),(m,'.png','PNG')]:
        tmp=p.with_suffix(ext+'.tmp')
        img.save(tmp,fmt,quality=95)
        tmp.replace(p.with_suffix(ext))
def rows(pilot=True):
    with open('frames.csv') as file: items=list(csv.reader(file))[1:]
    result=[r for r in items if r[0]!='stress' and (not pilot or r[1]=='1')]
    assert len(set((s,f) for _,_,s,f in result))==len(result)
    assert not set(r[2] for r in result if r[0]=='train') & set(r[2] for r in result if r[0]=='val')
    assert [sum(r[0]==k for r in result) for k in ('train','val')]==([671,168] if pilot else [7114,1870])
    return result
def prepare(pilot=True):
    for k in ['train','val']: (Path('data')/k).mkdir(exist_ok=True,parents=True)
    items=rows(pilot)
    with ThreadPoolExecutor(8) as pool:
        for _ in tqdm(pool.map(pair,items),total=len(items)):pass
if __name__=='__main__':
    if not Path('frames.csv').exists():manifest()
    prepare()
