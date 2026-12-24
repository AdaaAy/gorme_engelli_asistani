import nbformat as nb,hashlib
from pathlib import Path
cells=[]
def md(s):cells.append(nb.v4.new_markdown_cell(s))
def code(s):
    compile(s,'cell','exec')
    cells.append(nb.v4.new_code_cell(s))
md("""# SANPO ile PIDNet-S eğitimi
**İlk kullanım** — Google Drive'da Drive'ım ana dizinine SANPO.zip dosyasını açmadan yükle. Bu defteri Colab'da aç, çalışma zamanı türünü T4 GPU yap. Aşağıdaki 5 kod hücresini sırayla soldaki ▶ ile çalıştır. Her birinin bitmesini bekle. Drive izni sorulduğunda ZIP'i yüklediğin hesabı seç.

Pilot 6 tur sürer. Aynı deneye dönmek için aynı ayarlarla baştan çalıştır. Son tamamlanan turdan devam eder. Sıfırdan ayrı bir deneme için DENEY adını değiştir.""")
code("""import torch, os, sys, zipfile, hashlib, shutil
from pathlib import Path
from google.colab import drive
assert torch.cuda.is_available(), 'Çalışma zamanı türünü değiştir menüsünden GPU seçip tekrar çalıştır.'
print(torch.cuda.get_device_name(0))
drive.mount('/content/drive')
ROOT=Path('/content/drive/MyDrive')
PILOT=True
DENEY='ilk'
BATCH=8
TUR=6 if PILOT else 2
OUT=ROOT/'SANPO_sonuclar'/('pilot' if PILOT else 'ana')/DENEY
print('Sonuç klasörü',OUT)""")
md("""## 2 · Paketi aç ve veriyi kontrol et
Pilot hazır gelir. Ana kümeyi daha sonra denemek için ilk hücrede PILOT=False yapıp baştan çalıştırabilirsin. Ana mod 8.984 çift kullanır, eksik görüntü ve maskeleri doğrudan Google'ın SANPO deposundan indirir. Yaklaşık 27 GiB ek ağ trafiği gerekir. Dönüştürülen ek veriler geçici Colab diskindedir. Yeni oturumda tekrar indirilir. Ana eğitim de Cityscapes ağırlıklarından başlar.""")
code("""work=Path('/content/sanpo_pid_v1')
work.mkdir(exist_ok=True)
os.chdir(work)
src=ROOT/'SANPO.zip'
assert src.exists(), 'Drive’ım ana dizininde SANPO.zip bulunamadı. Adını ve yüklemenin tamamlandığını kontrol et.'
shutil.copyfile(src,'paket.zip')
assert hashlib.sha256(Path('paket.zip').read_bytes()).hexdigest()=='HASH', 'Paket farklı veya eksik. Orijinal SANPO.zip dosyasını yeniden yükle.'
with zipfile.ZipFile('paket.zip') as z:
    z.extractall(work)
sys.path.insert(0,str(work))
from prepare import prepare
from train import Sanpo,model,fit,colors,names,logits
prepare(PILOT)
tr,va=Sanpo('train',PILOT),Sanpo('val',PILOT)
print('Eğitim',len(tr),'Doğrulama',len(va))
torch.manual_seed(42)
net=model()""".replace('HASH',hashlib.sha256(Path('SANPO.zip').read_bytes()).hexdigest()))
md("""## 3 · Etiketlere bak
Solda kamera görüntüsü, sağda maske bindirmesi var. Turkuaz kaldırım, mor taşıt yolu, sarı bordür, mavi kaplamalı patika. Siyah kenarlar hesaba katılmaz.""")
code("""import matplotlib.pyplot as plt
import numpy as np
def show(ds,indices,predict=False):
    fig,axes=plt.subplots(len(indices),3 if predict else 2,figsize=(15 if predict else 10,3*len(indices)),squeeze=False)
    for ax,i in zip(axes,indices):
        x,y=ds.raw(i)
        region=np.s_[np.any(y!=255,axis=1)]
        ax[0].imshow(x[region])
        ax[1].imshow((.55*x+.45*colors[y]).astype('uint8')[region])
        if predict:
            with torch.no_grad():
                pred=logits(net,ds[i][0][None].cuda()).argmax(1)[0].cpu().numpy()
            ax[2].imshow((.55*x+.45*colors[pred]).astype('uint8')[region])
        for a,t in zip(ax,['Kamera','İnsan etiketi','Model tahmini']):
            a.set_title(t)
            a.axis('off')
    plt.tight_layout()
    plt.show()
show(tr,[0,len(tr)//2,len(tr)-1])""")
md("""## 4 · Eğitimi başlat
Bu hücre uzun sürebilir. Her tur sonunda doğrulama yapılır. mIoU sınıfların ortalama örtüşme puanıdır, yüksek olması iyidir. Yolun kaldırım sanılma oranı düşük olmalı. Pilot doğrulamada kaplamalı patika etiketi yok. Bu sınıfta görülen sıfır veya NaN, gerçek patika başarısını göstermez. İki doğrulama videosu genelleme için yetersizdir.

GPU belleği yetmezse ilk hücrede BATCH=4 yap ve hücreleri tekrar çalıştır. Bağlantı kesilirse aynı deneyi aç. Aynı deneyde iki eğitimi eşzamanlı başlatma.""")
code("""history=fit(net,tr,va,OUT,'cuda',batch=BATCH,epochs=TUR)
print('En iyi tur',max(history,key=lambda h:h['mIoU'])['epoch'])
print('Kayıtlar',OUT)""")
md("""## 5 · En iyi modelin sonuçlarını incele
Drive'daki best.pt en yüksek doğrulama mIoU değerine sahip model, last.pt devam kaydı, metrics.csv tur bazında ölçümlerdir. Bu PyTorch modeli Android'e doğrudan takılamaz. Tahminler güvenli geçiş kararı vermez.""")
code("""import pandas as pd
display(pd.DataFrame(history).round(4))
show(va,[0,len(va)//2,len(va)-1],True)""")
md("""[SANPO · Waghmare ve ark.](https://github.com/google-research-datasets/sanpo_dataset) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) · Göğüs sol RGB küçültülüp JPEG'e çevrildi. Kırmızı maske kanalı en yakın komşu ile ölçeklenip 8 sınıfa eşlendi. SANPO 0 ve 17 yok sayıldı. [PIDNet · Xu ve ark.](https://github.com/XuJiacong/PIDNet) · Cityscapes başlangıç ağırlıkları, tek segmentasyon çıkışı ve çapraz entropi kaybı kullanıldı. Kaynaklar pakette KAYNAK.txt dosyasında.""")
book=nb.v4.new_notebook(cells=cells,metadata={'accelerator':'GPU','kernelspec':{'name':'python3','display_name':'Python 3','language':'python'}})
nb.validate(book)
nb.write(book,'SANPO_PIDNet.ipynb')
