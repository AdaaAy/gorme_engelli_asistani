import torch, random, csv
from torch.utils.data import Dataset,DataLoader
import torch.nn.functional as F
from pidnet import PIDNet
from prepare import rows,Path,Image,np,tqdm
names=['diğer','taşıt yolu','kaldırım','bordür','yaya geçidi','kaplamalı patika','arazi','merdiven']
colors=np.zeros((256,3),dtype=np.uint8)
colors[:8]=[[65,65,65],[185,64,150],[0,218,160],[255,185,0],[250,250,250],[65,160,255],[150,125,55],[242,70,45]]
class Sanpo(Dataset):
    def __init__(self,split,pilot):
        self.paths=[Path('data')/k/(s+'_'+f) for k,_,s,f in rows(pilot) if k==split]
        self.train=split=='train'
    def __len__(self):return len(self.paths)
    def raw(self,i):
        p=self.paths[i]
        x=Image.open(p.with_suffix('.jpg')).convert('RGB')
        y=Image.open(p.with_suffix('.png')).convert('L')
        assert x.size==y.size and max(x.size)==512
        def pad(a,c):
            b=Image.new(a.mode,(512,512),c)
            b.paste(a,((512-a.width)//2,(512-a.height)//2))
            return np.array(b)
        return pad(x,(114,114,114)),pad(y,255)
    def __getitem__(self,i):
        x,y=self.raw(i)
        if self.train and random.random()<.5:x,y=x[:,::-1].copy(),y[:,::-1].copy()
        x=torch.from_numpy(x).float()/255
        x=(x-torch.tensor([.485,.456,.406]))/torch.tensor([.229,.224,.225])
        return x.permute(2,0,1),torch.from_numpy(y).long()
def logits(net,x):
    return F.interpolate(net(x),size=x.shape[-2:],mode='bilinear',align_corners=False)
def model():
    net=PIDNet(planes=32,num_classes=8,augment=False)
    src=torch.load('city.pt',map_location='cpu',weights_only=True)
    src=src.get('state_dict',src)
    src={k.removeprefix('module.').removeprefix('model.'):v for k,v in src.items()}
    own=net.state_dict()
    matched={k:v for k,v in src.items() if k in own and own[k].shape==v.shape}
    missing=set(own)-set(matched)
    assert missing=={'final_layer.conv2.weight','final_layer.conv2.bias'}, sorted(missing)[:10]
    net.load_state_dict(matched,strict=False)
    print(len(matched),'tensör yüklendi. Son sınıflandırıcı 8 sınıf için yenilendi.')
    return net
@torch.no_grad()
def evaluate(net,loader,device):
    net.eval()
    cm=torch.zeros(64,dtype=torch.long)
    for x,y in loader:
        a=logits(net,x.to(device)).argmax(1).cpu()
        keep=y!=255
        cm+=torch.bincount(8*y[keep]+a[keep],minlength=64)
    cm=cm.reshape(8,8).double()
    iou=cm.diag()/(cm.sum(0)+cm.sum(1)-cm.diag())
    return dict(mIoU=iou.nanmean().item(),road_to_sidewalk=(cm[1,2]/cm[1].sum()).item(),**dict(zip(names,iou.tolist())))
def save(obj,p):
    tmp=p.with_suffix('.tmp')
    torch.save(obj,tmp)
    tmp.replace(p)
def fit(net,train,val,out,device,batch=8,epochs=6,workers=2):
    out.mkdir(parents=True,exist_ok=True)
    net.to(device)
    opt=torch.optim.AdamW([{'params':[p for k,p in net.named_parameters() if not k.startswith('final_layer.conv2')],'lr':.0001},
                          {'params':net.final_layer.conv2.parameters(),'lr':.001}],weight_decay=.01)
    hist=[]
    last=out/'last.pt'
    if last.exists():
        state=torch.load(last,map_location='cpu',weights_only=True)
        net.load_state_dict(state['model'])
        opt.load_state_dict(state['optimizer'])
        hist=state['history']
        print(len(hist),'tur daha önce tamamlandı.')
    assert batch>=2 and len(train)>=batch
    tr=DataLoader(train,batch,shuffle=True,drop_last=True,num_workers=workers)
    va=DataLoader(val,batch,num_workers=workers)
    for e in range(len(hist),epochs):
        random.seed(42+e)
        torch.manual_seed(42+e)
        net.train()
        losses=[]
        for x,y in tqdm(tr,desc=f'Tur {e+1}/{epochs}'):
            opt.zero_grad(set_to_none=True)
            loss=F.cross_entropy(logits(net,x.to(device)),y.to(device),ignore_index=255)
            if not torch.isfinite(loss):raise ValueError('Kayıp sonlu değil')
            loss.backward()
            opt.step()
            losses.append(loss.item())
        r=dict(epoch=e+1,loss=float(np.mean(losses)),**evaluate(net,va,device))
        print(f"Kayıp {r['loss']:.3f} | mIoU {r['mIoU']:.1%} | yol IoU {r['taşıt yolu']:.1%} | kaldırım IoU {r['kaldırım']:.1%} | yol -> kaldırım {r['road_to_sidewalk']:.1%}")
        if not hist or r['mIoU']>max(h['mIoU'] for h in hist):
            save(dict(model=net.state_dict(),classes=names,metrics=r),out/'best.pt')
        hist.append(r)
        save(dict(model=net.state_dict(),optimizer=opt.state_dict(),history=hist),last)
        with open(out/'metrics.csv','w',newline='',encoding='utf-8-sig') as f:
            w=csv.DictWriter(f,fieldnames=list(r))
            w.writeheader()
            w.writerows(hist)
    net.load_state_dict(torch.load(out/'best.pt',map_location='cpu',weights_only=True)['model'])
    net.eval()
    return hist

