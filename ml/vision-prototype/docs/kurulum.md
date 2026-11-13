# Kurulum kaydı — 25 Ekim 2026

## Ortam

- Windows; Python 3.12.6, proje içindeki `.venv`.
- NVIDIA GeForce RTX 4070 Laptop GPU; `nvidia-smi` 8188 MiB bellek bildiriyor.
- NVIDIA sürücüsü: 610.47.
- PyTorch: 2.11.0+cu128; torchvision: 0.26.0+cu128; CUDA runtime: 12.8.
- Ultralytics ve Transformers sürümleri `requirements.txt` içinde sabitlenmiştir.
- Makineye özgü ayrıntılar `reports/environment.json` içinde tutulur.

CUDA için resmî PyTorch cu128 indeksindeki eşleşen torch/torchvision paketleri seçildi.
Sürücünün numarasına bakmakla yetinilmedi: GPU'da gerçek matris çarpımı yapıldı.
Global Python ve NVIDIA sürücüsü değiştirilmedi; ayrıca CUDA Toolkit yüklenmedi.
Transformers 4.57.6 seçimi, model kartındaki API ile sade başlangıç yapmak içindir;
sonraki ana sürüme geçiş bu deney için gerekli değildir.

## İndirmeler

| Dosya | İndirme boyutu |
| --- | ---: |
| Windows CUDA PyTorch wheel | Yaklaşık 2753,2 MB |
| torchvision wheel | Yaklaşık 9,6 MB |
| YOLO26n ağırlıkları | 5.544.453 bayt |
| Depth Anything ağırlıkları | 99.173.660 bayt |

Bunlara OpenCV, Transformers ve diğer Python bağımlılıkları eklenir.
Kurulu dosyalar sıkıştırılmış indirmelerden daha fazla yer kaplar; pip ayrıca önbellek tutabilir.
Model dosyalarının her biri kaydedilen boyut ve SHA-256 özetiyle doğrulanır.

## Doğrulama komutları

```powershell
.\.venv\Scripts\python.exe -m pip check
.\.venv\Scripts\python.exe scripts/check_environment.py
.\.venv\Scripts\python.exe scripts/prepare_models.py --verify-only
.\.venv\Scripts\python.exe scripts/prepare_sample.py
.\.venv\Scripts\python.exe scripts/detect.py data/images/bus.jpg
.\.venv\Scripts\python.exe scripts/depth.py data/images/bus.jpg
.\.venv\Scripts\python.exe scripts/verify_outputs.py
```

## Gerçek çalıştırma sonuçları

Kurulum ve ilk örnek testleri tamamlandı:

- `pip check`: paket uyumsuzluğu bulunmadı.
- CUDA matris çarpımı, CPU referansıyla tolerans dahilinde eşleşti.
- `torchvision.ops.nms` GPU testi geçti.
- Dört model/ayar dosyasının SHA-256 ve boyut kontrolleri geçti.
- YOLO26n: örnek fotoğrafta 1 otobüs ve 4 kişi tespit edildi.
- Derinlik: modelin metrik ve `max_depth=80` yapılandırması doğrulandı;
  ham çıktı 686 × 518, fotoğrafa hizalanmış çıktı 1080 × 810 (yükseklik × genişlik).
- Çıktı biçimi, iki modelin aynı girdiyi kullanması, GPU aygıtı, kutu sınırları,
  float32 derinliğin korunması ve örnek piksel değerlerini içeren 10 kontrol geçti.
- Her iki çıktı görseli açılarak incelendi.

Isınma sonrası **üç tekrarın** başlangıç ölçümleri:

| Ölçüm | YOLO26n | Metrik derinlik |
| --- | ---: | ---: |
| Model yükleme | 112 ms | 170 ms |
| İlk çıkarım çağrısı | 6272 ms | 277 ms |
| Isınma sonrası toplam çağrı ortalaması | 15,2 ms | 53,7 ms |
| Modelin kendi çıkarım süresi ortalaması | 9,4 ms | 31,8 ms |
| Ölçüm sırasındaki tepe PyTorch CUDA tahsisi | 72,3 MB | 256,5 MB |

Bu bellek sayıları yalnızca PyTorch'un tahsis ettiği tensor belleğidir; bütün süreç/GPU belleği değildir.
İlk YOLO çağrısı ek kütüphane hazırlığı ve ısınma içerir; yalnızca sinir ağı süresi değildir.
Görüntü okuma, çıktı kaydı ve model yükleme, tekrarların toplam çağrı sürelerine dahil değildir.
Bu tablo mobil performans veya doğruluk sonucu olarak kullanılamaz.

Doğrulanan sonuç klasörleri:

- `outputs/yolo/bus_20261025T174932_437874Z/`
- `outputs/depth/bus_20261025T174910_431576Z/`

İlk YOLO çalıştırmasında yeni Ultralytics sürümü `half=False` için kullanımdan kaldırma
uyarısı verdi. Aynı FP32 davranışı için güncel `quantize=32` seçeneğine geçildi ve YOLO
yeniden çalıştırıldı; uyarı giderildi. Bu ayar model ağırlıklarını dönüştürmez.

## Sınırlar ve sorun giderme

- Paketlerin ilk kurulumu ve ilk import işlemleri, büyük CUDA kütüphaneleri nedeniyle zaman alabilir.
- Python terminal çıktısı Türkçe yolları korumak için UTF-8'e ayarlanır; JSON dosyaları da UTF-8 yazılır.
- CUDA yoksa program hata verir. CPU üzerinde çalışıp GPU testi başarılıymış gibi görünmez.
- Model indirmesi başarısız olursa ilgili dosya ve hata raporlanır; kısmi dosya gerçek model adıyla kullanılmaz.
- Örnek fotoğrafın gerçek mesafe etiketi yoktur. Kurulumun başarılı olması, derinlik doğruluğunun kanıtı değildir.
- İlk aşama Windows masaüstünde doğrulandı. Sonraki Android çalışması [mobil.md](mobil.md) içinde;
  POCO X6 Pro hız ve bellek ölçümü henüz yapılmadı.
- Segmentasyon, ses veya navigasyon geliştirilmedi. Android 0.2.0'da kutu içi derinlik
  eşleştirmesi eklendi; fiziksel mesafe doğruluğu henüz doğrulanmadı.

## 28 Ekim 2026 — Masaüstü arayüzü

Fotoğraf/video seçimi, ayrı YOLO ve metrik derinlik görselleri, piksele tıklayıp derinlik inceleme,
ilerleme, durdurma ve sonuç dosyalarını açma eklendi. Önceki komut satırı betikleri korunuyor.
Arayüzdeki model durumu varsayılan bir etiket değildir; dosya boyutu ve SHA-256 ile kontrol edilir.
İki modelin dosyaları bu tarihte yeniden doğrulandı; Depth Anything eksik değildi.

Gerçek RTX 4070 üzerinde altı bütünleşme testi geçti:

- İki modelin dosyaları ve CUDA hesaplaması.
- Aynı fotoğrafta iki model, PNG ve float32 derinlik dosyaları.
- Dört karelik yerel test videosunda iki model, MP4'lerin yeniden açılması, FPS/kare sayısı,
  kare başına kayıtlar ve isteğe bağlı ham derinlik dosyaları.
- İlk kareden sonra iptal; tamamlanan video karesinin yeniden açılması.
- Eksik dosya, bozuk video ve boş model seçimi hataları.
- Depth Anything'in tek başına çalıştırılması.

Test videosu `bus.jpg` fotoğrafının tekrarından üretilmiştir; hareketli saha videosu doğruluğu ölçülmedi.
Arayüz, model çıkarımını worker'da yapar; Tk işlemleri yalnızca ana iş parçacığındadır.
Sonuç kayıtları `reports/interface_tests/` altındadır. GPU bulunmazsa arayüz açıkça CPU gösterir;
eski komut satırı GPU kontrolünün zorunlu CUDA davranışı değişmemiştir.

## 28 Ekim 2026 — Android kamera prototipi

YOLO26n 320×320 ve metrik derinlik 252×336 ONNX modellerine aktarıldı. Aynı girdide PyTorch
ve ONNX karşılaştırmaları geçti. CameraX/ONNX Runtime kullanan yerel Android uygulaması ve
yaklaşık 134 MB APK hazırlandı; beş birim testi geçti, Android Lint sıfır hata bildirdi.
APK içindeki ağırlıkların özetleri ve imza/hizalama kontrolleri `reports/android-package.json` içinde.

USB üzerinden bağlı telefon bulunmadığından POCO'da kurulum, gerçek model süreleri ve canlı
kamera denemesi henüz yapılmadı. Bu sürüm CPU kullanır; GPU/NPU hızlandırması etkin değildir.
Uygulamanın kullanımı ve ölçüm planı [mobil.md](mobil.md) içinde.

## 29 Ekim 2026 — Telefona kurulum ve ilk ölçüm

POCO X6 Pro'ya (2311DRK48G, Android 15) APK başarıyla kuruldu ve açıldı.
Ana uygulamadaki `Cihazı ölç` ile 30 tekrar/model tamamlandı; iki sayısal model kontrolü geçti.
Yalnızca çıkarım ortalamaları YOLO için 35,9 ms, derinlik için 483,2 ms.

Derinlik açık 21,815 saniyelik kamera raporunda 231 güncel sonuç, 10,59 analiz/sn;
analiz başlangıcından arayüz güncellemesine ortalama 90,4 ms / P95 103 ms ölçüldü.
Ayrı test APK'sının kurulumu telefon tarafından reddedildi; instrumentation testi çalıştırılmadı.
Ham raporlar `reports/android-live/reports/` altında; kapsam ve sınırlar [mobil.md](mobil.md) içinde.
