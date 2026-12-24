"""Yerel SANPO önbelleği. Mevcut çiftleri koru, eksikleri tamamla."""
import os, csv, time, json, threading
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor,as_completed
os.chdir(Path(__file__).resolve().parent)
from prepare import rows,pair
from v2_data import stem,atomic_bytes
OUT=Path('../reports/gece')
OUT.mkdir(parents=True,exist_ok=True)
def load_pairs():
    with open('frames.csv') as f: stress=[r for r in csv.reader(f) if r[0]=='stress']
    assert len(stress)==419 and len({r[2] for r in stress})==4
    return rows(False)+stress
def missing(r):
    return any(not stem(r).with_suffix(ext).exists() for ext in ('.jpg','.png'))
def stopped():return (OUT/'DUR').exists()
def fetch_all():
    import msvcrt
    lock=open(OUT/'veri.lock','a+b')
    msvcrt.locking(lock.fileno(),msvcrt.LK_NBLCK,1)
    items=load_pairs()
    for part in ('train','val','stress'):Path('data',part).mkdir(exist_ok=True,parents=True)
    start=time.monotonic()
    for attempt in range(5):
        todo=[r for r in items if missing(r)]
        print(time.ctime(),len(items)-len(todo),'hazır,',len(todo),'eksik',flush=True)
        if not todo:return
        def get(r):
            if not stopped():pair(r)
        with ThreadPoolExecutor(max_workers=10) as pool:
            futures={pool.submit(get,r):r for r in todo}
            err=0
            for i,f in enumerate(as_completed(futures),1):
                if stopped():return
                try:f.result()
                except Exception as ex:
                    err+=1
                    print('Hata',futures[f],ex)
                if i%50==0 or i==len(todo) or i==10:
                    n=len(items)-len(todo)+i-err
                    print(time.strftime('%H:%M:%S'),n,'/',len(items),'· hata',err,flush=True)
                    atomic_bytes(OUT/'veri.txt',f'{time.ctime()}  {n}/{len(items)}'.encode())
        if not err:return
        time.sleep(15)
    raise RuntimeError('Eksik veriler var. Yeniden çalıştır.')
if __name__=='__main__':fetch_all()
