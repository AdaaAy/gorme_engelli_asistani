"""Build a local 480-short-side cache from official Vistas v1.2 semantic masks."""
from pathlib import Path, PurePosixPath
import hashlib, json, random, shutil, zipfile, io, re
from concurrent.futures import ThreadPoolExecutor
import numpy as np
from PIL import Image,ImageDraw

BASE=Path(__file__).resolve().parent.parent
DATA=BASE/'.tools'/'vistas'
OUT=BASE/'reports'/'vistas'
NAMES=['background','terrain','road','curb','curb_cut','sidewalk','plain','zebra','covering']
# Mobilio output order from Vision.cs. The original remapping script was not published.
SOURCE={2:('curb',3),8:('crosswalk-plain',6),9:('curb-cut',4),13:('road',2),
        15:('sidewalk',5),23:('crosswalk-zebra',7),29:('terrain',1),
        36:('catch-basin',8),41:('manhole',8),65:('unlabeled',255)}
LUT=np.zeros(256,dtype=np.uint8)
for key,(_,dst) in SOURCE.items(): LUT[key]=dst
LUT[255]=255
COLORS=np.array([[40,40,40],[149,118,55],[176,61,139],[253,191,35],[233,112,22],
                 [15,200,157],[162,191,255],[247,247,247],[218,40,44]],dtype=np.uint8)
def write(path,data):
    path.parent.mkdir(exist_ok=True,parents=True)
    tmp=path.with_suffix(path.suffix+'.part')
    tmp.write_bytes(data)
    tmp.replace(path)

def validate_labels(cfg):
    labels=cfg['labels']
    if len(labels)!=66:raise ValueError('66 sınıflı config_v1.2.json gerekiyor.')
    for i,(suffix,_) in SOURCE.items():
        name=labels[i]['name'].lower().split('--')[-1]
        if name!=suffix:raise ValueError(f'Etiket {i} uyuşmuyor. {name} / {suffix}')
    return True

def discover(source=None):
    if source:
        source=Path(source).expanduser().resolve()
        if not source.exists():raise FileNotFoundError(source)
        return source
    files=[p for d in (DATA,Path.home()/'Downloads') for p in d.glob('*.zip') if 'vistas' in p.name.lower() and 'sample' not in p.name.lower()]
    v12=[p for p in files if re.search(r'v1[._]2(?:\D|$)',p.stem,re.I)]
    if len(v12)==1:return v12[0]
    if len(v12)>1:raise ValueError('Birden fazla Vistas v1.2 ZIP dosyası var. -Kaynak ile birini seç.')
    if DATA.exists() and any(DATA.rglob('config*.json')):return DATA
    raise FileNotFoundError('mapillary-vistas-dataset_public_v1.2.zip dosyasını İndirilenler klasörüne indir veya -Kaynak ile belirt.')

class Source:
    def __init__(self,root):
        self.root=Path(root)
        self.zip=None
        if self.root.is_file():
            self.zip=zipfile.ZipFile(root)
            self.files=[x.filename for x in self.zip.infolist() if not x.is_dir()]
        else:
            self.files=[p.relative_to(root).as_posix() for p in self.root.rglob('*') if p.is_file()]
    def get(self,name):
        return self.zip.read(name) if self.zip else (self.root/name).read_bytes()
    def close(self):
        if self.zip:self.zip.close()
    def index(self):
        cfgs=[n for n in self.files if PurePosixPath(n).name.lower() in ('config_v1.2.json','config.json','config_v1_2.json')]
        for name in cfgs:
            meta=json.loads(self.get(name))
            if len(meta.get('labels',[]))==66:
                validate_labels(meta)
                break
        else:raise ValueError('Arşivde 66 sınıflı v1.2 yapılandırması yok. v2.0 kimliklerini kullanma.')
        pools={}
        for f in self.files:
            match=re.search(r'(?:^|/)(training|validation)/(v1\.2/)?(images|labels)/([^/]+)\.(jpg|jpeg|png)$',f,re.I)
            if not match:continue
            part,ver,kind,key,ext=match.groups()
            if (kind=='labels')!=(ext.lower()=='png'):continue
            if not re.fullmatch(r'[A-Za-z0-9_-]+',key):raise ValueError(f'Beklenmedik kare adı {key}')
            pool=pools.setdefault((part,kind,bool(ver)),{})
            if key in pool:raise ValueError('Çift kayıt '+key)
            pool[key]=f
        out={}
        for part in ('training','validation'):
            imgs=pools.get((part,'images',False)) or pools.get((part,'images',True),{})
            masks=pools.get((part,'labels',True)) or pools.get((part,'labels',False),{})
            if not imgs or imgs.keys()!=masks.keys():raise ValueError(f'{part} görüntü ve v1.2 maskeleri eşleşmedi. {len(imgs)} / {len(masks)}')
            out[part]=[(i,imgs[i],masks[i]) for i in sorted(imgs)]
        if set(r[0] for r in out['training']) & set(r[0] for r in out['validation']):
            raise ValueError('Eğitim ve doğrulamada ortak kimlik var.')
        return out

def decode(rgb,mask):
    with Image.open(io.BytesIO(rgb)) as x,Image.open(io.BytesIO(mask)) as y:
        if y.mode not in ('L','P') or x.size!=y.size:raise ValueError('Maske 8 bit indeksli olmalı ve boyutu fotoğrafla eşleşmeli.')
        raw=np.asarray(y)
        if ((raw>65)&(raw!=255)).any():raise ValueError('v1.2 aralığı dışında sınıf kimliği')
        size=tuple(round(n*480/min(x.size)) for n in x.size)
        image=np.asarray(x.convert('RGB').resize(size,Image.Resampling.BILINEAR))
        target=LUT[np.asarray(y.resize(size,Image.Resampling.NEAREST))]
        return np.dstack((image,target))

def prepare(root,pilot,where=OUT,expected=(18000,2000)):
    src=Source(root)
    try:
        items=src.index()
        if tuple(map(len,items.values()))!=expected:raise ValueError('18.000 eğitim ve 2.000 doğrulama çifti bekleniyor.')
        ident=hashlib.sha256()
        ident.update(repr((SOURCE,'480-v1')).encode())
        for pairs in items.values():
            for key,im,mask in pairs:
                for f in (im,mask):
                    stat=src.zip.getinfo(f).CRC if src.zip else (src.root/f).stat().st_mtime_ns
                    ident.update(f'{f} {stat}\n'.encode())
        cache=where/'cache'/ident.hexdigest()[:20]
        print('Veri kaynağı',src.root,'·',len(items['training']),'+',len(items['validation']),flush=True)
        groups={}
        seen={}
        for part,entries in items.items():
            if pilot: entries=random.Random(42).sample(entries,min(len(entries),128 if part=='training' else 32))
            folder=cache/part
            folder.mkdir(parents=True,exist_ok=True)
            def convert(r):
                key,im,mask=r
                path=folder/(key+'.npy')
                if not path.is_file():
                    arr=decode(src.get(im),src.get(mask))
                    temp=path.with_suffix('.tmp')
                    with temp.open('wb') as h:np.save(h,arr,allow_pickle=False)
                    temp.replace(path)
                else:arr=np.load(path,allow_pickle=False)
                if arr.ndim!=3 or arr.shape[2]!=4 or min(arr.shape[:2])!=480 or arr.dtype!=np.uint8:raise ValueError(path)
                count=np.bincount(arr[...,3].ravel(),minlength=256)
                if count[9:255].any() or count[:9].sum()==0:raise ValueError(f'Maske kontrolü başarısız {path}')
                return path,hashlib.sha256(arr[:,:,:3].tobytes()).digest(),count[:9]
            paths=[]
            counts=np.zeros(9,dtype=np.int64)
            with ThreadPoolExecutor(4) as workers:
                for start in range(0,len(entries),128):
                    if shutil.disk_usage(folder).free<4*2**30:raise OSError('Diskte 4 GiB altında boş alan kaldı.')
                    for p,digest,c in workers.map(convert,entries[start:start+128]):
                        if seen.setdefault(digest,part)!=part:raise ValueError('İki bölümde aynı görüntü '+str(p))
                        paths.append(p)
                        counts+=c
                    print(part,len(paths),'/',len(entries),flush=True)
            if not pilot and part=='training' and min(counts)==0:raise ValueError('Eksik eğitim sınıfı')
            groups[part]=paths
            write(folder.parent/(part+('_pilot' if pilot else '')+'.json'),json.dumps(dict(zip(NAMES,counts.tolist())),indent=2).encode())
        return groups,ident.hexdigest()
    finally:src.close()

def preview(paths,file):
    out=Image.new('RGB',(960,4*240+54),'#152330')
    draw=ImageDraw.Draw(out)
    for i,name in enumerate(NAMES):
        x,y=(i%5)*190+8,(i//5)*25+5
        draw.rectangle((x,y,x+16,y+15),fill=tuple(COLORS[i]))
        draw.text((x+24,y),f'{i}  {name}',fill='white')
    for i,p in enumerate(paths[:4]):
        a=np.load(p,allow_pickle=False)
        h,w=a.shape[:2]
        a=a[(h-480)//2:(h-480)//2+480,(w-480)//2:(w-480)//2+480]
        x,y=a[:,:,:3],a[:,:,3]
        mask=COLORS[np.minimum(y,8)]
        mask[y==255]=0
        mix=(.55*x+.45*mask).astype(np.uint8)
        mix[(y==0)|(y==255)]=x[(y==0)|(y==255)]
        for j,rgb in enumerate((x,mask,mix)):
            out.paste(Image.fromarray(rgb).resize((240,240)),(j*320+40,54+i*240))
    out.save(file)
