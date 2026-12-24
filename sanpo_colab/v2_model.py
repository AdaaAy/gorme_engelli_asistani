SIZE=(512,288)
class MainSet(Dataset):
    def __init__(self,items,part):
        self.paths=[stem(r) for r in items if r[0]==part]
        self.augment=part=='train'
    def __len__(self):return len(self.paths)
    def raw(self,i):
        x,y=read_pair(self.paths[i])
        if x.size!=SIZE:
            x=ImageOps.pad(x,SIZE,method=Image.Resampling.BILINEAR,color=(114,114,114))
            y=ImageOps.pad(y,SIZE,method=Image.Resampling.NEAREST,color=255)
        return x,y
    def __getitem__(self,i):
        x,y=self.raw(i)
        if self.augment:
            if random.random()<.5:
                x,y=ImageOps.mirror(x),ImageOps.mirror(y)
            if random.random()<.6:
                # Aynı pencere, farklı enterpolasyon. Etiketsiz kırpma olursa özgün kareyi tut.
                scale=random.uniform(.8,1.)
                w,h=[round(n*scale) for n in SIZE]
                l=random.randint(0,SIZE[0]-w)
                t=random.randint(0,SIZE[1]-h)
                box=(l,t,l+w,t+h)
                candidate=y.crop(box).resize(SIZE,Image.Resampling.NEAREST)
                if candidate.getextrema()[0]!=255:
                    y=candidate
                    x=x.crop(box).resize(SIZE,Image.Resampling.BILINEAR)
            x=ImageEnhance.Brightness(x).enhance(random.uniform(.85,1.15))
            x=ImageEnhance.Contrast(x).enhance(random.uniform(.85,1.15))
        x=torch.from_numpy(np.array(x)).float().div_(255)
        x=(x-torch.tensor([.485,.456,.406]))/torch.tensor([.229,.224,.225])
        return x.permute(2,0,1),torch.from_numpy(np.array(y)).long()

def objective(z,y,weights,dice_factor):
    ce=F.cross_entropy(z,y,weight=weights,ignore_index=255)
    if not dice_factor:return ce
    valid=y.ne(255)
    labels=y.masked_fill(~valid,0)
    p=z.float().softmax(1)
    true_p=p.gather(1,labels[:,None]).squeeze(1)*valid
    def group(values):
        return p.new_zeros(8).scatter_add_(0,labels.flatten(),values.flatten())
    support=group(valid.float())
    intersection=group(true_p)
    mass=(p*valid[:,None]).sum((0,2,3))
    dice=(2*intersection+1)/(mass+support+1)
    # Sadece bu partide bulunan hedef sınıflar. Diğer sınıfı CE öğrenir.
    keep=(support>0).float()
    keep[0]=0
    return ce+dice_factor*((1-dice)*keep).sum()/keep.sum().clamp_min(1)

def measure(cm):
    from train import names
    cm=cm.double()
    gt=cm.sum(1)
    pred=cm.sum(0)
    tp=cm.diag()
    iou=tp/(gt+pred-tp)
    return {'mIoU':float(iou.nanmean()),'road_to_sidewalk':float(cm[1,2]/gt[1]),
            'sidewalk_recall':float(tp[2]/gt[2]),'crosswalk_to_sidewalk':float(cm[4,2]/gt[4]),
            'stairs_to_sidewalk':float(cm[7,2]/gt[7]),**dict(zip(names,iou.tolist()))}

@torch.inference_mode()
def validate(net,loader,device):
    from train import logits
    cm=torch.zeros(64,dtype=torch.long)
    roi=torch.zeros_like(cm)
    net.eval()
    for x,y in tqdm(loader,desc='Doğrulama',leave=False):
        scores=logits(net,x.to(device,non_blocking=True))
        if not torch.isfinite(scores).all(): raise FloatingPointError('Doğrulamada geçersiz çıktı.')
        a=scores.argmax(1).cpu()
        h,w=a.shape[-2:]
        ids=8*y+a
        def count(v):return torch.bincount(v[v<64],minlength=64)
        cm+=count(ids)
        roi+=count(ids[:,h//2:,w//4:3*w//4])
    metrics=measure(cm.view(8,8))
    metrics['roi_road_to_sidewalk']=measure(roi.view(8,8))['road_to_sidewalk']
    return metrics,cm.view(8,8).tolist()

def choose(history):
    # Aynı mIoU düzeyindeki adaylar arasından daha az yol hatası yapanı raporla.
    peak=max(history,key=lambda r:r['mIoU'])
    close=[r for r in history if r['mIoU']>=peak['mIoU']-.01 and math.isfinite(r['road_to_sidewalk'])]
    candidate=min(close,key=lambda r:(r['road_to_sidewalk'],-r['mIoU'])) if close else peak
    return peak,candidate

def lr_factor(step,total,warm):
    if step<warm:return .1+.9*(step+1)/warm
    return .1+.9*(1-(step-warm)/max(1,total-warm-1))**.9

def run_main(tr,va,weights,out,device='cuda',batch=8,epochs=10,workers=2,patience=3,mode='balanced',seed=42,stop_after=None):
    import io
    from train import model,logits,names,save
    assert mode in ('balanced','control') and batch>=2 and len(tr)>=batch
    assert len(va)>0 and epochs>=1 and patience>=1
    manifest='\n'.join(map(str,tr.paths+va.paths))
    cfg=dict(version='v2.1',size=list(SIZE),batch=batch,epochs=epochs,mode=mode,seed=seed,workers=workers,
             patience=patience,classes=names,weights=weights.tolist(),manifest=hashlib.sha256(manifest.encode()).hexdigest(),
             mean=[.485,.456,.406],std=[.229,.224,.225],dice=.4 if mode=='balanced' else 0.,
             rates=[.0001,.001],weight_decay=.01)
    out.mkdir(exist_ok=True,parents=True)
    meta=json.dumps(cfg,ensure_ascii=False,indent=2).encode()
    conf=out/'config.json'
    if conf.exists() and conf.read_bytes()!=meta:
        raise ValueError('Deney ayarları farklı. Yeni bir DENEY adı seç.')
    atomic_bytes(conf,meta)
    torch.manual_seed(seed)
    net=model().to(device)
    opt=torch.optim.AdamW([{'params':[p for k,p in net.named_parameters() if not k.startswith('final_layer.conv2')]},
                           {'params':net.final_layer.conv2.parameters()}],weight_decay=cfg['weight_decay'])
    w=weights.to(device) if mode=='balanced' else None
    last=out/'last.pt'
    hist=[]
    if last.exists():
        ck=torch.load(last,map_location='cpu',weights_only=True)
        assert ck['config']==cfg
        net.load_state_dict(ck['model'])
        opt.load_state_dict(ck['optimizer'])
        hist=ck['history']
        print('Tamamlanan tur',len(hist))
        del ck
    kwargs=dict(batch_size=batch,num_workers=workers,pin_memory=str(device).startswith('cuda'))
    train_loader=DataLoader(tr,shuffle=True,drop_last=True,**kwargs)
    val_loader=DataLoader(va,shuffle=False,**kwargs)
    steps=len(train_loader)
    def stopped():
        return bool(hist) and len(hist)-choose(hist)[0]['epoch']>=patience
    def report():
        f=io.StringIO()
        writer=csv.DictWriter(f,fieldnames=list(hist[0]))
        writer.writeheader()
        writer.writerows(hist)
        atomic_bytes(out/'metrics.csv',f.getvalue().encode('utf-8-sig'))
        peak,selected=choose(hist)
        refs={'best':peak['epoch'],'candidate':selected['epoch']}
        for key,e in refs.items():
            path=out/(key+'.pt')
            if not path.exists() or e==len(hist) or key=='candidate':
                atomic_bytes(path,(out/f'epoch_{e:02}.pt').read_bytes())
        atomic_bytes(out/'selection.json',json.dumps(refs).encode())
    if hist:report()
    for e in range(len(hist),epochs):
        if stopped() or (stop_after and e>=stop_after):break
        torch.manual_seed(seed+e)
        random.seed(seed+e)
        np.random.seed(seed+e)
        net.train()
        running=0.
        bar=tqdm(train_loader,desc=f'Tur {e+1}/{epochs}')
        for j,(x,y) in enumerate(bar):
            mult=lr_factor(e*steps+j,steps*epochs,min(steps,300))
            for group,base in zip(opt.param_groups,cfg['rates']):group['lr']=base*mult
            opt.zero_grad(set_to_none=True)
            loss=objective(logits(net,x.to(device,non_blocking=True)),y.to(device,non_blocking=True),w,cfg['dice'])
            if not torch.isfinite(loss):raise FloatingPointError('Kayıp geçersiz. Son tamamlanan tur korundu.')
            loss.backward()
            torch.nn.utils.clip_grad_norm_(net.parameters(),5.,error_if_nonfinite=True)
            opt.step()
            running+=loss.item()
            if j%50==0:bar.set_postfix(loss=round(running/(j+1),4))
        stats,cm=validate(net,val_loader,device)
        r={'epoch':e+1,'loss':running/steps,'lr':opt.param_groups[0]['lr'],**stats}
        hist.append(r)
        save(dict(model=net.state_dict(),metrics=r,confusion=cm,config=cfg,classes=names),out/f'epoch_{e+1:02}.pt')
        save(dict(model=net.state_dict(),optimizer=opt.state_dict(),config=cfg,history=hist),last)
        report()
        print(f"Tur {e+1} | kayıp {r['loss']:.3f} | mIoU {r['mIoU']:.2%} | yol {r['taşıt yolu']:.2%} | kaldırım {r['kaldırım']:.2%} | yol → kaldırım {r['road_to_sidewalk']:.2%}")
        print(f"Bordür {r['bordür']:.2%} | geçit {r['yaya geçidi']:.2%} | merdiven {r['merdiven']:.2%} · Drive kaydı tamamlandı")
    if stopped():print('Erken durdurma · Doğrulama mIoU ilerlemedi.')
    peak,selected=choose(hist)
    print('En yüksek mIoU turu',peak['epoch'],'· Düşük yol hatası için inceleme adayı',selected['epoch'])
    net.load_state_dict(torch.load(out/'best.pt',map_location='cpu',weights_only=True)['model'])
    return net.eval(),hist


