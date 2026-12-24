import pandas as pd
import matplotlib.pyplot as plt
from IPython.display import display

def init_models(folder,device):
    from pidnet import PIDNet
    from train import names
    nets,refs={},{}
    for epoch in (5,6):
        path=folder/f'epoch_{epoch:02d}.pt'
        if not path.is_file():raise FileNotFoundError(f'{path} bulunamadı. Eğitimde kullandığın Drive hesabını kontrol et.')
        ck=torch.load(path,map_location='cpu',weights_only=True)
        assert ck['metrics']['epoch']==epoch and ck['classes']==names and ck['config']['size']==list(SIZE)
        if epoch==5:cfg=ck['config']
        assert cfg==ck['config'],'İki kayıt farklı deneylerden.'
        net=PIDNet(planes=32,num_classes=8,augment=False)
        net.load_state_dict(ck['model'],strict=True)
        nets[epoch]=net.to(device).eval()
        refs[epoch]=ck['metrics']
    return nets,refs

def restore_validation(items,cache):
    from prepare import pair
    todo=[r for r in items if r[1]=='0']
    missing=[]
    for i in range(0,len(todo),180):
        block=todo[i:i+180]
        wanted=[r for r in block if r[0]=='val']
        if not wanted:continue
        files=[stem(r).with_suffix(ext).as_posix() for r in block for ext in ('.jpg','.png')]
        tag=hashlib.sha256('\n'.join(files).encode()).hexdigest()[:16]
        z=cache/f'{i:05}-{tag}.zip'
        if not restore_chunk(z,files):missing+=wanted
    if missing:
        print('Arşivi eksik olan doğrulama çifti',len(missing),'· SANPO’dan tamamlanıyor.')
        with ThreadPoolExecutor(5) as pool:
            for _ in tqdm(pool.map(pair,missing),total=len(missing)):pass
    ds=MainSet(items,'val')
    assert len(ds)==1870
    return ds

def ratios(mats):
    whole,roi=mats
    stats=measure(torch.tensor(whole))
    stats['roi_road_to_sidewalk']=measure(torch.tensor(roi))['road_to_sidewalk']
    stats['road_pixels']=int(whole[1].sum())
    stats['roi_road_pixels']=int(roi[1].sum())
    return stats

@torch.inference_mode()
def compare(ds,nets,device,part,out,refs=None):
    from train import logits,names
    groups=defaultdict(lambda:np.zeros((2,8,8),dtype=np.int64))
    frame_rows=[]
    offset=0
    for x,y in tqdm(DataLoader(ds,batch_size=8,num_workers=0),desc=part):
        x=x.to(device)
        for epoch,net in nets.items():
            z=logits(net,x)
            if not torch.isfinite(z).all():raise FloatingPointError('Geçersiz çıktı')
            pred=z.argmax(1).cpu().numpy()
            for j,(truth,a) in enumerate(zip(y.numpy(),pred)):
                i=offset+j
                p=ds.paths[i]
                sid,frame=p.stem.rsplit('_',1)
                assert np.all((truth<8)|(truth==255))
                h,w=truth.shape
                ids=8*truth+a
                def hist(v):return np.bincount(v.ravel(),minlength=64)[:64].reshape(8,8)
                mats=np.stack([hist(ids),hist(ids[h//2:,w//4:3*w//4])])
                groups[sid,epoch]+=mats
                frame_rows.append(dict(tur=epoch,oturum=sid,kare=frame,i=i,yol=int(mats[0,1].sum()),
                                       hata=int(mats[0,1,2]),alt_yol=int(mats[1,1].sum()),alt_hata=int(mats[1,1,2])))
        offset+=len(y)
    assert offset==len(ds)
    per=pd.DataFrame([dict(oturum=s,tur=e,**ratios(m)) for (s,e),m in groups.items()])
    rows=[]
    for e in nets:
        cm=sum(m for (s,k),m in groups.items() if k==e)
        stats=ratios(cm)
        rows.append(dict(tur=e,**stats))
        pd.DataFrame(cm[0],index=names,columns=names).to_csv(out/f'{part}_matris_{e}.csv',encoding='utf-8-sig')
        if refs is not None:
            for key in ['mIoU','road_to_sidewalk','roi_road_to_sidewalk','sidewalk_recall']:
                if not math.isclose(stats[key],refs[e][key],abs_tol=.001):
                    print('UYARI · Eğitim ölçümüyle fark 0,1 yüzde puanını aştı',e,key,stats[key],refs[e][key])
    summary=pd.DataFrame(rows).set_index('tur')
    frames=pd.DataFrame(frame_rows)
    for label,table in [('ozet',summary.reset_index()),('oturum',per),('kare',frames)]:
        atomic_bytes(out/f'{part}_{label}.csv',table.to_csv(index=False).encode('utf-8-sig'))
    labels={'mIoU':'mIoU','road_to_sidewalk':'Yol → kaldırım ↓','roi_road_to_sidewalk':'Alt orta yol → kaldırım ↓',
            'sidewalk_recall':'Kaldırım yakalama ↑','stairs_to_sidewalk':'Merdiven → kaldırım ↓',
            'crosswalk_to_sidewalk':'Geçit → kaldırım ↓',**{n:n+' IoU' for n in names}}
    print(part,'·',len(ds),'kare ·',per.oturum.nunique(),'oturum · değerler %')
    display((100*summary[list(labels)].rename(columns=labels).T).round(2))
    print('Gerçek yol pikseli',int(summary.iloc[0].road_pixels),'· alt ortada',int(summary.iloc[0].roi_road_pixels))
    for key in ['road_to_sidewalk','roi_road_to_sidewalk']:
        paired=per.pivot(index='oturum',columns='tur',values=key).dropna()
        diff=paired[5]-paired[6]
        print(labels[key],'· Yol bulunan oturum',len(diff),'· 5 daha düşük',int((diff<0).sum()),'· 6 daha düşük',int((diff>0).sum()),'· eşit',int((diff==0).sum()))
    return frames

@torch.inference_mode()
def gallery(ds,nets,device,frames,out,part):
    from train import colors,logits
    if not frames.yol.any():print('Gerçek yol pikseli yok. Yol hatası ölçülemedi.');return
    worst=frames[frames.hata>0].sort_values(['alt_hata','hata'],ascending=False).drop_duplicates('oturum').head(4)
    if not worst.hata.any():print('Bu grupta yol → kaldırım hatası yok.');return
    fig,axes=plt.subplots(len(worst),4,figsize=(16,2.7*len(worst)),squeeze=False)
    for line,r in zip(axes,worst.itertuples()):
        rgb,y=ds.raw(r.i)
        rgb,y=np.array(rgb),np.array(y)
        x=ds[r.i][0][None].to(device)
        images=[(rgb,r.oturum[:7]+' / '+r.kare),(.55*rgb+.45*colors[y],'İnsan etiketi')]
        for e,net in nets.items():
            a=logits(net,x).argmax(1)[0].cpu().numpy()
            bad=(y==1)&(a==2)
            img=.55*rgb+.45*colors[a]
            img[bad]=[255,0,0]
            images.append((img,f'Tur {e} · {bad.sum()} hatalı yol pikseli'))
        for ax,(image,title) in zip(line,images):
            ax.imshow(image.astype('uint8'))
            ax.set_title(title,fontsize=10)
            ax.axis('off')
    plt.tight_layout()
    plt.savefig(out/f'{part}_hatalar.jpg',dpi=125)
    plt.show()

