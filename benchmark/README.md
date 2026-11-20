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
| **Analizden ses isteğine P95** | `FRAME_ANALYSIS_STARTED` → `AUDIO_REQUESTED` süresinin 95. yüzdeliği (nearest-rank). Örnek sayısı, filtrelenen ve istek kabul edilmeyen uyarı sayılarıyla birlikte raporlanır |
| **FPS / batarya** | Sürekli çalışmada ortalama FPS ve 30 dakikadaki batarya yüzdesi düşüşü |
| **OCR doğruluğu** | Hat numarasının tam eşleşme oranı (ilk okunduğu mesafe ile birlikte) |
| **Durak hatası** | "İneceğin durak" bildiriminin gerçek durağa göre erken/geç kalan durak sayısı |

## Cihaz üzerinde gecikme kaydı

Debug uygulamasında algılama her başlatıldığında yeni bir `run_id` oluşturulur. JSONL
olayları `PerceptionLatency` etiketiyle Logcat'e yazılır
([şema](templates/latency_event.schema.json)).

KameraX analiz callback'i girişinde `System.nanoTime()` ile alınan damga kare
kimliğidir (`frame_ts_ns`). Tespit, risk kararı ve ses katmanı aynı kimliği taşır
ve aşama zamanları aynı monoton saatten alınır. Ölçüm **analizden ses isteğine**
geçen süredir. Sensörden callback'e ve istekten duyulan sese geçen süreler için
ayrı cihaz ölçümü gerekir.

- `AUDIO_REQUESTED` SoundPool veya TTS'nin kabul ettiği ilk çağrının zamanıdır.
- `AUDIO_SUPPRESSED` tekrar/asgari aralık filtresi veya devam eden konuşma nedeniyle atlanan uyarıdır.
- `AUDIO_UNAVAILABLE` ses isteği kabul edilmeyen uyarıdır.
- `Clear` için ses sonucu yazılmaz. Kamerasızlık gibi kareye bağlı olmayan
  uyarılar ses sonucu sayısına girer. P95 için eşleşen analiz başlangıcı gerekir.

Cihazı USB hata ayıklaması açıkken bağla. Android Studio'dan `bitirmeDebug`
sürümünü kur veya `android/` içinden `./gradlew.bat installBitirmeDebug` çalıştır.
PowerShell'i depo kökünde aç. `Get-Location` çıktısının `bitirme_projesi`
ile bittiğini kontrol et ve kaydı başlat.

```powershell
New-Item -ItemType Directory -Force .\benchmark\results\raw | Out-Null
$adb = "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
& $adb logcat -v raw -T 1 -s PerceptionLatency:I '*:S' |
    Set-Content -Encoding UTF8 .\benchmark\results\raw\latency-phases.jsonl
```

Uygulamada algılamayı aç, birkaç uyarı üret ve kaydı Ctrl+C ile durdur.
Sonra aynı konumda özeti çalıştır.

```powershell
python .\benchmark\summarize_latency.py .\benchmark\results\raw\latency-phases.jsonl
```

Dosya bulunamazsa kayıt komutunu tekrar başlat ve kayıt açıkken uygulamada
algılamayı aç. Özet her oturumda kare başına kabul edilen ilk isteği P95'e
alır. Ses sonucu sayaçları uyarı başınadır. Sıfır eşleşmede P95 boş kalır.

Yeni kayıtlar tespit öncesi ve sırasındaki süreleri ayrı gösterir.

| Ölçüm | Aşamalar |
|---|---|
| Kamera piksel kopyası | `FRAME_ANALYSIS_STARTED` → `FRAME_READY` |
| Kare bekleme | `FRAME_READY` → `DETECTION_STARTED` |
| Görüntü hazırlama (bitmap, döndürme, model girdisi) | `DETECTION_STARTED` → `MODEL_INFERENCE_STARTED` |
| ONNX Runtime model çıkarımı | `MODEL_INFERENCE_STARTED` → `MODEL_INFERENCE_FINISHED` |
| Çıktı işleme ve tespit sonucunu döndürme | `MODEL_INFERENCE_FINISHED` → `INFERENCE_DONE` |

`detection_phases` her aşamanın eşleşen kare sayısını ve P95'ini verir.
`slowest_audio_request_detection_phases_ms` en yavaş ses isteğinin geldiği
karedeki aşama sürelerini gösterir. Bir aşama tamamlanmadıysa değeri `null` olur.
Eski kayıtlar ses isteği P95'i için okunabilir, yeni aşama alanları boş kalır.

Kamera kaynağı her tamamlanan piksel kopyası için `CAMERA_FRAME_AVAILABLE`
yazar. Oturumun ortak kayıtçısı kamera kaynağına da bağlanır. Bu olay, tespitin
seçmediği kareleri de içerir. `camera_flow` alanında hazır kare sayısı,
tespite alınmayan kare sayısı, tespit başlarken daha yeni hazır kare bulunan
seçim sayısı ve callback aralığının P95'i yer alır.
Oturum sonunda tespit bekleyen kareler de tespite alınmayan sayısına girer.
Kamera kaydı bulunmayan eski oturumlarda bu alan boş kalır.
Daha yeni karenin hazır olması, tespitin onu tüketebildiğini tek başına kanıtlamaz.
Kayıt ve akışa yayın arasındaki süre de bu karşılaştırmaya dahildir.

Özet hesabının eski kayıtlarla uyumu ve kare seçimi karşılaştırması için depo
kökünde `python -m unittest discover -s benchmark -p test_summarize_latency.py`
çalıştırılır.

### Derinlik hesabının yükünü karşılaştırma

Debug ekrandaki “Derinlik karşılaştırması” düğmesi arka plan derinlik hesabını
açıp kapatır. Kapalıyken derinlik modeli oluşturulmaz ve çalıştırılmaz.
ADR 0007 sonrasında desteklenen cihazda açık seçenek ortak ARCore kamera
ve mesafe akışını seçer. Bu oturumlar `-depth-arcore` ile işaretlenir.
Önceki ONNX açık/kapalı deneyleriyle kaynak farkı belirtilerek karşılaştırılmalıdır.
Ekranda “Derinlik hesabı kapalı” görünür. Seçim değişince yeni ölçüm oturumu
başlar. Oturum kimliği `-depth-on` veya `-depth-off` ile biter.

Önce aynı sahne ve tespit modeliyle hesap açıkken yaklaşık bir dakika kayıt al.
Sonra model ve sahneyi koruyup derinlik hesabını kapatarak bir dakika daha dene.
Her iki oturumun kare bekleme ve model çıkarımı P95'lerini, ses örneği sayılarını
ve başlangıç yükünü birlikte değerlendir. Metre tahminlerinin doğrulanması bekliyor.

## Sonuç şablonları

- [İlk cihaz gecikme ölçümü](results/latency-baseline.md)
- [Cihazda aşama ölçümü · 18 Kasım 2026](results/latency-phases-2026-11-18.md)
- [Kamera akışı ve ses tekrarları · 20 Kasım 2026](results/camera-flow-2026-11-20.md)
- [Derinlik açık/kapalı ilk karşılaştırma · 20 Kasım 2026](results/depth-comparison-2026-11-20.md)
- [`templates/results_detection.csv`](templates/results_detection.csv): tespit + derinlik + gecikme
- [`templates/results_ocr.csv`](templates/results_ocr.csv): hat numarası OCR

Ham çıktılar `benchmark/results/raw/` altına yazılır (git'e girmez). Özet tablolar
`benchmark/results/` altına commit'lenir.
