import nbformat as nb
from pathlib import Path
def read(p):return Path(p).read_text(encoding='utf-8-sig')
book=nb.read('SANPO_YOLO26n_sem.ipynb',4)
a,b,c,d,e=[cell.source for cell in book.cells if cell.cell_type=='code']
cells=[]
def md(s):cells.append(nb.v4.new_markdown_cell(s))
def code(title,s):
    s='#@title '+title+'\n'+s.strip()
    compile(s,title,'exec')
    cells.append(nb.v4.new_code_cell(s,metadata={'cellView':'form'}))
md("""# SANPO · YOLO26n-sem ve SwiftNet-R18
T4 GPU seç, **Tümünü çalıştır** düğmesine bas ve SANPO.zip bulunan Drive hesabını bağla. İki model sırayla eğitilir. Aynı deneyi ikinci sekmede çalıştırma. Bağlantı koparsa aynı defteri yeniden çalıştır. Tamamlanan turlar atlanır. Önceki tek model defterlerinin kayıtları ayrı kalır. Drive’da yaklaşık 2 GB boş alan önerilir.

## 1 · Kurulum ve Drive
Kaynaklar ve ağırlıklar dosya özetiyle doğrulanır. SwiftNet ağırlığı indirilemezse bilgisayardaki psn-r18-mvd.pth dosyasını Drive'ım / SANPO_onbellek / modeller içine yükleyip eğitim hücresini yeniden çalıştır.""")
code('GPU ve Drive bağlantısı',a[a.index('import sys,subprocess'):a.index("WORK=Path('/content')")]+"""
WORK=Path('/content')/'sanpo_fast'
ITEMS=open_package(ROOT,WORK)
from train import names,colors,logits
CACHE=ROOT/'SANPO_onbellek'/'v2_512'
STORE=ROOT/'SANPO_sonuclar'
MODEL_CACHE=ROOT/'SANPO_onbellek'/'modeller'
OUT=STORE/'hizli_v1'
ARCHES=['YOLO26n-sem','SwiftNet-R18']
BATCHES=[4,8,16,32,64]
EPOCHS=10
print('Kayıtlar',OUT)""")
md("""## 2 · Veriyi bir kez hazırla
7.114 eğitim ve 1.870 doğrulama karesi. Önceki arşivleri kullanır. Eksik arşivler SANPO’dan indirilir. 512 × 288 RGB ve maskeler birlikte yaklaşık 4,94 GiB yer kaplar. Bellek yeterliyse GPU’da tutulur.""")
code('Veri ve hız ayarları',b[b.index('SIZE='):b.index('    def __getitem__')]+b[b.index('def measure('):b.index('@torch.inference_mode()')]+b[b.index('def choose('):b.index('def run_sem(')]+read('fast_pair.py')+"""
TR=VA=STRESS=None
clear()
"""+c[c.index('ensure_data('):c.index("print('Hazır")]+"""
MANIFEST=hashlib.sha256(chr(10).join(map(str,tr.paths+va.paths)).encode()).hexdigest()
MEAN=torch.tensor([.485,.456,.406],device='cuda')[None,:,None,None]
STD=torch.tensor([.229,.224,.225],device='cuda')[None,:,None,None]
W=weights.cuda()
LABELS=torch.arange(8,device='cuda')
dev='cuda' if torch.cuda.mem_get_info()[0]>12*2**30 else 'cpu'
TR=pack(tr,dev)
VA=pack(va,dev)
print('Veri hazır ·',dev,'· boş GPU belleği',round(torch.cuda.mem_get_info()[0]/2**30,2),'GiB')
""")
md("""## 3 · İki modeli eğit
Her model için önce kısa bir hız denemesi yapılır. Seçilen batch ile başlangıç ağırlıklarından eğitim başlar. Karma hassasiyet ve GPU üzerinde veri artırma kullanılır. Her turda bütün eğitim kareleri kullanılır. Her model en fazla 10 tur çalışır. Doğrulama mIoU değeri üç tur iyileşmezse erken durur.

Her tur sonundaki **epoch_XX.pt** ağırlıkları, **last.pt** devam kaydı, **metrics.csv** ve **selection.json** Drive'a yazılır. En yüksek mIoU turu ile bu tura en fazla bir yüzde puanı uzaklıkta olup en az yol → kaldırım hatası yapan tur seçilir. Ayarlar eski koşulardan farklı olduğu için bu karşılaştırmada mimarinin etkisini tek başına ölçemeyiz.""")
code('YOLO26n-sem → SwiftNet-R18 · otomatik hız ölçümü ve eğitim','train_both()')
md("""## 4 · Sonuçları karşılaştır
Önceki PP ve PID sonuçları aynı veri bölümüyle kaydedilmişse tabloya eklenir. Doğrulama ve dört oturumluk stres ölçümü ayrıdır. Bu sonuçlarla güvenli geçiş kararı verilemez. Resmî test bölümü açılmaz.

[YOLO26n-sem](https://docs.ultralytics.com/tasks/semantic/) · Cityscapes, [Panoptic SwiftNet R18](https://github.com/jsaric/panoptic-swiftnet) · Mapillary Vistas semantik dalı. [SANPO · Waghmare ve ark.](https://github.com/google-research-datasets/sanpo_dataset) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Göğüs sol görüntüleri küçültüldü, kırmızı maske kanalı sekiz sınıfa eşlendi. 0 ve 17 yok sayıldı.""")
code('419 stres karesi ve karşılaştırma tabloları',"""
with open('frames.csv') as f:
    sr=[r for r in csv.reader(f) if r[0]=='stress']
assert len(sr)==419 and len({r[2] for r in sr})==4
assert not {r[2] for r in sr}&{r[2] for r in ITEMS}
Path('data/stress').mkdir(exist_ok=True)
ensure_data(sr,ROOT/'SANPO_onbellek'/'stress_512')
STRESS=pack(MainSet(sr,'stress'),'cpu')
compare(STRESS)
print('İki değerlendirme tamamlandı',OUT)
""")
book.cells=cells
nb.validate(book)
nb.write(book,'SANPO_Hizli_YOLO_Swift.ipynb')
