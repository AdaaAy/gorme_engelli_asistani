import csv, hashlib, os, json, random, shutil, sys, zipfile, math
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from collections import defaultdict
from PIL import Image, ImageOps, ImageEnhance
import torch
import torch.nn.functional as F
from torch.utils.data import Dataset, DataLoader
import numpy as np
from tqdm.auto import tqdm

def open_package(root, work):
    work.mkdir(exist_ok=True,parents=True)
    os.chdir(work)
    src=root/'SANPO.zip'
    if not src.is_file():
        raise FileNotFoundError('Drive’ım ana dizininde SANPO.zip bulunamadı. Pilot hesabını ve dosya adını kontrol et.')
    shutil.copyfile(src,'paket.zip')
    assert hashlib.sha256(Path('paket.zip').read_bytes()).hexdigest()=='f6d7b2c8d4cd6c39e08f7e1bd367d889ef66e9bac40a5bbc9f2028fd3cf6886a', 'Orijinal SANPO.zip gerekli.'
    with zipfile.ZipFile('paket.zip') as z:
        z.extractall(work)
    sys.path.insert(0,str(work))
    # Pilot oturumundan kalmış modülleri yeniden kullanma.
    for key in ('prepare','train','pidnet','model_utils'):
        sys.modules.pop(key,None)
    from prepare import rows
    items=rows(False)
    assert len({s for k,_,s,f in items if k=='train'})==89
    assert len({s for k,_,s,f in items if k=='val'})==23
    print('Paket doğrulandı · 89 eğitim ve 23 doğrulama oturumu')
    return items

def stem(r):
    k,_,s,f=r
    return Path('data')/k/(s+'_'+f)

def atomic_bytes(path,data):
    tmp=path.with_suffix(path.suffix+'.part')
    tmp.write_bytes(data)
    tmp.replace(path)

def restore_chunk(archive, files):
    if not archive.is_file(): return False
    shutil.copyfile(archive,'okuma.zip')
    try:
        with zipfile.ZipFile('okuma.zip') as z:
            if sorted(z.namelist())!=sorted(files):return False
            for rel in files:
                atomic_bytes(Path(rel),z.read(rel))
        return True
    except (zipfile.BadZipFile,EOFError):
        return False

def ensure_data(items,cache,threads=6,chunk=180):
    from prepare import pair
    cache.mkdir(exist_ok=True,parents=True)
    todo=[r for r in items if r[1]=='0']
    count=0
    for part in ('train','val'):
        (Path('data')/part).mkdir(parents=True,exist_ok=True)
    with ThreadPoolExecutor(threads) as pool, tqdm(total=len(todo),desc='Ana veri · indirilen veya Drive’dan açılan') as progress:
        for i in range(0,len(todo),chunk):
            block=todo[i:i+chunk]
            files=[stem(r).with_suffix(ext).as_posix() for r in block for ext in ('.jpg','.png')]
            tag=hashlib.sha256('\n'.join(files).encode()).hexdigest()[:16]
            dest=cache/f'{i:05}-{tag}.zip'
            if restore_chunk(dest,files):
                count+=1
                progress.update(len(block))
                continue
            def download(r):
                try: pair(r)
                except Exception as exc:
                    raise RuntimeError(f'{stem(r)} alınamadı. Bağlantıyı kontrol edip bu hücreyi tekrar çalıştır.') from exc
            for _ in pool.map(download,block):
                progress.update()
            with zipfile.ZipFile('yeni.zip','w',compression=zipfile.ZIP_STORED) as z:
                for rel in files:z.write(rel,rel)
            atomic_bytes(dest,Path('yeni.zip').read_bytes())
    print(f'{count} arşiv Drive’dan geri açıldı. Toplam {len(items)} çift hazır.')

def read_pair(p):
    with Image.open(p.with_suffix('.jpg')) as a, Image.open(p.with_suffix('.png')) as b:
        assert a.size==b.size and a.mode=='RGB' and b.mode=='L', str(p)
        return a.copy(),b.copy()

def audit_data(items,cache):
    # Küçük görüntüler arasında en yakın eşleşmeyi tara. Coğrafi ayrım garantisi vermez.
    totals=np.zeros((2,8),dtype=np.int64)
    frames=np.zeros_like(totals)
    seen,thumb,paths={},[[],[]],[[],[]]
    for row in tqdm(items,desc='Maske, boyut ve kopya kontrolü'):
        p=stem(row)
        x,y=read_pair(p)
        assert max(x.size)==512, str(p)
        idx=int(row[0]=='val')
        h=hashlib.sha256(x.tobytes()).digest()
        if h in seen and seen[h]!=idx:raise ValueError(f'İki grupta aynı görüntü bulundu. {p}')
        seen[h]=idx
        hist=np.array(y.histogram())
        assert not hist[8:255].any() and hist[:8].sum()>0,str(p)
        totals[idx]+=hist[:8]
        frames[idx]+=hist[:8]>0
        thumb[idx].append(np.asarray(x.convert('L').resize((24,14),Image.Resampling.BOX)).ravel())
        paths[idx].append(p)
    a,b=[torch.tensor(np.stack(t),dtype=torch.float32) for t in thumb]
    pairs=[]
    for j in range(0,len(b),128):
        dist,ii=torch.cdist(b[j:j+128],a).min(1)
        pairs.extend((float(d)/math.sqrt(a.size(1)),str(paths[0][k]),str(paths[1][j+t])) for t,(d,k) in enumerate(zip(dist.tolist(),ii.tolist())))
    pairs.sort()
    atomic_bytes(cache/'en_yakin.json',json.dumps(pairs[:30],indent=2).encode())
    if pairs[0][0]<3:
        print('UYARI · Birbirine çok benzeyen kareler var. Eğitimden önce ilk eşleşmeleri incele.')
    assert totals[0].min()>0,'Eğitimde eksik sınıf var.'
    return totals,frames,pairs

def class_weights(train_counts):
    # Medyan frekansa göre karekök ve sınırlama. Doğrulama pikseli kullanılmaz.
    n=np.asarray(train_counts,dtype=float)
    w=np.clip(np.sqrt(np.median(n)/n),0.5,3.)
    return torch.tensor(w,dtype=torch.float32)

