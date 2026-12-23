from pathlib import Path
import nbformat as nb
cells=[]
def md(text):cells.append(nb.v4.new_markdown_cell(text))
def code(title,text):
    source='#@title '+title+'\n'+text.strip()
    compile(source,title,'exec')
    cells.append(nb.v4.new_code_cell(source,metadata={'cellView':'form'}))
def module(name):return Path(name).read_text(encoding='utf-8').strip()+'\n\n'

md("""# PIDNet-S · SANPO ana eğitimi
**1. aşama · CPU** &nbsp; İlk kez açtığında yalnızca **1 ve 2** numaralı hücreleri çalıştır. Veri hazırlanırken GPU kullanmana gerek yok. Pilotun `SANPO.zip` dosyasını Drive'ım ana dizininde tut. Drive'da yaklaşık 2 GB boş alan ayırmanı öneririm. Hücrelerin solundaki ▶ düğmesine bas ve bitmesini bekle.

**2. aşama · GPU** &nbsp; Veri kontrolü bitince T4'e geç. Ortam yenileneceği için **1 ve 2'yi yeniden çalıştır**. Sonra 3, 4 ve 5 ile devam et. Hücreleri tek tek çalıştır. Aynı deneyi iki sekmede aynı anda açma.

Pilot korunur. Bu deney Cityscapes ağırlıklarından başlar. 89 oturumda 7.114 eğitim karesi, 23 oturumda 1.870 doğrulama karesi var. Dört stres oturumu ve resmî test ayrıdır.""")
md("""## 1 · Drive'a bağlan
Pilot ZIP'ini yüklediğin Google hesabını seç. Bu hücre yalnızca paketi doğrular ve ana veri listesini okur.""")
code('Drive bağlantısı ve paket kontrolü',module('v2_data.py')+"""from google.colab import drive
import matplotlib.pyplot as plt
import pandas as pd
from IPython.display import display
drive.mount('/content/drive')
ROOT=Path('/content/drive/MyDrive')
WORK=Path('/content/sanpo_main_v21')
CACHE=ROOT/'SANPO_onbellek'/'v2_512'
ITEMS=open_package(ROOT,WORK)
from train import names,colors,logits
print('Ortam',torch.cuda.get_device_name(0) if torch.cuda.is_available() else 'CPU')
print('Eğitim 7114 · Doğrulama 1870 · Hazır 839 · Ek veri 8145')
print('Adım 1 tamamlandı.')""")
md("""## 2 · Veriyi hazırla ve bölümleri kontrol et
İlk çalışmada Colab, eksik 8.145 çift için yaklaşık 27 GiB ham veriyi doğrudan SANPO deposundan alır. Sadece küçültülmüş görüntüler ve maskeler Drive'a yazılır. **İndirme yarıda kesilirse** yeni oturumda 1 ve 2'yi yeniden çalıştır. Tamamlanan arşivler korunur. Aynı oturumda bağlantı hatası olursa yalnızca 2'yi tekrarlayabilirsin.

Tabloda etiketli piksel sayısı ve her sınıfın kaç karede görüldüğü gösterilir. Ardından solda eğitimden, sağda doğrulamadan benzer görünen üç çift çıkar. Birebir kopya bulunursa işlem durur. Küçük gri görüntülerle yapılan tarama aynı rotanın farklı çekimlerini kaçırabilir. İki sütunda aynı sahnenin tekrarı görünüyorsa eğitime geçmeden incele.""")
code('Eksik çiftleri indir veya Drive arşivlerini aç',"""ensure_data(ITEMS,CACHE)
counts,visible,nearest=audit_data(ITEMS,CACHE)
weights=class_weights(counts[0])
table=pd.DataFrame({'Sınıf':names,'Eğitim pikseli':counts[0],'Eğitim karesi':visible[0],
                    'Doğrulama pikseli':counts[1],'Doğrulama karesi':visible[1],
                    'CE ağırlığı':weights.numpy().round(3)})
display(table)
atomic_bytes(CACHE/'siniflar.csv',table.to_csv(index=False).encode('utf-8-sig'))
atomic_bytes(CACHE/'frames.csv',Path('frames.csv').read_bytes())
atomic_bytes(CACHE/'KAYNAK.txt',Path('KAYNAK.txt').read_bytes())
fig,axes=plt.subplots(3,2,figsize=(10,8))
for row,(distance,left,right) in zip(axes,nearest):
    for ax,title,p in zip(row,['Eğitim','Doğrulama'],[left,right]):
        ax.imshow(read_pair(Path(p))[0])
        ax.set_title(title+' · '+Path(p).stem[:7]+' / '+Path(p).stem[-6:])
        ax.axis('off')
plt.tight_layout()
plt.show()
print('Veri kontrolü tamamlandı. Drive arşivleri hazır.')
if not torch.cuda.is_available():print('CPU aşaması tamamlandı. GPU için aşağıdaki geçiş adımını uygula.')""")
md("""### Burada dur · CPU'dan T4'e geçiş
Drive'da **SANPO_onbellek/v2_512** klasörüne arşivlerin yazıldığını kontrol et. İlk indirmede 46 ZIP oluşur. Çalışma zamanı menüsünden çalışma zamanı türünü **T4 GPU** olarak değiştir. Yeniden bağlan, **1 ve 2'yi tekrarla**. İkinci çalıştırmada önbellek tam ise ek görüntü indirilmez. Zaten GPU'daysan doğrudan 3'e geç.

## 3 · Eğitim öncesi kontrol
Sekiz sınıf, 512 × 288 giriş ve FP32 kullanılır. Eğitimde yatay çevirme, rastgele kırpıp büyütme, parlaklık ve kontrast değişimi var. Doğrulama sabittir. Maskeler en yakın komşu ile ölçeklenir. Aşağıdaki kontrol öğrenme adımı atmaz.

**Varsayılan deney** sınırlandırılmış sınıf ağırlıklı çapraz entropi ve 0,4 katsayılı Dice kullanır. Ağırlıklar eğitimdeki piksel sayılarının medyanına göre hesaplanır ve 0,5 ile 3 arasına sınırlanır. Dice yalnızca partide görülen hedef sınıfları içerir. 255 iki kayıpta da yok sayılır. Ayrı bir kontrol deneyi için hücrenin kodunu açıp MODE değerini `control` yapmak aynı koşullarda yalnızca standart çapraz entropiyi dener.""")
code('GPU, etiket ve ileri geçiş kontrolü',module('v2_model.py')+"""assert torch.cuda.is_available(),'T4 seç, sonra 1 ve 2 numaralı hücreleri tekrar çalıştır.'
DEVICE='cuda'
BATCH=8
MODE='balanced'
DENEY='ilk'
OUT=ROOT/'SANPO_sonuclar'/'ana_v21'/f'{MODE}_b{BATCH}_{DENEY}'
tr,va=MainSet(ITEMS,'train'),MainSet(ITEMS,'val')
assert (len(tr),len(va))==(7114,1870)
def preflight():
    from train import model
    torch.manual_seed(42)
    net=model().to(DEVICE).eval()
    x,y=next(iter(DataLoader(tr,batch_size=BATCH)))
    with torch.no_grad():
        z=logits(net,x.to(DEVICE))
        assert tuple(z.shape)==(BATCH,8,SIZE[1],SIZE[0])
        assert torch.isfinite(objective(z,y.to(DEVICE),weights.to(DEVICE),.4))
    fig,axes=plt.subplots(2,2,figsize=(10,6))
    for line,i in zip(axes,[0,len(tr)//2]):
        a,b=tr.raw(i)
        line[0].imshow(a)
        line[1].imshow((np.array(a)*.5+colors[np.array(b)]*.5).astype('uint8'))
        for ax,t in zip(line,['Kamera','İnsan etiketi']):
            ax.set_title(t)
            ax.axis('off')
    plt.tight_layout()
    plt.show()
preflight()
print('Eğitim için hazır ·',len(tr)//BATCH,'adım/tur')
print('Kayıtlar',OUT)""")
md("""## 4 · Ana eğitimi başlat
AdamW ile ilk 300 adımda öğrenme oranı kademeli yükselir, sonra azalır. En fazla 10 tur vardır. Doğrulama mIoU üç tur üst üste yeni bir zirve yapmazsa eğitim durur. Her turda 1.870 doğrulama görüntüsü kullanılır. İlerleme çubuğu eğitimden sonra doğrulamaya geçer. **Drive kaydı tamamlandı** yazısını bekle.

Kesintide aynı ayarlarla 1–4'ü yeniden çalıştır. Yarım kalan tur baştan alınır. Bellek yetersizse 3. hücrede BATCH değerini 4 yapıp 3 ve 4'ü yeniden çalıştır. Bu ayrı bir deney açar. Paket veya ayarları değiştirerek eski kayıtları sürdürme.""")
code('Ana eğitimi başlat veya son tamamlanan turdan sürdür',"""net,history=run_main(tr,va,weights,OUT,device=DEVICE,batch=BATCH,epochs=10,workers=2,patience=3,mode=MODE)
print('Kayıtlar',OUT)""")
md("""## 5 · Sonuçları karşılaştır
**best.pt** en yüksek doğrulama mIoU değerine sahiptir. **candidate.pt** bu değerin en fazla 1 yüzde puanı altında kalan modeller arasında yolu en az kaldırım sanandır. Bu sınır bir inceleme tercihidir. İkisi aynı tur olabilir. **last.pt** devam kaydıdır. Her turun ağırlıkları ve karışıklık matrisi de saklanır.

İlk grafik mIoU ile yol ve kaldırım IoU'larını, ikincisi yolun kaldırım sanılma oranını gösterir. ROI görüntünün alt yarısındaki orta yarı genişliktir. Payda gerçek yol pikseli sayısıdır. NaN, oranın tanımsız olduğunu gösterir. Düşük yol hatasını kaldırım yakalama oranıyla birlikte incele. Pilotun iki oturumu ile buradaki 23 oturumun skorları doğrudan karşılaştırılamaz.""")
code('Grafikler, kritik hatalar ve aday model tahminleri',"""df=pd.DataFrame(history).set_index('epoch')
peak,selected=choose(history)
print('En iyi mIoU turu',peak['epoch'],'· Gösterilen aday tur',selected['epoch'])
display((100*df.drop(columns=['lr','loss'])).round(2))
fig,axes=plt.subplots(1,2,figsize=(12,4))
for ax,cols,title in zip(axes,[['mIoU','taşıt yolu','kaldırım'],['road_to_sidewalk','roi_road_to_sidewalk']],['Örtüşme (%)','Yol → kaldırım (%)']):
    (100*df[cols]).plot(ax=ax,marker='o',grid=True)
    ax.set_title(title)
    ax.set_xlabel('Tur')
plt.tight_layout()
plt.savefig(OUT/'egri.png',dpi=130)
plt.show()
ck=torch.load(OUT/'candidate.pt',map_location='cpu',weights_only=True)
assert ck['metrics']['epoch']==selected['epoch']
net.load_state_dict(ck['model'])
net.eval()
cm=pd.DataFrame(ck['confusion'],index=names,columns=names)
print('Satır gerçek sınıf, sütun tahmin. Değerler satır yüzdesidir.')
display(cm.div(cm.sum(axis=1),axis=0).mul(100).round(2))
atomic_bytes(OUT/'aday_matris.csv',cm.to_csv().encode('utf-8-sig'))
samples={}
for i,path in enumerate(va.paths):
    with Image.open(path.with_suffix('.png')) as mask:
        hist=mask.histogram()
    for k in [1,3,4,7]:
        if hist[k]>samples.get(k,(0,0))[0]:samples[k]=(hist[k],i)
fig,axes=plt.subplots(len(samples),3,figsize=(14,3*len(samples)),squeeze=False)
for row,(k,(_,i)) in zip(axes,samples.items()):
    x,y=va.raw(i)
    x=np.array(x)
    with torch.inference_mode():
        pred=logits(net,va[i][0][None].to(DEVICE)).argmax(1)[0].cpu().numpy()
    for ax,img,t in zip(row,[x,.5*x+.5*colors[np.array(y)],.5*x+.5*colors[pred]],[names[k]+' · kamera','İnsan etiketi','Aday tahmini']):
        ax.imshow(img.astype('uint8'))
        ax.set_title(t)
        ax.axis('off')
plt.tight_layout()
plt.savefig(OUT/'ornekler.jpg',dpi=125)
plt.show()
print('Her satır için ilgili sınıfın en fazla piksel kapladığı doğrulama karesi seçildi.')
print('Sonuç klasörü',OUT)""")
md("""### Sonuç dosyaları ve veri notları
`metrics.csv` oranları 0–1 aralığında tutar. Kayıp ve öğrenme oranı da bu dosyadadır. `selection.json` seçilen turları, `config.json` ayarları içerir. Ağırlıklar PyTorch biçimindedir. Android'e aktarım ve bağımsız test ayrı adımlardır. Bu sonuçlar güvenli geçiş kararı vermek için yeterli değildir.

[Waghmare ve ark. · SANPO](https://github.com/google-research-datasets/sanpo_dataset) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) · SANPO-Real göğüs sol kamera, insan etiketleri. RGB küçültülüp JPEG Q95'e dönüştürüldü. Kırmızı kanalın 1, 3, 2, 5, 6, 30 ve 15 değerleri sırasıyla yol, kaldırım, bordür, geçit, patika, arazi ve merdivene eşlendi. 0 ve 17 yok sayıldı. Kalan sınıflar diğer olarak birleştirildi. [Xu ve ark. · PIDNet](https://github.com/XuJiacong/PIDNet) · MIT · Cityscapes başlangıç ağırlıkları. Kaynaklar pilot paketindeki KAYNAK.txt içinde.""")
book=nb.v4.new_notebook(cells=cells,metadata={'kernelspec':{'name':'python3','display_name':'Python 3','language':'python'},'colab':{'name':'SANPO_Ana_PIDNet.ipynb'}})
nb.validate(book)
nb.write(book,'SANPO_Ana_PIDNet.ipynb')
