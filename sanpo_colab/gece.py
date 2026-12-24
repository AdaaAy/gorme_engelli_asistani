"""SANPO local queue. Run with gece.ps1. Checkpoints and logs live in reports/gece."""
import os,sys,ctypes,time,traceback,math,json,hashlib,shutil,msvcrt
from pathlib import Path
BASE=Path(__file__).resolve().parent
os.chdir(BASE)
TOOLS=BASE.parent/'.tools'
sys.path.insert(0,str(TOOLS/'sem_bridge'))
sys.path.append(str(TOOLS/'sem_env/Lib/site-packages'))
os.environ['YOLO_CONFIG_DIR']=str(TOOLS)
from gece_veri import load_pairs,missing,fetch_all,stopped,OUT
from v2_data import atomic_bytes,stem,read_pair,class_weights
from train import names,save,model as pid_model
from pp_tiny import PPTiny
from sem_models import prepare_arch
import torch,numpy as np,pandas as pd
import torch.nn.functional as F
import fast_pair as fp
from PIL import ImageOps,Image
from tqdm import tqdm
SMOKE='--test' in sys.argv
ROOT=OUT/('kontrol' if SMOKE else 'sanpo_v1')
ROOT.mkdir(exist_ok=True,parents=True)
torch.set_num_threads(4)
torch.backends.cudnn.benchmark=False
# batch, max epochs, patience, body/head LR, reference checkpoint and SHA-256
PLAN={
'YOLO26n-sem':(64,30,5,1e-4,1e-3,'yolo07.pt','a879815a9b349b1e9305e81ac8a3dc9a2f789fd1fdc7cdd57714c9e7f51adb46'),
'SwiftNet-R18':(16,10,4,1e-5,4e-5,'swift10.pt','5bc6081ca88c89aa5f424aaa77ce4ee13a25d1760add0f0b95df1b69e134da16'),
'PIDNet-S':(8,6,3,1e-5,5e-5,'pid05.pt','8229df730802f2dea0e6e90be054c1bfc83713c16cce8baaa3137a28ee2f1e48'),
'PP-MobileSeg-Tiny':(8,7,3,2e-5,1e-4,'pp03.pt','8042aca401e1f794b8607fd723c413f6e20ba7ea56b21a483afb65544e3f6a8a')}
MANIFEST='ae03a3e4dcbfdbe0b9e076434eb58a4db5348f03cf384ff10609057f13be346f'
def status(s):
    line=time.strftime('%Y-%m-%d %H:%M:%S')+'   '+s
    print(line,flush=True)
    atomic_bytes(ROOT/'durum.txt',(line+'\n').encode('utf-8-sig'))
def guard():
    if stopped():raise KeyboardInterrupt
    power=(ctypes.c_ubyte*12)()
    while ctypes.windll.kernel32.GetSystemPowerStatus(ctypes.byref(power)) and power[0]==0:
        status('Pil kullanılıyor. Adaptör bağlanınca devam edilecek.')
        if stopped():raise KeyboardInterrupt
        time.sleep(20)
def measure(cm):
    cm=cm.double()
    gt,pred,tp=cm.sum(1),cm.sum(0),cm.diag()
    iou=tp/(gt+pred-tp)
    return dict(mIoU=float(iou.nanmean()),road_to_sidewalk=float(cm[1,2]/gt[1]),
                sidewalk_precision=float(tp[2]/pred[2]),sidewalk_recall=float(tp[2]/gt[2]),
                road_to_crosswalk=float(cm[1,4]/gt[1]),crosswalk_to_sidewalk=float(cm[4,2]/gt[4]),
                stairs_to_sidewalk=float(cm[7,2]/gt[7]),trail_to_sidewalk=float(cm[5,2]/gt[5]),**dict(zip(names,iou.tolist())))
fp.measure,fp.torch,fp.np,fp.F,fp.tqdm=measure,torch,np,F,tqdm
def load_data(items):
    groups=[[r for r in items if r[0]==k] for k in ('train','val','stress')]
    assert list(map(len,groups))==[7114,1870,419]
    assert len(set(r[2] for r in items))==116
    assert hashlib.sha256('\n'.join(stem(r).as_posix() for row in groups[:2] for r in row).encode()).hexdigest()==MANIFEST
    if SMOKE:
        train,val=[[r for r in g if r[1]=='1'] for g in groups[:2]]
        groups=[train[::5][:128],val[:12],val[12:20]]
    counts=np.zeros(8,dtype=np.int64)
    buffers=[]
    seen={}
    for n,part in enumerate(groups):
        status('Belleğe alınıyor · '+part[0][0]+' · '+str(len(part)))
        buf=torch.empty((len(part),288,512,4),dtype=torch.uint8)
        arr=buf.numpy()
        for i,r in enumerate(part):
            if i%500==0:guard()
            x,y=read_pair(stem(r))
            sig=hashlib.sha256(x.tobytes()).digest()
            assert seen.setdefault(sig,n)==n,('Aynı resim iki bölümde',r)
            h=np.array(y.histogram())
            assert max(x.size)==512 and not h[8:255].any() and h[:8].sum()>0,r
            if n==0:counts+=h[:8]
            if x.size!=(512,288):
                x=ImageOps.pad(x,(512,288),method=Image.Resampling.BILINEAR,color=(114,114,114))
                y=ImageOps.pad(y,(512,288),method=Image.Resampling.NEAREST,color=255)
            arr[i,:,:,:3]=x
            arr[i,:,:,3]=y
        buffers.append(buf)
    assert counts.min()>0
    fp.TR,fp.VA,fp.STRESS=buffers
    fp.W=class_weights(counts).cuda()
    fp.MEAN=torch.tensor([.485,.456,.406],device='cuda')[None,:,None,None]
    fp.STD=torch.tensor([.229,.224,.225],device='cuda')[None,:,None,None]
    fp.LABELS=torch.arange(8,device='cuda')
    return fp.W.cpu().tolist()

def reference(arch):
    fname,sha=PLAN[arch][-2:]
    p=TOOLS/'sanpo_mobile'/fname
    assert hashlib.sha256(p.read_bytes()).hexdigest()==sha,p
    ref=torch.load(p,weights_only=True,map_location='cpu')
    assert ref['config']['manifest']==MANIFEST and ref['config']['classes']==names
    assert ref['config']['size']==[512,288]
    return ref

def build(arch):
    if arch=='PIDNet-S':
        m=pid_model()
        head=m.final_layer.conv2
    elif arch=='PP-MobileSeg-Tiny':
        m=PPTiny()
        head=m.decode_head.conv_seg
    else:
        m=prepare_arch(arch,TOOLS/'swift')()
        head=m.head8
    return m,head

def write_json(p,d):
    atomic_bytes(p,json.dumps(d,ensure_ascii=False,indent=2,allow_nan=False).encode())

def choose(rows):
    peak=max(rows,key=lambda r:r['mIoU'])
    close=[r for r in rows if r['mIoU']>=peak['mIoU']-.01 and math.isfinite(r['road_to_sidewalk'])]
    cand=min(close,key=lambda r:(r['road_to_sidewalk'],-r['mIoU'])) if close else peak
    return dict(best=peak['epoch'],candidate=cand['epoch'])

def report(folder,hist):
    atomic_bytes(folder/'metrics.csv',pd.DataFrame(hist).to_csv(index=False).encode('utf-8-sig'))
    refs=choose(hist)
    write_json(folder/'selection.json',refs)
    return refs

def run(arch,weights,override=None):
    fp.clear()
    b,epochs,patience,body,high,file,sha=PLAN[arch]
    if SMOKE:epochs=1
    folder=ROOT/arch
    folder.mkdir(exist_ok=True)
    last=folder/'last.pt'
    ck=torch.load(last,map_location='cpu',weights_only=True) if last.exists() else None
    if ck:b=ck['config']['batch']
    elif override:b=override
    micro=override or b
    ref=reference(arch)
    if not SMOKE:assert np.allclose(weights,ref['config']['weights'],rtol=1e-5),weights
    tune=arch!='YOLO26n-sem'
    cfg=dict(version='gece_v1',architecture=arch,classes=names,manifest='SMOKE' if SMOKE else MANIFEST,
             size=[512,288],seed=42,batch=b,epochs=epochs,patience=patience,rates=[body,high],
             weights=weights,initial=file if tune else 'yolo26n-sem.pt',reference_sha=sha,
             weight_decay=.01,dice=.4,amp=True)
    torch.manual_seed(42)
    m,head=build(arch)
    if ck:
        assert ck['config']==cfg
        m.load_state_dict(ck['model'])
    elif tune:m.load_state_dict(ref['model'])
    write_json(folder/'config.json',cfg)
    m.to('cuda',memory_format=torch.channels_last)
    ids={id(p) for p in head.parameters()}
    opt=torch.optim.AdamW([dict(params=[p for p in m.parameters() if id(p) not in ids],lr=body),
                           dict(params=head.parameters(),lr=high)],weight_decay=.01,fused=True)
    sc=torch.amp.GradScaler('cuda',init_scale=256.)
    hist=[]
    if ck:
        opt.load_state_dict(ck['optimizer'])
        sc.load_state_dict(ck['scaler'])
        hist=ck['history']
        del ck
        report(folder,hist)
    if not hist and not SMOKE:
        if not tune:m.load_state_dict(ref['model'])
        status(f'{arch} · eski kayıt doğrulanıyor · {file}')
        baseline,cm=fp.assess(m,fp.VA,micro)
        atomic_bytes(folder/'referans.csv',pd.DataFrame([baseline]).to_csv(index=False).encode('utf-8-sig'))
        assert abs(baseline['mIoU']-ref['metrics']['mIoU'])<.005,(baseline['mIoU'],ref['metrics']['mIoU'])
        if not tune:
            torch.manual_seed(42)
            original,_=build(arch)
            m.load_state_dict(original.state_dict())
            del original
    del ref
    steps=math.ceil(len(fp.TR)/micro)
    total=steps*epochs
    warm=min(steps,50 if tune else 300)
    status(f'{arch} · batch {micro} · tamamlanan {len(hist)}/{epochs}')
    for e in range(len(hist),epochs):
        if hist and len(hist)-choose(hist)['best']>=patience:break
        guard()
        if shutil.disk_usage(ROOT).free<3*2**30:raise OSError('Disk alanı azalıyor')
        torch.manual_seed(42+e)
        m.train()
        started=time.monotonic()
        running=torch.zeros((),device='cuda')
        before=head.weight.detach().clone()
        for j,idx in enumerate(torch.randperm(len(fp.TR)).split(micro)):
            if j%20==0:guard()
            step=e*steps+j
            f=.1+.9*((step+1)/warm if step<warm else (1-(step-warm)/max(1,total-warm-1))**.9)
            for group,rate in zip(opt.param_groups,[body,high]):group['lr']=f*rate
            running+=fp.update(m,opt,sc,idx)*len(idx)
            if j==0 or (j+1)%80==0 or j==steps-1:
                loss=running.item()/min(len(fp.TR),(j+1)*micro)
                if not math.isfinite(loss) or sc.get_scale()<1e-6:raise FloatingPointError('Kayıp veya ölçek geçersiz')
                status(f'{arch} · tur {e+1}/{epochs} · {j+1}/{steps} · kayıp {loss:.4f}')
            if SMOKE and j>=1:break
        assert not torch.equal(before,head.weight),'Ağırlık güncellenmedi'
        elapsed=time.monotonic()-started
        stats,cm=fp.assess(m,fp.VA,micro)
        assert math.isfinite(stats['mIoU'])
        row=dict(epoch=e+1,batch=micro,loss=loss,lr=opt.param_groups[0]['lr'],seconds=elapsed,**stats)
        hist.append(row)
        save(dict(config=cfg,model=m.state_dict(),metrics=row,confusion=cm),folder/f'epoch_{e+1:02}.pt')
        save(dict(config=cfg,model=m.state_dict(),optimizer=opt.state_dict(),scaler=sc.state_dict(),history=hist),last)
        report(folder,hist)
        status(f"{arch} · tur {e+1} kaydedildi · mIoU {row['mIoU']:.2%} · yol → kaldırım {row['road_to_sidewalk']:.2%}")
    refs=report(folder,hist)
    records=[]
    for e in sorted(set(refs.values())):
        snapshot=torch.load(folder/f'epoch_{e:02}.pt',map_location='cpu',weights_only=True)
        m.load_state_dict(snapshot['model'])
        stats,cm=fp.assess(m,fp.STRESS,micro)
        records.append(dict(epoch=e,**stats))
        pd.DataFrame(cm,index=names,columns=names).to_csv(folder/f'stres_{e}_matris.csv',encoding='utf-8-sig')
    atomic_bytes(folder/'stres.csv',pd.DataFrame(records).to_csv(index=False).encode('utf-8-sig'))
    status(f'{arch} bitti · {refs}')
    return refs


def main():
    lock=open(ROOT/'queue.lock','a+b')
    msvcrt.locking(lock.fileno(),msvcrt.LK_NBLCK,1)
    guard()
    write_json(ROOT/'process.json',dict(pid=os.getpid(),started=time.ctime()))
    status('Başlangıç · '+torch.cuda.get_device_name(0))
    items=load_pairs()
    if not SMOKE:
        prev=-1
        while True:
            guard()
            count=sum(missing(r) for r in items)
            if not count:break
            if count!=prev:status(f'Veri hazırlanıyor · {len(items)-count}/{len(items)}')
            prev=count
            try:fetch_all()
            except OSError as exc:
                if exc.errno not in (13,11,36):raise
            time.sleep(12)
    weights=load_data(items)
    errors=[]
    results={}
    for arch in PLAN:
        try:
            guard()
            fallback=False
            try:refs=run(arch,weights)
            except torch.cuda.OutOfMemoryError:
                fallback=True
            if fallback:
                fp.clear()
                status(arch+' · daha küçük batch deneniyor')
                refs=run(arch,weights,PLAN[arch][0]//2)
            results[arch]=refs
            write_json(ROOT/'sonuclar.json',results)
        except Exception as ex:
            traceback.print_exc()
            errors.append(arch+' '+str(ex))
            status('Hata · '+errors[-1])
            write_json(ROOT/'hatalar.json',errors)
    status(f'Bitti · {len(results)}/4 tamamlandı · {len(errors)} hata')
    if errors:sys.exit(1)

if __name__=='__main__':
    try:main()
    except KeyboardInterrupt:status('Durduruldu. Son tamamlanan tur korundu.')
    except Exception as exc:
        status('Kuyruk hatası · '+str(exc))
        raise
