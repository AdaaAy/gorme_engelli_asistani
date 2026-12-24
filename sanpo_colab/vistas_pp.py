"""Local PP-MobileSeg-Tiny experiment. Separate pilot and resumable 50-epoch schedule."""
import argparse,csv,io,time,math,json,random
import numpy as np
import torch
import torch.nn.functional as F
from torch.utils.data import DataLoader,Dataset
from PIL import Image,ImageEnhance
from vistas_data import BASE,OUT,NAMES,SOURCE,write,discover,prepare,preview
from pp_tiny import pretrained_pp,PP_SHA

MEAN=(.4217,.4606,.4720)
STD=(.2646,.2754,.3035)
BATCH=4

class Crops(Dataset):
    def __init__(self,paths,epoch=0):
        self.paths=paths
        self.epoch=epoch
    def __len__(self):return len(self.paths)
    def __getitem__(self,i):
        a=np.load(self.paths[i],allow_pickle=False)
        h,w=a.shape[:2]
        if self.epoch:
            rng=random.Random(42+100000*self.epoch+i)
            t,l=rng.randint(0,h-480),rng.randint(0,w-480)
        else:t,l=(h-480)//2,(w-480)//2
        a=a[t:t+480,l:l+480]
        if self.epoch and rng.random()<.5:a=a[:,::-1]
        x,y=a[:,:,:3],a[:,:,3]
        if self.epoch:
            im=Image.fromarray(x)
            for op in (ImageEnhance.Brightness,ImageEnhance.Contrast,ImageEnhance.Color):
                im=op(im).enhance(rng.uniform(.5,1.5))
            x=np.asarray(im)
        return torch.from_numpy(x.copy()),torch.from_numpy(y.copy())

def lr(step,total):
    if step<1500:return 1e-6+(.0006-1e-6)*step/1499
    return .0006*max(0.,(total-step)/(total-1500))

def lovasz(z,y):
    # Batch Lovasz-Softmax. Ignore void. Only average classes present in ground truth.
    scores=z.float().softmax(1).permute(0,2,3,1).reshape(-1,9)
    labels=y.flatten()
    valid=labels!=255
    losses=[]
    counts=[]
    for c in range(9):
        indicator=(labels==c).float()
        count=indicator.sum()
        errors=(indicator-scores[:,c]).abs().masked_fill(~valid,-1)
        errors,idx=errors.sort(descending=True)
        pos=indicator[idx]
        intersection=count-pos.cumsum(0)
        union=count+(1-pos).cumsum(0)
        jaccard=1-intersection/union.clamp_min(1)
        grad=torch.diff(jaccard,prepend=jaccard.new_zeros(1))
        losses.append(torch.dot(errors.clamp_min(0),grad))
        counts.append(count)
    keep=torch.stack(counts)>0
    return (torch.stack(losses)*keep).sum()/keep.sum().clamp_min(1)

def build():
    return pretrained_pp(BASE/'sanpo_colab'/'pp_tiny_ade20k.pdparams',classes=9)

def loader(paths,workers,epoch=0):
    return DataLoader(Crops(paths,epoch),batch_size=BATCH,shuffle=bool(epoch),
                      generator=torch.Generator().manual_seed(epoch+42),
                      num_workers=workers,pin_memory=True)
def tensors(x,y):
    x=x.to('cuda',non_blocking=True).float()/255
    return ((x-x.new_tensor(MEAN))/x.new_tensor(STD)).permute(0,3,1,2),y.to('cuda',non_blocking=True).long()

def forward(m,x):
    z=m(x)
    return F.interpolate(z.float(),size=(480,480),mode='bilinear',align_corners=False)

@torch.inference_mode()
def evaluate(m,paths,workers):
    m.eval()
    cm=np.zeros(81,dtype=np.int64)
    for x,y in loader(paths,workers):
        x,y=tensors(x,y)
        z=forward(m,x)
        if not z.isfinite().all():raise FloatingPointError('Doğrulama çıktısı geçersiz.')
        ids=(9*y+z.argmax(1)).cpu().numpy()
        cm+=np.bincount(ids.ravel(),minlength=81)[:81]
    cm=cm.reshape(9,9)
    gt,pr,tp=cm.sum(1),cm.sum(0),cm.diagonal()
    ratio=lambda a,b:float(a/b) if b else None
    iou=[ratio(t,a+b-t) for t,a,b in zip(tp,gt,pr)]
    present=[v for v in iou[1:] if v is not None]
    if not present:raise ValueError('Doğrulamada yüzey sınıfı yok.')
    return dict(surface_mIoU=sum(present)/len(present),classes_present=len(present),
                road_to_sidewalk=ratio(cm[2,5],gt[2]),sidewalk_precision=ratio(tp[5],pr[5]),
                sidewalk_recall=ratio(tp[5],gt[5]),**dict(zip(NAMES,iou))),cm.tolist()

def atomic_save(path,obj):
    tmp=path.with_suffix('.part')
    torch.save(obj,tmp)
    tmp.replace(path)

def reports(folder,history):
    b=io.StringIO()
    wr=csv.DictWriter(b,fieldnames=history[0].keys())
    wr.writeheader()
    wr.writerows(history)
    write(folder/'metrics.csv',b.getvalue().encode('utf-8-sig'))
    best=max(history,key=lambda r:r['surface_mIoU'])
    write(folder/'best.json',json.dumps(best,indent=2,allow_nan=False).encode())
    return best

def fit(paths,signature,folder,until,workers,pilot=False):
    if not torch.cuda.is_available():raise RuntimeError('CUDA bulunamadı')
    tr,va=paths['training'],paths['validation']
    steps=math.ceil(len(tr)/BATCH)
    if len(tr)%4 or not 1<=until<=50:raise ValueError('Tur sayısı veya batch hatası.')
    total=225000
    config=dict(version=1,arch='PP-MobileSeg-Tiny',init=PP_SHA,classes=NAMES,remap=SOURCE,
                seed=42,mean=MEAN,std=STD,sha=signature,pilot=pilot,batch=4,size=480,
                steps=steps,total=total,loss='batch lovasz present',weight_decay=.01,
                lr=[1e-6,.0006,1500],validation='center',ignore=255)
    folder.mkdir(parents=True,exist_ok=True)
    meta=folder/'config.json'
    raw=json.dumps(config,ensure_ascii=False,indent=2).encode()
    if meta.exists() and meta.read_bytes()!=raw:raise ValueError('Deney yapılandırması farklı. Eski kayıt korunuyor.')
    write(meta,raw)
    torch.set_num_threads(4)
    torch.manual_seed(42)
    net=build().to('cuda',memory_format=torch.channels_last)
    opt=torch.optim.AdamW(net.parameters(),lr=1e-6,weight_decay=.01,fused=True)
    scaler=torch.amp.GradScaler('cuda',init_scale=256)
    history=[]
    last=folder/'last.pt'
    if last.exists():
        ck=torch.load(last,weights_only=True,map_location='cpu')
        if ck['config']!=config:raise ValueError('Kayıt deneye ait değil.')
        net.load_state_dict(ck['model'])
        opt.load_state_dict(ck['optimizer'])
        scaler.load_state_dict(ck['scaler'])
        history=ck['history']
        reports(folder,history)
        print('Son tamamlanan tur',len(history),flush=True)
        del ck
    for e in range(len(history)+1,until+1):
        torch.manual_seed(42+e)
        net.train()
        start=time.monotonic()
        running=torch.zeros((),device='cuda')
        before=net.decode_head.conv_seg.weight.detach().clone()
        for j,(x,y) in enumerate(loader(tr,workers,e)):
            if (folder/'DUR').exists():return history
            x,y=tensors(x,y)
            rate=lr((e-1)*steps+j,total)
            opt.param_groups[0]['lr']=rate
            opt.zero_grad(set_to_none=True)
            with torch.autocast('cuda',dtype=torch.float16):
                z=net(x)
            z=F.interpolate(z.float(),size=(480,480),mode='bilinear',align_corners=False)
            loss=lovasz(z,y)
            scaler.scale(loss).backward()
            scaler.step(opt)
            scaler.update()
            running+=loss.detach()
            if j==0 or (j+1)%100==0 or j+1==steps:
                value=running.item()/(j+1)
                if not math.isfinite(value) or scaler.get_scale()<1e-6:raise FloatingPointError('Kayıp veya ölçek geçersiz.')
                status=f'Tur {e}/{until} · {j+1}/{steps} · kayıp {value:.5f} · LR {rate:.7f}'
                print(status,flush=True)
                write(folder/'durum.txt',status.encode('utf-8-sig'))
        if torch.equal(before,net.decode_head.conv_seg.weight):raise RuntimeError('Model güncellenemedi')
        seconds=time.monotonic()-start
        scores,cm=evaluate(net,va,workers)
        row=dict(epoch=e,loss=value,lr=rate,train_sec=round(seconds,2),total_sec=round(time.monotonic()-start,2),**scores)
        history.append(row)
        entry=dict(config=config,metrics=row,model=net.state_dict(),confusion=cm)
        atomic_save(folder/f'epoch_{e:02d}.pt',entry)
        atomic_save(last,dict(**entry,optimizer=opt.state_dict(),scaler=scaler.state_dict(),history=history))
        best=reports(folder,history)
        status=f"Tur {e} kaydedildi · yüzey mIoU {scores['surface_mIoU']:.2%} · en iyi tur {best['epoch']} · {row['total_sec']} sn"
        print(status,flush=True)
        write(folder/'durum.txt',status.encode('utf-8-sig'))
    return history

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('mode',choices=['check','pilot','train'])
    parser.add_argument('--source')
    parser.add_argument('--until',type=int,default=3)
    parser.add_argument('--workers',type=int,default=2)
    a=parser.parse_args()
    small=a.mode!='train'
    folder=OUT/('pilot' if small else 'mobilio_v1')
    folder.mkdir(exist_ok=True,parents=True)
    import msvcrt
    lock=open(OUT/'training.lock','a+b')
    msvcrt.locking(lock.fileno(),msvcrt.LK_NBLCK,1)
    paths,signature=prepare(discover(a.source),small)
    preview(paths['validation'],folder/'kontrol.png')
    if a.mode!='check':
        fit(paths,signature,folder,1 if small else a.until,a.workers,small)

if __name__=='__main__':main()
