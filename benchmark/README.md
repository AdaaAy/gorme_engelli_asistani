# benchmark/: Ortak test seti ve sonuç şablonları

Amaç: Android ve Python tarafı **aynı test seti, aynı metrik tanımları ve aynı sonuç
şemasıyla** ölçüm yapsın. Böylece "masaüstünde iyiydi, telefonda kötü" farkı görünür olur.

## Test seti (veriler git'e girmez: `benchmark/data/`)

Her sahne bir klasördür: video veya kare dizisi, etiketler ve meta bilgi.

| Kategori | Örnek | Ölçülen |
|---|---|---|
| Kaldırım engelleri | direk, bank, park etmiş araç, scooter | recall, false negative, mesafe MAE |
| Yaya trafiği | karşıdan gelen insanlar | recall, zamansal tutarlılık |
| Zor koşullar | gece, yağmur, ters ışık, cam yüzey | false-safe rate |
| Mesafe referansı | şerit metreyle 0.5/1/2/3/5 m işaretli engeller | mesafe MAE |
| ESHOT hat tabelası | otobüs önü/yan tabela, farklı mesafe/açı | OCR doğruluğu |
| Durak takibi | gerçek hat yolculuğu GPS kaydı | durak hatası |

`meta.yaml` örneği: cihaz, çözünürlük, ışık koşulu, kamera yüksekliği (cm), konum (ilçe), tarih.

> Kişisel veri: Kayıtlarda yüzler ve plakalar görülebilir. Veri seti repoya girmez,
> paylaşılacaksa önce bulanıklaştırılır.

## Metrik tanımları

| Metrik | Tanım |
|---|---|
| **Recall** | Etiketli engellerden, en az bir karede doğru tespit edilenlerin oranı (IoU ≥ 0.5) |
| **False negative** | Uyarı mesafesine girdiği hâlde hiç uyarı üretilmeyen engel sayısı |
| **False-safe rate** | Gerçekte yakın engel varken sistemin `Clear` dediği karelerin oranı. **En kritik metrik.** |
| **Mesafe MAE** | Uyarı verilen engellerde \|tahmin − gerçek\| metre ortalaması. Mesafe aralıklarına göre ayrı raporlanır |
| **P95 latency** | `FRAME_CAPTURED` → `AUDIO_STARTED` süresinin 95. yüzdeliği (nearest-rank). Hedef < 250 ms. Ortalama raporlanmaz |
| **FPS / batarya** | Sürekli çalışmada ortalama FPS ve 30 dakikadaki batarya yüzdesi düşüşü |
| **OCR doğruluğu** | Hat numarasının tam eşleşme oranı (ilk okunduğu mesafe ile birlikte) |
| **Durak hatası** | "İneceğin durak" bildiriminin gerçek durağa göre erken/geç kalan durak sayısı |

## Cihaz üzerinde gecikme kaydı

Uygulama benchmark modunda her aşama için bir JSONL satırı yazar
(şema: [`templates/latency_event.schema.json`](templates/latency_event.schema.json)).
Aşama adları Kotlin'deki `PipelineStage` enum'uyla birebir aynıdır.
P95 hesabı her iki tarafta da nearest-rank ile yapılır
(Kotlin `LatencyStats`, Python `numpy.percentile(..., method="inverted_cdf")`).

## Sonuç şablonları

- [`templates/results_detection.csv`](templates/results_detection.csv): tespit + derinlik + gecikme
- [`templates/results_ocr.csv`](templates/results_ocr.csv): hat numarası OCR

Ham çıktılar `benchmark/results/raw/` altına yazılır (git'e girmez). Özet tablolar
`benchmark/results/` altına commit'lenir.
