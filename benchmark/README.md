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
| Semantik model (ön işleme dahil) | `SEGMENTATION_STARTED` → `SEGMENTATION_FINISHED` |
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

## G01: Tekrarlanabilir deney kaydı (JSONL v2)

Her debug oturumu `SESSION_STARTED` ile cihaz, Android sürümü, derleme commit'i,
`source_dirty`, APK kimliği/sürümü/flavor, ONNX Runtime sürümü/CPU iş parçacıkları,
kamera kaynağı ve seçilen modellerin dosya adı/SHA-256/NCHW girdi boyutunu yazar.
Özetler paket içindeki `models.json` değerleridir; model yükleyicisi çalıştırmadan
önce dosyayı bu özetle doğrular. Seçim kaydı başarılı model yüklemesini kanıtlamaz;
başlatma hatalarını da incele. ARCore derinliği `ARCORE`, kapalı hesap `DISABLED`
olarak işaretlenir. Model/kamera/derinlik seçimi değişince yeni oturum açılır.

Sahne koşullarını deneyi yapan kişi girmelidir. Deneyden önce
[`templates/benchmark-session.json`](templates/benchmark-session.json) dosyasındaki
örnekleri gerçek bilgilerle değiştir: `scene_id`, `lighting`, `camera_height_cm`,
`image_orientation` (portrait/landscape ve gerekiyorsa açı), `distance_m`
(şerit metre referansı; uygulama tahmini değildir), `thermal_state`
(`COLD_START` veya `WARMED`). Ölçülmeyen alanlara `UNKNOWN` yaz. Soğuk başlangıç
uygulama/model ilk yüklemesini, ısınmış çalışma önceki çıkarımlar sonrasını ifade
eder; ısınma süresini sahne kimliğine veya deney notuna ekle.

Depo kökünde, algılamayı başlatmadan önce dosyayı debug uygulamasına koy:

```powershell
$adb = "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
& $adb push .\benchmark\templates\benchmark-session.json /data/local/tmp/benchmark-session.json
& $adb shell run-as com.gormeasistani mkdir -p files
& $adb shell run-as com.gormeasistani cp /data/local/tmp/benchmark-session.json files/benchmark-session.json
```

Birden çok cihaz bağlıysa her adb çağrısına `-s SERI_NO` ekle. TÜBİTAK flavor
paketi `com.gormeasistani.tubitak` olur. Dosya kalıcıdır: **her deneyden önce
güncelle**, sonra algılamayı yeniden başlat. Oturum içinde sahne/ışık/yükseklik/
yön/mesafe değişirse yeni oturum aç. Dosya yok/bozuk veya alan boşsa `UNKNOWN`
yazılır; engel uyarısı engellenmez. `missing_metadata` boş olmayan oturumlar tam
bağlamlı karşılaştırmaya uygun sayılmaz. `source_dirty=true`, commit dışında
izlenen dosyalarda yerel değişiklik olduğunu belirtir. Karşılaştırma APK'sını
temiz commit'ten üret; izlenmeyen kaynak dosyalarını derlemeden önce commit'le.

`GUIDANCE_EMITTED`, kararı akışa teslim etmeden önce oturum içinde benzersiz
`decision_id` ile kaydeder. Kare, derinlik, watchdog ve uygulama hata kararları
aynı oturum sayacını kullanır. `DECISION_EVALUATED`, ses katmanına ulaşan kararda
aynı kimliği korur. Aynı kareden gelen ilk ve derinlik sonrası karar farklı
kimlik taşır. `guidance`, `stop_reason`, uyarıda `risk`/`direction` yazılır.
Ses sonucu aynı kimliği taşır:

- `AUDIO_REQUESTED`: kabul edilen ilk kanal `audio_channel=CUE/TTS`.
- `AUDIO_SUPPRESSED`: `filter_reason=SPEECH_BUSY`, `STOP_REPEAT_INTERVAL`,
  `MINIMUM_GAP` veya `REPEAT_INTERVAL`. Clear sessizdir; ses sonucu beklenmez.
- `AUDIO_UNAVAILABLE`: `failure_reason=NO_AUDIO_ACCEPTED`.
- Watchdog/kaynak kesintisi: `event_source=NON_FRAME`, `frame_ts_ns=null`.
  Anons sayaçlarına girer, analiz gecikmesine girmez.
- `ANALYSIS_FAILED`: tespit istisnası, eski kare, tespit kare uyuşmazlığı veya
  model/hat başlatma hatasının `failure_reason` kodu. Sayaç olay sayısıdır;
  aynı karede birden çok hata olabilir. Derinlik çağrısının istisnası
  `DEPTH_ESTIMATION_EXCEPTION`, boş sonucu `DEPTH_ESTIMATE_UNAVAILABLE` olarak
  kare kimliği ve `depth_provider` ile kaydedilir. Kayıtlı kare, ortak ARCore
  derinliği ve arka plan çıkarımı aynı yolu kullanır. Normal coroutine iptali
  başarısızlık sayılmaz.

Özet `metadata`, `missing_metadata`, karar/StopAndScan/filtre/hata dağılımları ve
şu sayaçları içerir:

| Alan | Anlamı |
|---|---|
| `n_analysis_failed`, `n_audio_unavailable` | Başarısız işlem/ses sonucu olayları |
| `n_incomplete_analysis_frames` | Analizi başlamış ama `GUIDANCE_EMITTED` yok |
| `n_produced_decisions` | Üretim kaydında kimliği bulunan karar |
| `n_decisions_without_evaluation` | Üretilmiş fakat ses katmanına teslim/değerlendirme kaydı olmayan karar (Clear dahil) |
| `n_decisions_without_audio_outcome` | Üretilen veya değerlendirilen kararlardan Clear dışında ses sonucu bulunmayanlar |
| `n_audio_outcomes_without_decision` | Karar kimliğiyle eşleşmeyen ses sonucu |
| `n_frames_with_multiple_decisions` | Birden fazla üretilen veya değerlendirilen kararı olan kare |
| `n_non_frame_decisions` | Kare dışı karar |
| `n_events_without_analysis_start` | Karar, ses sonucu ve hata olaylarından analizle eşleşmeyenler |
| `n_audio_requests_without_analysis_start` | Analizle eşleşmeyen ses istekleri |
| `n_metadata_conflicts` | İlk oturum başlangıcıyla çakışan sonraki başlangıçlar |
| `session_ended` | Kapanış satırı var mı? |

Eşleşmeyen olaylar beklenen kare dışı olayları da kapsar; her biri hata değildir.
Kapanış satırı yokluğu kesilmiş Logcat ile uygulama çökmesini ayırt etmez.
Eski kayıtlarda bulunmayan nedenler `UNKNOWN`, bağlam alanları eksik raporlanır.
Karar dağılımları ve aynı karede çoklu karar sayısı, üretim ve değerlendirme
kayıtlarını kimlikle birleştirir; bir karar iki kez sayılmaz. `n_decisions` ses
katmanında değerlendirilen karar sayısı olarak kalır. Üretilip teslim edilmeyen
kararlar, normal oturum iptalinde de oluşabilir; ses verilmiş gibi yorumlanmaz.
Önceki v1/v2 kayıtlarında kimlikli üretim olayı bulunmayabilir: yeni üretim ve
teslim kaybı sayaçları yalnızca mevcut kimlikli üretim kayıtlarına dayanır.
`DepthStatus` durumlarının tamamı ayrıca sayılmaz; derinlik çağrısının istisna
ve boş sonuçları başarısızlık dağılımında yer alır.

P95 tanımı korunur: kare başına kabul edilen **ilk** ses isteği. Karar sayaçları
ayrı kalır. Yinelenen aşamalarda en erken zaman alınır, oturumlar sıralanır,
eşit en yavaş örneklerde küçük kare kimliği seçilir. Aynı kayıt yeniden
özetlendiğinde aynı JSON üretilir; satır sırası değişse de sonuç değişmez.
Tekrarlanan satırlar olay sayaçlarına tekrar girer; kayıt birleştirirken aynı
veriyi iki kez ekleme. JSONL v1 okumaya devam edilir.

## Sonuç şablonları

- [İlk cihaz gecikme ölçümü](results/latency-baseline.md)
- [Cihazda aşama ölçümü · 18 Kasım 2026](results/latency-phases-2026-11-18.md)
- [Kamera akışı ve ses tekrarları · 20 Kasım 2026](results/camera-flow-2026-11-20.md)
- [Derinlik açık/kapalı ilk karşılaştırma · 20 Kasım 2026](results/depth-comparison-2026-11-20.md)
- [`templates/results_detection.csv`](templates/results_detection.csv): tespit + derinlik + gecikme
- [`templates/results_ocr.csv`](templates/results_ocr.csv): hat numarası OCR

Ham çıktılar `benchmark/results/raw/` altına yazılır (git'e girmez). Özet tablolar
`benchmark/results/` altına commit'lenir.
