# Kaggle: genişletilmiş SANPO V3

1. `kaggle-yolo-sanpo-v3.ipynb` dosyasını Kaggle Notebook'a import edin.
2. Notebook ayarlarında **GPU** ve **Internet** açın.
3. Yerel `ml/datasets/sanpo-yolo-kaggle-v3.zip` dosyasını **private Dataset**
   olarak yükleyip **Add Input** ile ekleyin. Önceki V1/V2 Dataset'ini bu
   notebook'a eklemeyin. ZIP veya açılmış veri klasörü otomatik bulunur;
   birden fazla aday varsa `DATA_DIR` ya da `ARCHIVE_PATH` alanını doldurun.
4. `RESUME_CHECKPOINT` ilk çalıştırmada boş kalsın. Hücreleri sırayla çalıştırın.
   Paket hash'i ve beklenen görüntü sayıları eğitimden önce kontrol edilir.
5. İlk değerlendirme hücresi önceki `best.pt` modelini hem genişletilmiş val
   hem eski 255 görüntülü sabit val üzerinde ölçer. Eğitim hazır `yolo26n.pt`
   ağırlığından **50 epoch, 640, batch 8, seed 42, patience 10, AMP** ile başlar.
6. Eğitimden sonraki hücre adayı aynı iki val üzerinde ölçer; sınıf tablolarını
   ve `comparison-expanded-val.csv`, `comparison-frozen-v2-val.csv` dosyalarını
   üretir. Test varsayılan kapalıdır; aday seçimi sırasında açmayın.
7. Oturumu kapatmadan **Save Version** ile mevcut Output dosyalarını saklayın.
   `weights/last.pt`, `weights/best.pt`, `results.csv`, `args.yaml`,
   `kaggle-run.json` ve karşılaştırma CSV'lerini indirin. **Save & Run All**
   ayrı koşu başlatabilir; yalnız çıktı saklamak için gerekli değildir.

Çıktı: `/kaggle/working/yolo-sanpo-six/expanded-human-v3/`.
Kesilen koşuyu sürdürmek için **aynı V3 koşusunun Output klasörünü** Add Input
ile ekleyin; `RESUME_CHECKPOINT` alanına `weights/last.pt` tam yolunu yazın.
`kaggle-run.json` dosyası checkpoint'in üst koşu klasöründe bulunmalıdır.
V1/V2 checkpoint'inden resume ve veri hash'i uyuşmayan devam reddedilir.

SANPO: 1.400 train / 200 val. COCO/WOTR/ROD ile birleşik hedef sayılar:
2.151 train / 447 val / 92 test. Son paket doğrulama sayıları ve hash'leri
`benchmark/results/sanpo-expanded-v3.md` ile paket içindeki `audit/` altında.
Eski test dosyaları korunur ve SANPO içermez. Eski V2 SANPO karelerindeki
makine anotasyonları korunur; yeni eklemeler yalnız insan anotasyonludur.
Yeni karelerde %1 üzeri `unlabeled` alan tamamen dışlanır; V2 mirası bu yeni
eşikten geçirilmez. Bu filtre, eksik etiket olmadığına dair bir garanti değildir.
Sınıf sözleşmesi altı sınıftır; 32 hedef sınıfın tümünü kapsamaz.

Kutu incelemesi programatik denetim ve görsel örneklemden oluşur. Tüm etiketler
insanlar tarafından tek tek düzeltilmiş değildir. Kaynak lisans/kısıtları
`README.txt` ve `base-source-manifest.json` içindedir. Android'e model ekleme,
cihaz P95/false-safe rate doğrulaması veya başarı iddiası bu hazırlığa dahil değildir.
