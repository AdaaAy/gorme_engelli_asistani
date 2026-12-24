# Görme Engelliler İçin Asistan — Masaüstü ve Android

**Yeni mobil deney 0.4.0:** YOLOE (97 sabit sınıf istemi) ve YOLO26n arasında seçim,
üç modelin ayrı cihaz ölçümü. [Kurulum, deneme sırası ve sınırlar](docs/mobil-0.4.md).
Aşağıdaki 0.3.0 ölçümleri geçmiş sürüme aittir.

Projede iki kullanım vardır: bilgisayarda fotoğraf/video inceleme ve Android'de canlı kamera.
Ana akışta YOLO26n ve **Depth Anything V2 Metric Outdoor Small** kullanılır.
Masaüstünde kutular ve derinlik ayrı gösterilir. Android'de her nesne kutusunun iç bölgesine
ait tahmini mesafe kutunun üzerinde gösterilir. Güvenli geçiş veya navigasyon henüz yoktur.

## Bilgisayarda modelleri karşılaştırmak için

Masaüstündeki **Model Karşılaştırma** kısayolunu veya **Karsilastirma Ac.vbs** dosyasını aç.
Birden fazla fotoğraf/video ekle, modelleri seç, **Karşılaştırmayı başlat** düğmesine bas.
Sonuç A/B listeleriyle aynı kareyi yan yana incele; kaçırılan nesne ve yanlış tespit notlarını kaydet.

Hazır paket: **YOLO26n, YOLOE-26n, DEIMv2-N, RF-DETR Nano**, zemin için **PIDNet-S / SegFormer-B0**,
mesafe kontrolü için mevcut **Depth Anything V2**. Süreler bilgisayarda ölçülür; telefon hızı veya
otomatik doğruluk puanı değildir. Video karşılaştırması örneklenmiş kareler üzerindedir.

**[Kullanım ve yarınki çekim rehberi](docs/karsilastirma.md)** · tarayıcıda açılabilen sürüm: `docs/karsilastirma.html`.
Sonuçlar `outputs/karsilastirma/` altına HTML, CSV, görsel ve JSON olarak kaydedilir.
Tekrar kurulum: `powershell -ExecutionPolicy Bypass -File scripts/setup_comparison.ps1`.
Yeni bağımlılıklar `.venv-comparison` içinde; mevcut `.venv` ve APK korunur.

## Telefonda kullanmak için

Android kamera uygulaması `android/` klasöründedir. Modeller telefonun içinde, internet gerekmeden
çalışacak şekilde APK'ya eklenir. İlk sürüm CPU kullanır; GPU/NPU hızlandırması henüz etkin değildir.

1. `dist/Gorme-Asistani-debug.apk` dosyasını telefona yükle. USB hata ayıklama açık ve telefon
   bilgisayara bağlıysa proje klasöründeki **Telefona Kur.cmd** dosyasını açabilirsin.
2. Telefonda **Görme Asistanı → Cihazı ölç** ile iki modelin cihazdaki süresini gör.
3. **Kamerayı aç** ile canlı denemeye başla. Ekran analiz/saniye ve gecikmeyi gösterir.

**0.3.0 hız düzeltmesi:** YOLO, derinlik modelinin bitmesini beklemeden kutuları günceller.
Mesafe arka planda daha seyrek hesaplanır; aynı sınıftaki kutular tekil olarak eşleştirilebiliyor
ve yeterince sabit kalıyorsa önceki karede hesaplanan tahmin yaşıyla birlikte gösterilir.
Eşleşme/hareket belirsizliğinde veya 1,5 saniyeden eski sonuçta metre gizlenir.
Bu basit kutu eşleme, nesne kimliğini kesin doğrulayan bir takip yöntemi değildir.
**0.3.0 telefonda henüz ölçülmedi;** derleme, 22 birim testi ve APK bütünlük kontrolü geçti.
Önceki **0.2.0** sürümünde iki sonuç birlikte beklendiği için **1,30 analiz/sn**, **593 ms**
ortalama analiz→arayüz gecikmesi ölçülmüştü. Yeni sürümün hızını bu sayılarla karıştırmayın.
Önceki 0.1.0 sürümündeki 10,6 analiz/sn değeri, nesneye mesafe atanmayan farklı işleyişe aittir.
Bu kısa denemeler uzun süreli ısınma, pil veya gerçek metre doğruluğu testi değildir.
Mevcut model dış ortam modelidir; iç ortam modeli bu sürüme eklenmedi.
Kullanım, ölçüm kapsamı ve geliştirme adımları: [mobil.md](docs/mobil.md).
Kapsamı genişletmek için güncel araştırma: [38 model/yaklaşımın karşılaştırması](docs/model-arastirmasi-2026-10-29.md).
Kısa deney sırası: [model-yol-haritasi.md](docs/model-yol-haritasi.md).

## Bilgisayarda fotoğraf/video kullanımı

1. Bu bilgisayarda masaüstüne eklenen **Görme Asistanı** kısayoluna çift tıkla.
   Alternatif: proje klasöründeki **`Asistani Ac.vbs`** veya **`Baslat.cmd`** dosyasını aç.
2. **Fotoğraf / video seç** düğmesinden bilgisayarındaki dosyayı seç. Dosyayı proje klasörüne kopyalamak gerekmez.
3. **Nesneleri bul**, **Derinliği göster** veya **İkisini ayrı ayrı göster** seçeneğini seç.
4. **İncelemeyi başlat** düğmesine bas.

Solda seçtiğin görüntü, ortada YOLO'nun nesne kutuları, sağda Depth Anything'in derinlik haritası görünür.
Derinlik görüntüsünde bir noktaya tıklamak o pikselin **tahmini** metre değerini gösterir.
Fotoğrafın ham derinlik sayıları otomatik saklanır. **Sonuç klasörünü aç** ile dosyalara ulaşabilirsin.

**Depth Anything kuruludur:** `models/depth-anything-v2-metric-outdoor-small/` içinde yaklaşık 99 MB
model ağırlığı ve ayarları bulunur. Önceden yalnızca komut satırından çalışıyordu.
Arayüz açılırken iki modelin dosyaları gerçekten kontrol edilir; altta “kurulu” veya “dosya eksik / bozuk” yazar.
Eksik dosyalar için **Model dosyalarını onar** düğmesi resmî kaynaklardan yaklaşık 105 MB'a kadar indirme yapar.
GPU kullanılamıyorsa CPU kullanımı ekranda açıkça belirtilir; işlem daha yavaş olabilir.

### Video nasıl çalışır?

- MP4, MOV, AVI, MKV, M4V ve WebM dosyaları desteklenen codec'lerle açılır.
- Bütün okunabilir kareler sırayla işlenir. İlerleme ve geçerli kare ekranda görünür.
- `yolo.mp4` ve/veya `depth.mp4` oluşur. İşlemden sonra **Nesne videosunu aç / Derinlik videosunu aç** düğmeleriyle oynatılır.
- Sonuç videoları **sessizdir**. Uzun kenar en fazla 960 piksele küçültülür; kaynak dosya değiştirilmez.
- Çıktı kaynak videonun bildirilen kare hızını kullanır. Değişken kare süreleri korunmaz.
- **Durdur** tamamlanan kareleri kaydeder. Pencere işlem sırasında kapatılırsa video yazıcısı kapatıldıktan sonra çıkılır.
- **İsteğe bağlı ayarlar** içinde nesne eşiği ve videonun ham derinlik dizilerini kaydetme seçeneği vardır.
  Video için ham diziler varsayılan olarak kapalıdır; uzun dosyalarda çok fazla disk alanı tüketebilir.
- Sonuçlar `outputs/arayuz/` altında her denemeye özel bir klasöre yazılır.
  `report.json` ayarları/durumu, `frames.jsonl` her karenin tespitlerini ve derinlik özetini içerir.
  Koordinatlar kaydedilen, boyutlandırılmış kareye aittir.

Arayüz için ek paket kurulmadı: Python'un Tkinter bileşeni, mevcut Pillow ve OpenCV kullanılır.
Teknik hata günlüğü `reports/arayuz.log` içindedir. Kurulumun çalıştığı ortam `.venv` olarak korunur.

## Hızlı başlangıç

### VS Code'dan çalıştırma

Proje klasörünü VS Code'da açın. Python, Pylance ve Python Debugger eklentileri bu bilgisayarda kurulu.
`Ctrl+Shift+D` ile **Çalıştır ve Hata Ayıkla** bölümünü açıp listeden
**0 - Fotoğraf ve video arayüzünü aç** seçin ve `F5` tuşuna basın.
Ayrı komut satırı örneği için **2 - YOLO26n (örnek fotoğraf)** seçilebilir.
Aynı listede GPU kontrolü ve metrik derinlik seçenekleri de bulunur.
Bu yapılandırmalar doğrudan projenin `.venv` Python'unu kullanır.
Kendi fotoğrafınızı seçmek için `.vscode/launch.json` içindeki `args` yolunu değiştirin.

### Terminalden çalıştırma

PowerShell'i proje klasöründe açın. Sanal ortamı etkinleştirmek zorunda değilsiniz;
aşağıdaki komutlar doğrudan projenin Python'unu kullanır.

```powershell
# 1. Python ve GPU kontrolü
.\.venv\Scripts\python.exe scripts/check_environment.py

# 2. İndirilen model dosyalarının bütünlüğü (internetsiz)
.\.venv\Scripts\python.exe scripts/prepare_models.py --verify-only

# 3. Kurulum örneğini hazırla
.\.venv\Scripts\python.exe scripts/prepare_sample.py

# 4. Önce nesne tespiti
.\.venv\Scripts\python.exe scripts/detect.py data/images/bus.jpg

# 5. Ayrı işlem olarak derinlik
.\.venv\Scripts\python.exe scripts/depth.py data/images/bus.jpg

# 6. Örnek çıktılarının biçimini ve GPU kullanımını doğrula
.\.venv\Scripts\python.exe scripts/verify_outputs.py
```

Kendi fotoğrafınız için `data/images/` içine dosyayı koyup her iki komutta yolu değiştirin:

```powershell
.\.venv\Scripts\python.exe scripts/detect.py "data/images/kaldirim.jpg" --confidence 0.35
.\.venv\Scripts\python.exe scripts/depth.py "data/images/kaldirim.jpg"
```

Fotoğraflar dışarı gönderilmez. Ağırlıklar ve paketler kurulduktan sonra bu iki çıkarım komutu
yerel dosyalarla çalışır. Kamera erişimi veya hesap/API anahtarı gerekmez. Model dosyası eksikse
önce `prepare_models.py` çalıştırılmalıdır; derinlik yüklemesinde `local_files_only=True` kullanılır.

## Çıktılar

Her çalıştırma yeni bir klasör oluşturur; eski sonuçların üstüne yazılmaz.

| Konum | İçerik |
| --- | --- |
| `outputs/yolo/<fotoğraf>_<zaman>/detections.jpg` | Kutular ve nesne sınıfları |
| Aynı klasörde `detections.json` | Confidence, orijinal görüntüde xyxy koordinatları, ayarlar, süreler |
| `outputs/depth/<fotoğraf>_<zaman>/depth_native_m.npy` | Modelin kendi çözünürlüğündeki ham float32 derinlik |
| Aynı klasörde `depth_m.npy` | Orijinal fotoğraf boyutuna bilinear yöntemle hizalanmış float32 derinlik |
| Aynı klasörde `depth_color.png` | 0–80 metre sabit ölçekle TURBO renkli görselleştirme |
| Aynı klasörde `depth.json` | Model sürümü, örnek piksel değerleri, ayarlar ve süreler |
| `reports/environment.json` | Kurulu sürümler, gerçek CUDA hesaplama testi |
| `reports/models.json` | Model dosyalarının boyut ve SHA-256 kontrolü |
| `reports/smoke_test.json` | Son örnek çıktı kontrolleri |

**Metre değerleri PNG'den okunmaz.** `depth_m.npy` içindeki `depth[y, x]` değeri kullanılır.
Telefon fotoğrafının EXIF yönü iki model için de düzeltilir; koordinatlar bu düzeltilmiş görüntüye aittir.
RGB renkleri derinlik sayıları değildir. Derinlik modelinin çıktısı bir tahmindir;
gerçek mesafe etiketi olmadan doğruluk yüzdesi verilemez.

## Temiz bilgisayarda yeniden kurulum

Gerekenler: Windows, Python 3.12 ve CUDA destekli NVIDIA GPU/sürücü.
Bu ilk kurulum GPU'yu zorunlu tutar; başarısızlıkta sessizce CPU'ya geçmez.

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install --upgrade pip
.\.venv\Scripts\python.exe -m pip install torch==2.11.0 torchvision==0.26.0 --index-url https://download.pytorch.org/whl/cu128
.\.venv\Scripts\python.exe -m pip install -r requirements-lock.txt -c constraints.txt
.\.venv\Scripts\python.exe -m pip check
.\.venv\Scripts\python.exe scripts/check_environment.py
.\.venv\Scripts\python.exe scripts/prepare_models.py
```

Alternatif olarak `scripts/setup.ps1` ortamı ve paketleri kurup GPU kontrolünü yapar;
model indirme komutu yine ayrıdır. PowerShell betik çalıştırmayı engelliyorsa yukarıdaki
tek tek komutları kullanabilirsiniz; sistemin execution policy ayarını değiştirmeniz gerekmez.

`requirements.txt` doğrudan bağımlılıkları, `requirements-lock.txt` doğrulanan ortamın tam
sürümlerini, `constraints.txt` CUDA PyTorch eşleşmesini tutar. PyTorch önce resmî CUDA
indeksinden kurulur. Bu hazır paketlerle çıkarım yapmak için ayrıca CUDA Toolkit kurmadık.
Global Python paketleri ve ekran kartı sürücüsü değiştirilmedi.

## Ölçümün anlamı

Her model için yükleme ve ilk çıkarım ayrı kaydedilir. Ardından bir ek ısınma ve varsayılan
üç tekrar yapılır. `--repeats 10` ile tekrar sayısı artırılabilir. GPU süreleri CUDA
senkronizasyonuyla ölçülür. JSON kayıtlarında hangi işlemlerin dahil olduğu belirtilir.

- YOLO aşama süreleri Ultralytics'in `result.speed` ölçümleridir; dıştaki `predict_total_ms`
  ek Python/API maliyetlerini de kapsar.
- Derinlik ön işlemesi GPU'ya aktarımı, son işlemesi boyutlandırmayı ve CPU'ya dönüşü içerir.
- Görselleştirme/kayıt ve model yükleme ayrı tutulur.
- Aynı GPU'da iki modeli eşzamanlı çalıştırmayın; ilk karşılaştırmada ayrı süreçler kullanın.
- Üç tekrar kurulum denemesi içindir; güvenilir P95 veya canlı kamera FPS ölçümü değildir.
- Masaüstü süreleri POCO X6 Pro performansını temsil etmez.

## Dosya düzeni ve öğrenme sırası

`scripts/check_environment.py` → `scripts/detect.py` → `scripts/depth.py` sırasıyla okuyun.
Küçük ortak dosya işlemleri `scripts/common.py` içinde. Başlangıç kavramları
[ilk-deney.md](docs/ilk-deney.md), kurulum sonucu ve sınırlar [kurulum.md](docs/kurulum.md) içinde.

`.venv`, model ağırlıkları, fotoğraflar, çıktı ve makine raporları Git'e eklenmez.
Model kaynağı, sabit sürümü ve dosya özetleri `models.lock.json` içinde kayıtlıdır.
Örnek `bus.jpg`, Ultralytics paketinin kendi test görselidir; sizin telefonunuzdan çekilmemiştir.
Dosyanın kaynağı ve özeti `reports/sample.json` içine yazılır.

Arayüz kodu `scripts/desktop_app.py`, fotoğraf/video işlemleri `scripts/media_runner.py` içindedir.
Gerçek model testleri `scripts/test_media_runner.py` ile çalıştırılır; fotoğraf, video,
Depth Anything tek başına, iptal ve bozuk dosya yollarını kapsar.

Bir sonraki doğrulama: telefonda kamera kutularının hizalamasını, derinlik açık/kapalı performans
farkını ve uzun kullanımda ısınmayı ölçmek. Sonra kendi dış ortam
fotoğraf ve videolarımızda kaçırılan nesneleri ve derinlik hatalarını değerlendirmek.

## Kaynaklar

- [PyTorch resmî CUDA kurulum eşleşmeleri](https://pytorch.org/get-started/previous-versions/)
- [Ultralytics kurulum](https://docs.ultralytics.com/quickstart/)
- [YOLO26 modelleri](https://docs.ultralytics.com/models/yolo26/)
- [Depth Anything V2 Metric Outdoor Small model kartı](https://huggingface.co/depth-anything/Depth-Anything-V2-Metric-Outdoor-Small-hf)
- [Metrik derinlik kaynak deposu](https://github.com/DepthAnything/Depth-Anything-V2/tree/main/metric_depth)

Kod ve ağırlıkların kullanım koşulları için ilgili kaynak projelerin lisanslarını esas alın.
