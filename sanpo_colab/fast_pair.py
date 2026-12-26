import gc,time
import torch
from train import save,logits,names

def clear():
    gc.collect()
    torch.cuda.empty_cache()

def pack(ds,dev):
    buf=torch.empty((len(ds),288,512,4),dtype=torch.uint8,device=dev)
    for i in tqdm(range(0,len(ds),64),desc='Belleğe alınıyor'):
        block=np.empty((min(64,len(ds)-i),288,512,4),dtype=np.uint8)
        for k in range(len(block)):
            x,y=ds.raw(i+k)
            block[k,:,:,:3]=x
            block[k,:,:,3]=y
        buf[i:i+len(block)].copy_(torch.from_numpy(block))
    return buf

def batch_xy(buf,ids,aug=False):
    data=buf.index_select(0,ids).to('cuda',non_blocking=True)
    x=data[...,:3].permute(0,3,1,2).float().mul_(1/255)
    y=data[...,3].long()
    if aug:
        n=len(x)
        r=torch.rand(7,n,device='cuda')
        s=1-.2*r[0]*(r[1]<.6)
        mat=torch.zeros(n,2,3,device='cuda')
        mat[:,0,0]=s*torch.where(r[2]<.5,1.,-1.)
        mat[:,1,1]=s
        mat[:,:,2]=(2*r[3:5].T-1)*(1-s[:,None])
        grid=F.affine_grid(mat,x.shape,align_corners=False)
        cropped=F.grid_sample(y[:,None].float(),grid,mode='nearest',padding_mode='border',align_corners=False)[:,0].long()
        good=cropped.amin((1,2))!=255
        y=torch.where(good[:,None,None],cropped,y)
        x=torch.where(good[:,None,None,None],F.grid_sample(x,grid,padding_mode='border',align_corners=False),x)
        x=(x*(.85+.3*r[5,:,None,None,None])).clamp_(0,1)
        avg=x.mean((1,2,3),keepdim=True)
        x=((x-avg)*(.85+.3*r[6,:,None,None,None])+avg).clamp_(0,1)
    return ((x-MEAN)/STD).contiguous(memory_format=torch.channels_last),y

def fast_loss(z,y):
    z=F.interpolate(z.float(),size=y.shape[-2:],mode='bilinear',align_corners=False)
    z=z.permute(0,2,3,1).contiguous()
    ce=F.cross_entropy(z.view(-1,8),y.reshape(-1),weight=W,ignore_index=255)
    p=z.softmax(-1)
    target=(y[...,None]==LABELS).float()
    dims=(0,1,2)
    support=target.sum(dims)
    dice=(2*(p*target).sum(dims)+1)/((p*y.ne(255)[...,None]).sum(dims)+support+1)
    keep=(support>0)&(LABELS>0)
    return ce+.4*((1-dice)*keep).sum()/keep.sum().clamp_min(1)

def fresh(factory):
    torch.manual_seed(42)
    m=factory().to('cuda',memory_format=torch.channels_last).train()
    head={id(p) for p in m.head8.parameters()}
    opt=torch.optim.AdamW([{'params':[p for p in m.parameters() if id(p) not in head],'lr':.0001},
                            {'params':m.head8.parameters(),'lr':.001}],weight_decay=.01,fused=True)
    return m,opt,torch.amp.GradScaler('cuda',init_scale=512.)

def update(m,opt,sc,ids):
    opt.zero_grad(set_to_none=True)
    x,y=batch_xy(TR,ids,True)
    with torch.autocast('cuda',dtype=torch.float16):
        z=m(x)
    loss=fast_loss(z,y)
    sc.scale(loss).backward()
    sc.unscale_(opt)
    torch.nn.utils.clip_grad_norm_(m.parameters(),5.)
    sc.step(opt)
    sc.update()
    return loss.detach()

def probe(factory,b):
    m,opt,sc=fresh(factory)
    before=m.head8.weight.detach().clone()
    ids=torch.randperm(len(TR),device=TR.device)[:b]
    for _ in range(3):update(m,opt,sc,ids)
    torch.cuda.synchronize()
    t=time.perf_counter()
    losses=[update(m,opt,sc,ids) for _ in range(6)]
    torch.cuda.synchronize()
    rate=6*b/(time.perf_counter()-t)
    if not torch.stack(losses).isfinite().all() or torch.equal(before,m.head8.weight):
        raise FloatingPointError('Deneme güncellemesi başarısız.')
    return rate,torch.cuda.max_memory_allocated()

def tune(factory,arch):
    scores=[]
    for b in BATCHES:
        if b>len(TR):break
        clear()
        free,_=torch.cuda.mem_get_info()
        base=torch.cuda.memory_allocated()
        torch.cuda.reset_peak_memory_stats()
        try:
            speed,peak=probe(factory,b)
        except torch.cuda.OutOfMemoryError:
            print('Bellek sınırı · batch',b)
            break
        print(f'{arch} · batch {b} · {speed:.1f} kare/sn · tepe {peak/2**30:.2f} GiB')
        if peak-base>free*.90 and scores:break
        scores.append((speed,b))
        if peak-base>free*.55:break
    clear()
    if not scores:raise RuntimeError('GPU belleği yetmedi. Diğer çalışmaları kapat ve yeni oturumda tekrar dene.')
    b=max(scores)[1]
    print(arch,'· seçilen batch',b,'· deneme ağırlıkları bırakıldı')
    return b

@torch.inference_mode()
def assess(m,data,b):
    m.eval()
    full=np.zeros(64,dtype=np.int64)
    roi=full.copy()
    valid=torch.tensor(True,device='cuda')
    for ids in torch.arange(len(data),device=data.device).split(min(b,16)):
        x,y=batch_xy(data,ids)
        z=logits(m,x)
        valid.logical_and_(torch.isfinite(z).all())
        ids=(8*y+z.argmax(1)).to(torch.uint8).cpu().numpy()
        # 255*8 + sınıf, uint8 dönüşümünde 248–255 olur ve sayılmaz.
        full+=np.bincount(ids.ravel(),minlength=64)[:64]
        roi+=np.bincount(ids[:,144:,128:384].ravel(),minlength=64)[:64]
    if not valid.item():raise FloatingPointError('Doğrulamada geçersiz çıktı.')
    cm=torch.from_numpy(full.reshape(8,8))
    stats=measure(cm)
    stats['roi_road_to_sidewalk']=measure(torch.from_numpy(roi.reshape(8,8)))['road_to_sidewalk']
    return stats,cm.tolist()

def fit_fast(arch,stop_after=None):
    import pandas as pd
    out=OUT/arch
    out.mkdir(parents=True,exist_ok=True)
    last=out/'last.pt'
    factory=prepare_arch(arch,MODEL_CACHE)
    meta=out/'config.json'
    b=json.loads(meta.read_text())['batch'] if meta.exists() else tune(factory,arch)
    cfg=dict(version='fast1',architecture=arch,manifest=MANIFEST,classes=names,size=list(SIZE),
             weights=weights.tolist(),batch=b,epochs=EPOCHS,patience=3,seed=42,pretrain=WEIGHTS[arch][2],
             rates=[.0001,.001],amp=True,dice=.4,weight_decay=.01)
    if meta.exists():assert json.loads(meta.read_text())==cfg,'Ayarlar değişti. Farklı çıktı klasörü kullan.'
    else:atomic_bytes(meta,json.dumps(cfg,ensure_ascii=False,indent=2).encode())
    m,opt,sc=fresh(factory)
    history=[]
    if last.exists():
        ck=torch.load(last,map_location='cpu',weights_only=True)
        assert ck['config']==cfg
        m.load_state_dict(ck['model'])
        opt.load_state_dict(ck['optimizer'])
        sc.load_state_dict(ck['scaler'])
        history=ck['history']
        del ck
        print(arch,'· tamamlanan tur',len(history),'· batch',b)
    def report():
        peak,cand=choose(history)
        refs={'best':peak['epoch'],'candidate':cand['epoch']}
        atomic_bytes(out/'selection.json',json.dumps(refs).encode())
        atomic_bytes(out/'metrics.csv',pd.DataFrame(history).to_csv(index=False).encode('utf-8-sig'))
        return refs
    steps=math.ceil(len(TR)/b)
    for e in range(len(history),EPOCHS):
        if history and e-choose(history)[0]['epoch']>=3:
            print('Erken durdurma · 3 tur iyileşme yok')
            break
        if stop_after and e>=stop_after:break
        torch.manual_seed(42+e)
        m.train()
        start=time.perf_counter()
        running=torch.zeros((),device='cuda')
        order=torch.randperm(len(TR),device=TR.device)
        bar=tqdm(order.split(b),desc=f'{arch} · tur {e+1}/{EPOCHS}')
        for j,ids in enumerate(bar):
            factor=lr_factor(e*steps+j,EPOCHS*steps,min(steps,300))
            for group,rate in zip(opt.param_groups,cfg['rates']):group['lr']=factor*rate
            running+=update(m,opt,sc,ids)*len(ids)
            if j%40==0 or j==steps-1:
                loss=running.item()/min((j+1)*b,len(TR))
                if not math.isfinite(loss) or sc.get_scale()<1e-6:raise FloatingPointError('Son tamamlanan tur korundu.')
                bar.set_postfix(loss=round(loss,4))
        speed=len(TR)/(time.perf_counter()-start)
        stats,cm=assess(m,VA,b)
        row=dict(epoch=e+1,loss=loss,fps=speed,lr=opt.param_groups[0]['lr'],**stats)
        history.append(row)
        save(dict(model=m.state_dict(),config=cfg,metrics=row,confusion=cm),out/f'epoch_{e+1:02}.pt')
        save(dict(model=m.state_dict(),optimizer=opt.state_dict(),scaler=sc.state_dict(),config=cfg,history=history),last)
        report()
        print(f"{arch} · {speed:.1f} kare/sn · mIoU {stats['mIoU']:.2%} · yol → kaldırım {stats['road_to_sidewalk']:.2%} · Drive kaydı tamamlandı")
    print(arch,report())
    return history

def train_both(stop_after=None):
    for arch in ARCHES:
        clear()
        print('Başlıyor ·',arch)
        fit_fast(arch,stop_after)
    clear()

def compare(stress):
    from IPython.display import display
    import pandas as pd
    for split,data in [('dogrulama',VA),('stres',stress)]:
        table={}
        for arch in ARCHES:
            folder=OUT/arch
            factory=prepare_arch(arch,MODEL_CACHE)
            for e in sorted(set(json.loads((folder/'selection.json').read_text()).values())):
                ck=torch.load(folder/f'epoch_{e:02}.pt',map_location='cpu',weights_only=True)
                assert ck['config']['manifest']==MANIFEST and ck['metrics']['epoch']==e
                if split=='dogrulama':
                    metrics={k:v for k,v in ck['metrics'].items() if k not in ('epoch','loss','fps','lr')}
                    cm=ck['confusion']
                else:
                    m=factory()
                    m.load_state_dict(ck['model'])
                    m.to('cuda',memory_format=torch.channels_last)
                    metrics,cm=assess(m,data,ck['config']['batch'])
                    del m
                table[f'{arch} {e}']=metrics
                pd.DataFrame(cm,index=names,columns=names).to_csv(folder/f'{split}_{e}_matris.csv',encoding='utf-8-sig')
                del ck
        df=pd.DataFrame(table)
        prior=STORE/'pp_tiny_v1'/'ana_b8_ilk'
        path=prior/f'{split}_ozet.csv'
        if path.exists() and (prior/'config.json').exists():
            old=json.loads((prior/'config.json').read_text())
            if old['manifest']==MANIFEST and old['classes']==names and old['size']==list(SIZE):
                df=pd.concat([df,pd.read_csv(path,index_col=0)],axis=1)
            else: print('Önceki veri bölümü farklı, birleştirilmedi.')
        else:print('Önceki PP ve PID özeti bulunamadı.')
        df.to_csv(OUT/f'{split}_karsilastirma.csv',encoding='utf-8-sig')
        print(split,len(data),'kare · değerler %')
        display((100*df).round(2))
