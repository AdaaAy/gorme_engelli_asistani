from pathlib import Path
import nbformat as nb
cells=[]
def md(t):cells.append(nb.v4.new_markdown_cell(t))
def code(t,s):
    s='#@title '+t+'\n'+s
    compile(s,t,'exec')
    cells.append(nb.v4.new_code_cell(s,metadata={'cellView':'form'}))
def src(n):return Path(n+'.py').read_text(encoding='utf8')
data=src('v2_data').split('def audit_data')[0]
model=src('v2_model')
model=model.split('def objective')[0]+model[model.index('def measure'):model.index('@torch.inference_mode()')]
md("""# SANPO · 5. ve 6. tur karşılaştırması
**Yeni eğitim yok.** Önce T4 GPU seç. 1–3 numaralı hücreleri sırayla çalıştır. T4 yoksa CPU ile de çalışır, daha uzun sürer. Drive'daki eğitim dosyaları yalnızca okunur. Çıktılar her çalıştırmada yeni bir klasöre kaydedilir.

**Doğrulama** · 23 oturumdaki 1.870 kareyi iki model aynı sırada görür. Doğrulama daha önce model seçiminde kullanıldı. **Stres** · 4 ayrı oturumda 419 kare. Koşu ve iç mekân gibi farklı koşullar içerir. Sonuçları ayrı raporlarız. Resmî test kümesi bu deftere dahil değildir.

## 1 · Kayıtları aç
Eğitimi yaptığın Google hesabını seç. Tur numaraları, sınıflar, ağırlıklar ve deney ayarları doğrulanır.""")
code('Drive’a bağlan ve iki PIDNet-S kaydını aç',data+'\n'+model+'\n'+src('compare_main')+"""
from google.colab import drive
from datetime import datetime,timezone
drive.mount('/content/drive')
ROOT=Path('/content/drive/MyDrive')
ITEMS=open_package(ROOT,Path('/content/sanpo_eval_56'))
SOURCE=ROOT/'SANPO_sonuclar'/'ana_v21'/'balanced_b8_ilk'
CACHE=ROOT/'SANPO_onbellek'/'v2_512'
DEVICE='cuda' if torch.cuda.is_available() else 'cpu'
nets,refs=init_models(SOURCE,DEVICE)
OUT=ROOT/'SANPO_sonuclar'/'karsilastirma_05_06'/datetime.now(timezone.utc).strftime('%Y%m%d_%H%M%S_%f')
OUT.mkdir(parents=True)
print('Cihaz',torch.cuda.get_device_name(0) if DEVICE=='cuda' else 'CPU')
for e in nets:print(f"Tur {e} · kayıtlı doğrulama mIoU {refs[e]['mIoU']:.2%}")
print('İki model hazır. Sonuçlar',OUT)""")
md("""## 2 · Doğrulama sonuçlarını karşılaştır
Drive önbelleği kullanılır. Eksik arşiv varsa gereken doğrulama kareleri doğrudan SANPO'dan alınır. Eğitimdeki 512 × 288 boyutu, normalizasyon ve değerlendirme maskesi korunur.

Yol → kaldırım, gerçek yol piksellerinin yüzde kaçına kaldırım dendiğini ölçer. Alt orta bölge, resmin alt yarısındaki orta yarı genişliktir. Bu ölçüleri kaldırım yakalama ve yol IoU ile birlikte oku. NaN, oranın tanımsız olduğunu gösterir. Yolu olmayan oturumlar o hata oranının karşılaştırmasına katılmaz.

Görselde **parlak kırmızı** gerçek yolun kaldırım tahmin edildiği yerleri gösterir. İki turda da aynı kareler gösterilir. En fazla alt orta yol hatası bulunan farklı oturumlardan en çok dört kare seçilir. Bu seçki ortalama başarıyı temsil etmez.""")
code('1.870 doğrulama karesi ve zor örnekler',"""val=restore_validation(ITEMS,CACHE)
vf=compare(val,nets,DEVICE,'dogrulama',OUT,refs)
gallery(val,nets,DEVICE,vf,OUT,'dogrulama')
print('Doğrulama tamamlandı.')""")
md("""## 3 · Dört ayrı oturumda stres kontrolü
İlk çalıştırma yaklaşık 1,3 GiB ham veriyi Colab'a indirir. Küçültülmüş arşivleri Drive'a ayrı kaydeder. İndirme kesilirse aynı hücreyi yeniden çalıştır. Bu dört oturumda az sayıda yol pikseli bulunabilir. Paydaları kontrol et. Bu aşama bağımsız nihai test yerine geçmez.""")
code('419 stres karesi ve ayrı rapor',"""with open('frames.csv') as f:
    stress_rows=[r for r in csv.reader(f) if r[0]=='stress']
assert len(stress_rows)==419 and len({r[2] for r in stress_rows})==4
assert not {r[2] for r in stress_rows}&{r[2] for r in ITEMS}
assert all(r[1]=='0' for r in stress_rows)
Path('data/stress').mkdir(exist_ok=True)
ensure_data(stress_rows,ROOT/'SANPO_onbellek'/'stress_512')
stress=MainSet(stress_rows,'stress')
sf=compare(stress,nets,DEVICE,'stres',OUT)
gallery(stress,nets,DEVICE,sf,OUT,'stres')
print('İki değerlendirme tamamlandı. Klasör',OUT)""")
md("""**Çıktılar** · Her bölüm için özet, oturum ve kare CSV'leri, iki karışıklık matrisi ve hata varsa görsel kaydedilir. CSV oranları 0–1 aralığında, ekrandakiler yüzde olarak yazılır. Matrislerde satır gerçek sınıf, sütun tahmindir. Modellerin hiçbiri otomatik olarak uygulamaya aktarılmaz.

[Waghmare ve ark. · SANPO](https://github.com/google-research-datasets/sanpo_dataset) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) · İnsan etiketli göğüs sol kamera, küçültülmüş JPEG, sekiz sınıfa eşlenen maskeler ve tahmin bindirmeleri. [Xu ve ark. · PIDNet](https://github.com/XuJiacong/PIDNet) · MIT. Kaynak bilgileri SANPO.zip içindedir.""")
book=nb.v4.new_notebook(cells=cells,metadata={'kernelspec':{'name':'python3','display_name':'Python 3','language':'python'},'accelerator':'GPU'})
nb.validate(book)
nb.write(book,'SANPO_Karsilastirma_05_06.ipynb')
