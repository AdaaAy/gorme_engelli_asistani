"""Build self-contained SANPO notebooks using the same pipeline as the tested PP notebook."""
import nbformat as nb
from pathlib import Path
def read(f):return Path(f).read_text(encoding='utf8')
template=nb.read('SANPO_PP_MobileSeg_Tiny.ipynb',as_version=4)
_,second,third,fourth,_=[c.source for c in template.cells if c.cell_type=='code']
data=read('v2_data.py').replace("atomic_bytes(cache/'en_yakin.json'","atomic_bytes(Path('en_yakin.json')")
second=second.replace('run_pp','run_sem').replace("version='pp_tiny_1',architecture='PP-MobileSeg-Tiny',pretrain=PP_SHA","version='sanpo_sem_v1',architecture=ARCH,pretrain=WEIGHTS[ARCH][2]")
second=second.replace('pretrained_pp(INIT)','new_net()').replace('model.decode_head.conv_seg.weight','model.head8.weight')
second=second.replace("opt=torch.optim.AdamW([{'params':[p for k,p in net.named_parameters() if not k.startswith('decode_head.conv_seg')]},","head_ids={id(p) for p in net.head8.parameters()}\n    opt=torch.optim.AdamW([{'params':[p for p in net.parameters() if id(p) not in head_ids]},").replace('net.decode_head.conv_seg.parameters()','net.head8.parameters()')
assert 'decode_head' not in second and 'PP_SHA' not in second and 'pretrained_pp' not in second
fourth=fourth.replace('run_pp','run_sem').replace("'PP kayıtları'","ARCH+' kayıtları'")
setup="""
import pandas as pd
import matplotlib.pyplot as plt
from IPython.display import display
from google.colab import drive
assert torch.cuda.is_available(),'Çalışma zamanı türünden T4 GPU seçip yeniden bağlan.'
DEVICE='cuda'
print('Cihaz',torch.cuda.get_device_name(0))
drive.mount('/content/drive')
ROOT=Path('/content/drive/MyDrive')
WORK=Path('/content')/('sanpo_'+ARCH)
ITEMS=open_package(ROOT,WORK)
from train import names,colors,logits
CACHE=ROOT/'SANPO_onbellek'/'v2_512'
STORE=ROOT/'SANPO_sonuclar'
OUT=STORE/(ARCH+'_v1')/f'ana_b{BATCH}_{DENEY}'
MODEL_CACHE=ROOT/'SANPO_onbellek'/'modeller'
new_net=prepare_arch(ARCH,MODEL_CACHE)
torch.manual_seed(42)
probe=new_net().eval()
with torch.inference_mode():
    a=logits(probe,torch.zeros(1,3,288,512))
    assert a.shape==(1,8,288,512) and torch.isfinite(a).all()
print(ARCH,'hazır · 8 sınıf ·',sum(p.numel() for p in probe.parameters()),'parametre')
print('Çıktı klasörü',OUT)
del probe,a
"""
evaluate="""
def evaluate_sem():
    with open('frames.csv') as f:
        sr=[r for r in csv.reader(f) if r[0]=='stress']
    assert len(sr)==419 and len({r[2] for r in sr})==4
    assert not {r[2] for r in sr}&{r[2] for r in ITEMS}
    Path('data/stress').mkdir(exist_ok=True)
    ensure_data(sr,ROOT/'SANPO_onbellek'/'stress_512')
    epochs=sorted(set(json.loads((OUT/'selection.json').read_text()).values()))
    old=[STORE/'pp_tiny_v1'/'ana_b8_ilk']
    if ARCH=='SwiftNet-R18':old.append(STORE/'YOLO26n-sem_v1'/'ana_b8_ilk')
    for split,ds in [('dogrulama',va),('stres',MainSet(sr,'stress'))]:
        loader=DataLoader(ds,batch_size=BATCH,num_workers=0)
        report={}
        photos=[[],[]]
        indexes=[0,len(ds)//2]
        for i,j in enumerate(indexes):
            x,y=ds.raw(j)
            photos[i]=[('Kamera',np.array(x)),('Etiket',colors[np.array(y)])]
        for e in epochs:
            ck=torch.load(OUT/f'epoch_{e:02}.pt',map_location='cpu',weights_only=True)
            assert ck['config']['architecture']==ARCH and ck['metrics']['epoch']==e
            m=new_net()
            m.load_state_dict(ck['model'],strict=True)
            m.to(DEVICE).eval()
            name=f'{ARCH} {e}'
            print(split,name)
            stats,cm=validate(m,loader,DEVICE)
            report[name]=stats
            if split=='dogrulama' and abs(ck['metrics']['mIoU']-stats['mIoU'])>.001:
                print('Uyarı · kayıtlı mIoU ile fark 0,1 yüzde puanını aştı.')
            pd.DataFrame(cm,index=names,columns=names).to_csv(OUT/f'{split}_{e}_matris.csv',encoding='utf-8-sig')
            with torch.inference_mode():
                for i,j in enumerate(indexes):
                    x,y=ds[j]
                    a=logits(m,x[None].to(DEVICE)).argmax(1)[0].cpu().numpy()
                    overlay=.55*photos[i][0][1]+.45*colors[a]
                    overlay[(y.numpy()==1)&(a==2)]=[255,0,0]
                    photos[i].append((name,overlay.astype('uint8')))
            del m,ck
        frame=pd.DataFrame(report)
        frame.to_csv(OUT/f'{split}_ozet.csv',encoding='utf-8-sig')
        frames=[frame]
        for folder in old:
            path=folder/f'{split}_ozet.csv'
            if path.is_file():
                prev=pd.read_csv(path,index_col=0)
                config=json.loads((folder/'config.json').read_text())
                assert config['classes']==names and config['manifest']==ck_manifest and config['size']==list(SIZE)
                frames.append(prev)
            else: print('Önceki özet bulunamadı, atlandı',path)
        summary=pd.concat(frames,axis=1)
        summary.to_csv(OUT/f'{split}_karsilastirma.csv',encoding='utf-8-sig')
        print(split,'·',len(ds),'kare · değerler %')
        display((100*summary).round(2))
        fig,axes=plt.subplots(2,len(photos[0]),figsize=(4*len(photos[0]),5))
        for line,entries in zip(axes,photos):
            for ax,(title,img) in zip(line,entries):
                ax.imshow(img)
                ax.set_title(title)
                ax.axis('off')
        plt.tight_layout()
        plt.savefig(OUT/f'{split}_ornek.jpg',dpi=120)
        plt.show()
ck_manifest=json.loads((OUT/'config.json').read_text())['manifest']
evaluate_sem()
print('Sonuçlar kaydedildi',OUT)
"""
for arch,file in [('YOLO26n-sem','SANPO_YOLO26n_sem'),('SwiftNet-R18','SANPO_SwiftNet_R18')]:
    yolo=arch=='YOLO26n-sem'
    cells=[]
    def md(t):cells.append(nb.v4.new_markdown_cell(t))
    def code(t,s):
        s='#@title '+t+'\n'+s.strip()
        compile(s,t,'exec')
        cells.append(nb.v4.new_code_cell(s,metadata={'cellView':'form'}))
    md(f"""# SANPO · {arch}
Önce T4 GPU seç. Aynı Drive hesabını kullan. 1–5 numaralı hücreleri sırayla çalıştır, her birinin bitmesini bekle. Önceki deneylerin dosyaları korunur. Resmî test kümesi açılmaz.

## 1 · Drive ve model
"""+("""[Ultralytics YOLO26n-sem](https://docs.ultralytics.com/tasks/semantic/) · Cityscapes başlangıç ağırlığı. Semantik modelin ana çıkışı sekiz sınıfa uyarlanır. Yardımcı sınıflandırıcı kapalıdır. Girdi RGB 0–1. İlk hücre gerekli Python paketini kurar. Ultralytics kaynak ve ağırlık koşullarını dağıtımdan önce kontrol et.""" if yolo else """[Panoptic SwiftNet R18](https://github.com/jsaric/panoptic-swiftnet/tree/d1040549e20d734567076a85ecac54faf86f95b2) · Mapillary Vistas başlangıç ağırlıkları. Özgün GPL-3.0 kaynak modülleri ve ağırlıklar özetleri kontrol edilerek indirilir. Semantik dal 65 sınıftan sekize uyarlanır. Üç ölçekte çalışan omurga için 512 × 288 görüntüye üstten ve alttan 48'er piksel dolgu eklenir. Skorlar aynı görüntü alanına kırpılır. Yaklaşık 2 GB boş Drive alanı ayır. Ağırlık indirilemezse bilgisayardaki psn-r18-mvd.pth dosyasını Drive'ım / SANPO_onbellek / modeller içine yükle ve bu hücreyi tekrar çalıştır."""))
    install="""import sys,subprocess
subprocess.check_call([sys.executable,'-m','pip','install','-q','ultralytics==8.4.254'])
import ultralytics
assert ultralytics.__version__=='8.4.254','Çalışma zamanını yeniden başlatıp ilk hücreyi tekrarla.'
""" if yolo else ''
    code('T4 ve başlangıç ağırlıklarını kontrol et',f"ARCH='{arch}'\nBATCH=8\nDENEY='ilk'\n"+install+data+'\n'+read('sem_models.py')+setup)
    md("## 2 · Pilot kontrolü\nSekiz karede üç güncelleme ile hesaplamayı doğrular. Ana eğitim başlangıç ağırlıklarından ayrı başlar.")
    code('Sekiz karede ileri ve geri geçiş',second.split('\n',1)[1])
    md("## 3 · Aynı veri bölümünü doğrula\n46 arşiv Drive'dan açılır. Eksik arşivler SANPO'dan tamamlanır. Sınıf ağırlıkları yalnızca eğitim maskelerinden hesaplanır.")
    code('7.114 eğitim ve 1.870 doğrulama karesi',third.split('\n',1)[1])
    md("""## 4 · Eğitimi başlat
AdamW, sınıf ağırlıklı çapraz entropi ve 0,4 Dice. 10 tur üst sınır, 3 tur erken durdurma. Her tamamlanan tur Drive'a kaydedilir. best.pt en yüksek mIoU turudur. candidate.pt bu puana 1 yüzde puanı mesafedeki turlar içinde en düşük yol → kaldırım hatasına sahip turdur. last.pt devam kaydıdır. Bunlar özel PyTorch eğitim kodunun durum sözlükleridir.

Kesintide aynı ayarlarla 1–4'ü yeniden çalıştır. Bellek yetersizse ilk hücrede BATCH=4 yaparak ayrı bir koşu başlat. Aynı koşuyu iki sekmede başlatma.""")
    code('Eğit veya son tamamlanan turdan devam et',fourth.split('\n',1)[1])
    md("""## 5 · Doğrulama ve stres
Seçilen turları 1.870 doğrulama ve 419 stres karesinde ayrı ölçer. Önceki modellerin aynı veri listesindeki ölçümleri varsayılan sonuç klasörlerinden okunur. Sadece mevcut sütunlar gösterilir. Kırmızı, yolun kaldırım olarak tahmin edildiği alandır. Stres grubunda kaldırım yalnız bir oturumda bulunur. Oranlar güvenli geçiş kararı vermez. Ön eğitim ve hesaplama maliyetleri farklıdır.

[Waghmare ve ark. · SANPO](https://github.com/google-research-datasets/sanpo_dataset) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). İnsan etiketli göğüs sol kareleri küçültüldü. Kırmızı semantik kanal sekiz sınıfa eşlendi. 0 ve 17 yok sayıldı.""")
    code('Ölç ve önceki sonuçlarla karşılaştır',evaluate)
    book=nb.v4.new_notebook(cells=cells,metadata={'kernelspec':{'name':'python3','display_name':'Python 3','language':'python'},'accelerator':'GPU'})
    nb.validate(book)
    nb.write(book,file+'.ipynb')
