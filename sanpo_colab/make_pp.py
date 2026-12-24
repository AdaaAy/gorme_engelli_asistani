from pathlib import Path
import nbformat as nb
def read(p):return Path(p).read_text(encoding='utf8').strip()+'\n'
cells=[]
def md(s):cells.append(nb.v4.new_markdown_cell(s))
def code(t,s):
    s='#@title '+t+'\n'+s.strip()
    compile(s,t,'exec')
    cells.append(nb.v4.new_code_cell(s,metadata={'cellView':'form'}))

data=read('v2_data.py')
data=data.replace("atomic_bytes(cache/'en_yakin.json'","atomic_bytes(Path('en_yakin.json')")
source=read('v2_model.py')
source=source.replace('from train import model,logits,names,save','from train import logits,names,save')
source=source.replace("version='v2.1'","version='pp_tiny_1',architecture='PP-MobileSeg-Tiny',pretrain=PP_SHA")
source=source.replace('workers=2','workers=0').replace('net=model().to(device)','net=pretrained_pp(INIT).to(device)')
source=source.replace('final_layer.conv2','decode_head.conv_seg')
source=source.replace("'sidewalk_recall':","'sidewalk_precision':float(tp[2]/pred[2]),'road_to_crosswalk':float(cm[1,4]/gt[1]),'sidewalk_recall':")
source=source.replace("def run_main(","def run_pp(")
source=source.replace('out.mkdir(exist_ok=True,parents=True)',"""assert mode=='balanced'
    out.mkdir(exist_ok=True,parents=True)""")
assert "net=model()" not in source and 'final_layer' not in source
md("""# SANPO · PP-MobileSeg-Tiny
**Önce T4 GPU'ya bağlan.** Ardından 1–5 numaralı hücrelerin solundaki ▶ düğmelerine sırayla bas. Hücre bitmeden diğerine geçme. Pilotun SANPO.zip dosyası ve ana eğitim önbelleği aynı Drive hesabında olmalı. PIDNet dosyaları korunur.

**1 · Bağlantı ve ağırlıklar**  
Drive iznini ver. Resmî ADE20K ağırlıkları bir kez indirilir ve dosya özeti kontrol edilir. PaddleSeg Tiny modelinin PyTorch uyarlaması kullanılır. 150 sınıflı son katman sekiz sınıf için yenilenir. GPU yoksa çalışma zamanı türünü değiştir.""")
code('T4, Drive ve model kontrolü',data+'\n'+read('pp_tiny.py')+"""
import requests
import pandas as pd
import matplotlib.pyplot as plt
from IPython.display import display
from google.colab import drive
assert torch.cuda.is_available(),'Önce GPU seçip yeniden bağlan.'
DEVICE='cuda'
print('Cihaz',torch.cuda.get_device_name(0))
drive.mount('/content/drive')
ROOT=Path('/content/drive/MyDrive')
ITEMS=open_package(ROOT,Path('/content/sanpo_pp_v1'))
from train import names,colors,logits
CACHE=ROOT/'SANPO_onbellek'/'v2_512'
PPROOT=ROOT/'SANPO_sonuclar'/'pp_tiny_v1'
INIT=ROOT/'pp_tiny_ade20k.pdparams'
def obtain():
    if INIT.exists():
        if hashlib.sha256(INIT.read_bytes()).hexdigest()!=PP_SHA:
            raise ValueError('Drive’daki pp_tiny_ade20k.pdparams farklı. Orijinal dosyayı kontrol et.')
        return
    for i in range(3):
        try:
            response=requests.get(PP_URL,timeout=(12,60))
            response.raise_for_status()
            raw=response.content
            if hashlib.sha256(raw).hexdigest()!=PP_SHA:raise ValueError('Dosya özeti farklı.')
            atomic_bytes(INIT,raw)
            return
        except (requests.RequestException,ValueError) as exc:
            if i==2:
                raise RuntimeError('Otomatik indirme başarısız. Bilgisayardaki pp_tiny_ade20k.pdparams dosyasını Drive’ım ana dizinine yükle ve bu hücreyi tekrarla.') from exc
obtain()
probe=pretrained_pp(INIT)
assert sum(p.numel() for p in probe.parameters())==1455804
del probe
BATCH=8
DENEY='ilk'
OUT=PPROOT/f'ana_b{BATCH}_{DENEY}'
print('PP-MobileSeg-Tiny hazır · 8 sınıf · 1.455.804 parametre')
print('Çıktı klasörü',OUT)""")

md("""## 2 · Pilot üzerinde kısa deneme
Pilotun eğitim bölümünden farklı oturumlarda sekiz kareyle birkaç güncelleme yapar. Bu kontrol model kalitesini ölçmez. Deneme sonunda geçici ağırlıklar bırakılır. Ana eğitim baştan, doğrulanmış ADE20K ağırlıklarıyla başlar.""")
code('Sekiz gerçek karede ileri ve geri geçiş',source+"""
from prepare import rows
def pilot_check():
    torch.manual_seed(42)
    random.seed(42)
    pilot=MainSet(rows(True),'train')
    unique={}
    for p in pilot.paths:unique.setdefault(p.stem.rsplit('_',1)[0],p)
    pilot.paths=list(unique.values())
    assert len(pilot)==8
    x,y=next(iter(DataLoader(pilot,batch_size=BATCH,num_workers=0)))
    x,y=x.to(DEVICE),y.to(DEVICE)
    model=pretrained_pp(INIT).to(DEVICE)
    opt=torch.optim.AdamW(model.parameters(),lr=.0001)
    before=model.decode_head.conv_seg.weight.detach().clone()
    for j in range(3):
        opt.zero_grad(set_to_none=True)
        z=logits(model,x)
        assert z.shape==(BATCH,8,288,512)
        loss=objective(z,y,None,.4)
        assert torch.isfinite(loss)
        loss.backward()
        assert all(p.grad is not None for p in model.parameters())
        torch.nn.utils.clip_grad_norm_(model.parameters(),5.,error_if_nonfinite=True)
        opt.step()
        print(f'Deneme {j+1}/3 · kayıp {loss.item():.4f}')
    assert not torch.equal(before,model.decode_head.conv_seg.weight)
    print('Pilot kontrolü geçti. Ana eğitim ağırlıkları ayrı başlatılacak.')
pilot_check()""")

md("""## 3 · PIDNet'teki veri bölümünü aç
46 arşiv varsa ana veri Drive'dan açılır. Eksik arşivler doğrudan SANPO'dan tamamlanır. Eğitim maskelerinden hesaplanan sınıf ağırlıkları gösterilir. İlk deneye ait ayarlar mevcutsa liste ve ağırlıklar karşılaştırılır. Oturum bazında ayrım aynı kalır.""")
code('7.114 eğitim ve 1.870 doğrulama karesi',"""ensure_data(ITEMS,CACHE)
counts,visible,nearest=audit_data(ITEMS,CACHE)
weights=class_weights(counts[0])
tr=MainSet(ITEMS,'train')
va=MainSet(ITEMS,'val')
assert (len(tr),len(va))==(7114,1870)
PID=ROOT/'SANPO_sonuclar'/'ana_v21'/'balanced_b8_ilk'
if (PID/'config.json').is_file():
    pid_cfg=json.loads((PID/'config.json').read_text())
    manifest=chr(10).join(map(str,tr.paths+va.paths))
    assert hashlib.sha256(manifest.encode()).hexdigest()==pid_cfg['manifest'],'PIDNet listesi farklı.'
    assert names==pid_cfg['classes'] and list(SIZE)==pid_cfg['size']
    assert np.allclose(weights.numpy(),pid_cfg['weights']),'Sınıf ağırlıkları farklı.'
    print('PIDNet ile veri listesi, sınıflar, boyut ve ağırlıklar eşleşti.')
else:print('PIDNet config.json bulunamadı. Sabit SANPO listesini kullanıyorum.')
display(pd.DataFrame({'Sınıf':names,'Eğitim karesi':visible[0],'Doğrulama karesi':visible[1],'Ağırlık':weights.numpy().round(3)}))
print('Hazır · tur başına',len(tr)//BATCH,'eğitim adımı')""")
md("""## 4 · PP ana eğitimini başlat
AdamW, ilk 300 adımda ısınma, azalan öğrenme oranı, sınıf ağırlıklı çapraz entropi ve 0,4 Dice. PIDNet'teki gibi 512 × 288, 8 örnek, 10 tur üst sınırı ve üç tur erken durdurma. Veri yükleyici tek işlemde çalışır. Ön eğitim kaynağı ADE20K olduğu için ölçüm iki farklı eğitim hattını karşılaştırır.

Kesintide 1–4'ü yeniden çalıştır. Son tamamlanan tur Drive'dan açılır. GPU belleği yetmezse ilk hücrede BATCH değerini 4 yapıp baştan çalıştırmak ayrı bir deneme oluşturur. Her turun kaydı, en yüksek mIoU modeli best.pt, 1 yüzde puan yakınındaki en düşük yol hatalı candidate.pt ve devam kaydı last.pt olarak saklanır.""")
code('Eğit veya son turdan devam et',"""net,history=run_pp(tr,va,weights,OUT,device=DEVICE,batch=BATCH,workers=0,epochs=10,patience=3)
print('PP kayıtları',OUT)
display(pd.DataFrame(history).round(4))""")
md("""## 5 · Aynı karelerde PIDNet ve PP karşılaştırması
Doğrulama ve stres ayrı tablolardır. 5. ve 6. PIDNet kayıtları bulunursa yeniden ölçülür. PP için en iyi mIoU turu ve farklıysa yakın aday değerlendirilir. Stres sonuçları model dosyalarını değiştirmez. Stres kümesinde kaldırım yalnızca bir oturumda bulunuyor. Kesinlik, kaldırım denilen piksellerden kaçının gerçekten kaldırım olduğunu gösterir. Değerler yüzdedir. NaN paydanın sıfır olduğunu gösterir. Kırmızı alanlar yolun kaldırım sanıldığı yerlerdir. Resmî test kümesi kullanılmaz.""")
code('Doğrulama ve 419 stres karesini ölç',"""from pidnet import PIDNet
def evaluate_all():
    with open('frames.csv') as f:
        sr=[r for r in csv.reader(f) if r[0]=='stress']
    assert len(sr)==419 and len({r[2] for r in sr})==4
    assert not {r[2] for r in sr}&{r[2] for r in ITEMS}
    Path('data/stress').mkdir(exist_ok=True)
    ensure_data(sr,ROOT/'SANPO_onbellek'/'stress_512')
    specs=[('PP',OUT,e) for e in sorted(set(json.loads((OUT/'selection.json').read_text()).values()))]
    for e in [5,6]:
        if (PID/f'epoch_{e:02}.pt').exists():specs.append(('PID',PID,e))
        else:print('Kayıt bulunamadı, atlandı · PIDNet tur',e)
    for split,ds in [('dogrulama',va),('stres',MainSet(sr,'stress'))]:
        loader=DataLoader(ds,batch_size=BATCH,num_workers=0)
        report={}
        with torch.inference_mode():
            photos=[[],[]]
            indices=[0,len(ds)//2]
            for i,j in enumerate(indices):
                x,y=ds.raw(j)
                photos[i]=[('Kamera',np.array(x)),('Etiket',colors[np.array(y)])]
            for kind,folder,e in specs:
                ck=torch.load(folder/f'epoch_{e:02}.pt',map_location='cpu',weights_only=True)
                assert ck['classes']==names and ck['metrics']['epoch']==e
                m=PPTiny() if kind=='PP' else PIDNet(planes=32,num_classes=8,augment=False)
                m.load_state_dict(ck['model'],strict=True)
                m.to(DEVICE).eval()
                name=f'{kind} {e}'
                print(split,name)
                stats,cm=validate(m,loader,DEVICE)
                report[name]=stats
                if split=='dogrulama' and abs(ck['metrics']['mIoU']-stats['mIoU'])>.001:
                    print('Uyarı · Kayıtlı mIoU ile fark 0,1 yüzde puanını aştı.')
                pd.DataFrame(cm,index=names,columns=names).to_csv(OUT/f'{split}_{kind}_{e}_matris.csv',encoding='utf-8-sig')
                for i,j in enumerate(indices):
                    x,y=ds[j]
                    a=logits(m,x[None].to(DEVICE)).argmax(1)[0].cpu().numpy()
                    overlay=.55*photos[i][0][1]+.45*colors[a]
                    overlay[(y.numpy()==1)&(a==2)]=[255,0,0]
                    photos[i].append((name,overlay.astype('uint8')))
                del m,ck
        frame=pd.DataFrame(report)
        frame.to_csv(OUT/f'{split}_ozet.csv',encoding='utf-8-sig')
        print(split,'·',len(ds),'kare (%)')
        display((100*frame).round(2))
        fig,axes=plt.subplots(2,len(photos[0]),figsize=(4*len(photos[0]),5))
        for line,entries in zip(axes,photos):
            for ax,(title,img) in zip(line,entries):
                ax.imshow(img)
                ax.set_title(title)
                ax.axis('off')
        plt.tight_layout()
        plt.savefig(OUT/f'{split}_ornek.jpg',dpi=120)
        plt.show()
evaluate_all()
print('Ölçümler kaydedildi',OUT)""")
md("""### Kaynaklar
[PP-MobileSeg · PaddleSeg](https://github.com/PaddlePaddle/PaddleSeg/tree/3c4db66de1d9d59d0628ed87590b6308a2f4aa2a/configs/pp_mobileseg) · [ADE20K parametreleri](https://bj.bcebos.com/paddleseg/dygraph/ade20k/pp_mobileseg_tiny/model.pdparams). StrideFormer Tiny / AAM ve PP-MobileSeg başlığı PyTorch'a uyarlandı. Son çözünürlükteki skorlar doğrusal enterpolasyonla üretilir. [PIDNet](https://github.com/XuJiacong/PIDNet) · [SANPO, Waghmare ve ark.](https://github.com/google-research-datasets/sanpo_dataset) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Göğüs sol, insan etiketli kareler küçültüldü, JPEG'e dönüştürüldü ve maskeler sekiz sınıfa eşlendi. Bu ölçümler bir geçiş kararı için yeterli değildir.""")
cells.append(nb.v4.new_raw_cell('PaddlePaddle Authors · Apache 2.0\n'+read('PP_LICENSE.txt')))
book=nb.v4.new_notebook(cells=cells,metadata={'kernelspec':{'name':'python3','display_name':'Python 3','language':'python'},'accelerator':'GPU'})
nb.validate(book)
nb.write(book,'SANPO_PP_MobileSeg_Tiny.ipynb')

