# SANPO YOLO pilotunu Kaggle'da çalıştırma

1. `kaggle-yolo-sanpo.ipynb` dosyasını Kaggle Notebook'a import edin.
2. Settings bölümünde kullanılabilir bir GPU seçin ve Internet'i açın. Kod `device=0` ile tek GPU kullanır; T4 x2 seçimi iki GPU'yu otomatik kullanmaz.
3. `sanpo-yolo-colab.zip` dosyasını private Dataset olarak yükleyip **Add Input** ile ekleyin. Mevcut paket eğitim dalındaki yerel `ml/datasets/sanpo-yolo-colab.zip` dosyasıdır; yaklaşık 483 MB. Kaynak lisans/etiket denetimi bitmediği için notebook/veriyi public paylaşmayın.
4. Kaggle ZIP'i açılmış klasör olarak sunabilir; notebook bu klasörü otomatik bulur. Gerekirse `DATA_DIR="/kaggle/input/datasets/adaaayy/sanpo-yolo"` yazın ve `ARCHIVE_PATH` alanını boş bırakın. Veri, YAML ve cache yazılabilmesi için working altına kopyalanır. Hücreleri sırayla çalıştırın. Tek ZIP varsa `ARCHIVE_PATH` boş kalabilir; birden fazla varsa Data panelindeki tam yolu yazın.
5. Çıktı `/kaggle/working/yolo-sanpo-six/pilot-yolo26n/` altında oluşur. **Save Version** sırasında çıktı dosyalarını da kaydedin; mevcut interaktif çıktıyı saklama seçeneğini kullanın. **Save & Run All** notebook'u baştan ayrı bir çalıştırmada yürütür; yalnızca dosyaları saklamak için yanlışlıkla ikinci eğitim başlatmayın. `weights/last.pt`, `weights/best.pt`, `results.csv`, `args.yaml` ve `kaggle-run.json` dosyalarını ayrıca indirin.

## Kesilen eğitimden devam

- Önceki kaydedilmiş notebook Output'unu **Add Input** ile ekleyin. Colab'dan devam için Drive'daki `pilot/weights/last.pt` dosyanızı private Dataset olarak ekleyebilirsiniz. Mümkünse aynı klasör düzeninde `best.pt`, `results.csv` ve `args.yaml` dosyalarını da taşıyın.
- Aynı veri ZIP'ini de ekleyin. `RESUME_CHECKPOINT` alanına yalnız YOLO eğitiminin `last.pt` dosyasının tam yolunu yazın. Alan boşsa input içinden otomatik checkpoint seçilmez. Yönlendirme dil modelinin `last.pt` dosyası YOLO için kullanılamaz.
- Hücreleri sırayla çalıştırın. Kod checkpoint'i yazılabilir çıktı klasörüne kopyalar; `resume=True` ile optimizer ve epoch durumunu yükler, veri ve çıktı yollarını Kaggle'a uyarlar. Hedef epoch sayısı ve eğitim ayarları checkpoint'ten korunur.
- Son tamamlanan epoch'tan devam edilir; yarım epoch tekrar çalışır. İlk epoch bitmeden kesilirse checkpoint oluşmamış olabilir. Tamamlanan/erken duran eğitim yeniden başlatılmaz; yalnızca değerlendirme yapılabilir.
- Her epoch'ta `last.pt`, iyileşmede `best.pt` ve ayrıca dönem checkpoint'i (`save_period=1`) yazılır. `/kaggle/working` içindeki dosyanın yazılmış olması tek başına kalıcı yedek değildir: kaydedilmemiş çıktılar ani kesintide kaybolabilir. Kod taslağının otomatik kaydı checkpoint yedeği sayılmaz.
- Yerel çıktı klasöründe `last.pt` varsa önce o kullanılır; başka checkpoint ile üzerine yazılmaz. Yeni deney için `RUN` klasör adını değiştirin. Yeni `kaggle-run.json` kaydında manifest, görüntüler, etiketler ve başlangıç ağırlığının içerik hash'i karşılaştırılır; aynı veri ZIP veya açılmış klasör olarak kullanılabilir. Eski, yalnız ZIP hash'i içeren kayıtlar aynı ZIP'i gerektirir; eski Colab checkpoint'inde bu kayıt olmadığı için aynı veri paketini kullandığınızı siz doğrulamalısınız.

## Ayarlar ve son test

YOLO26n hazır ağırlık, altı sınıf, 799 train / 263 val / 92 test görüntüsü; 20 epoch, 640 px, batch 8, AMP açık, seed 42, patience 5. Son test varsayılan kapalıdır. Adayı `val` sonuçlarıyla seçtikten sonra `RUN_FINAL_TEST=True` yapıp yalnızca son hücreyi çalıştırın. Sonuçlar saha güvenliği veya Android gecikmesi ölçümü değildir.

Yerel kontrol: notebook hücreleri ve checkpoint/veri taşıma mantığı sınanır; gerçek Kaggle GPU koşusu henüz yapılmadı. Colab notebook'u değişmedi.

Kaynaklar: [Kaggle Notebooks](https://www.kaggle.com/docs/notebooks), [Ultralytics eğitim ve resume](https://docs.ultralytics.com/modes/train/).
