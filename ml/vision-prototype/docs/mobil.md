# Telefonda canlı kamera

Masaüstü arayüzü fotoğraf/video öğrenme aracıdır. Android uygulaması `android/` klasöründedir.
YOLO26n ve Depth Anything V2 Metric Outdoor Small, ONNX Runtime Android 1.22.0 ile cihazın
kendisinde çalışır. Uygulama internet izni istemez. Android 8+ / arm64 hedeflenmiştir.

## Kullanım

1. Hazırlanan `dist/Gorme-Asistani-debug.apk` dosyasını telefona yükle.
   USB hata ayıklama açıksa bilgisayarda `Telefona Kur.cmd` dosyası kurulumu yapar.
2. **Görme Asistanı** uygulamasını aç. İlk açılışta modeller doğrulanıp belleğe alınır.
3. Önce **Cihazı ölç** düğmesine bas. İki modelin gerçek telefon süresi ve P95 değeri görünür.
   Test aynı sayısal girdide Android çıktısını referansla da kontrol eder.
4. **Kamerayı aç** düğmesine bas ve kamera iznini ver.
5. YOLO kutuları canlı ön izleme üzerinde, derinlik haritası küçük ayrı bölümde gösterilir.
   **Nesne mesafeleri** açıkken her kutuda `Kişi · ≈ 2,4 m` biçiminde tahmin veya
   `mesafe belirsiz` görünür. Anahtarı kapatmak hızlı, yalnızca nesne tespitine geçer.
6. **Ölçüm raporunu paylaş** ile ölçümleri metin olarak dışarı alabilirsin.

## Ne hazırlandı?

- Kamera: CameraX 1.4.2, `STRATEGY_KEEP_ONLY_LATEST`. İşlenemeyen eski kareler birikmez.
- YOLO: 320 × 320 RGB letterbox, FP32 ONNX, NMS gerektirmeyen başlık, eşik 0.35.
- Derinlik: 252 genişlik × 336 yükseklik, RGB/ImageNet normalizasyonu, FP32 metrik ONNX.
  Bu ilk mobil çözünürlük bir performans tercihidir; saha doğruluğu henüz ölçülmedi.
- İki model ayrı worker ve ayrı ONNX oturumu kullanır; her model CPU'da iki iş parçacığı kullanır.
- 0.3.0'da YOLO kutuları derinliği beklemeden yayınlanır. Aynı anda en fazla bir derinlik işi
  vardır; işlenen bitmap'in kendi YOLO kutularıyla mesafe hesaplanır. Eski derinlik haritası
  yeni bir kutunun koordinatlarında tekrar örneklenmez. Uzun işlemde/ısınmada sıklık azaltılır.
- Hesaplanmış mesafe, sınıfı aynı ve iki yönde tekil IoU eşleşmesi olan bir kutu izine bağlanır.
  İz kaybolursa, görüntü boyutu değişirse, eşleşme belirsizleşirse ya da kaynak kutuya göre
  belirgin yer/boyut değişimi varsa mesafe geçersizleşir. Bu geometri tabanlı yöntem gerçek
  nesne kimliğini kanıtlamaz; örtüşen benzer nesnelerde veya görünüş değişiminde hata mümkündür.
- CameraX crop/rotation bilgisi uygulanır; tespit koordinatları ön izlemeye dönüştürülür.
- Her modda 750 ms'den eski nesne kutuları gizlenir. Mesafe kendi kaynak karesinden itibaren
  en fazla 1500 ms saklanır; bekleyen yeni sonuç eski değerin yaşını sıfırlamaz.
  Görüntüde mesafelerin gecikmeli olduğu ve en eski gösterilen değerin yaşı yazılıdır.
- Durdurma, arka plana geçiş ve ekran kapanışında kamera durur. Model oturumları başlamış
  çıkarımlar bittikten sonra kapanır.
- Ana ekranda gerçek analiz/saniye, işleme → ekran P95 ve derinlik yaşı görünür.
- Kamera durdurulduğunda canlı ölçüm otomatik kaydedilir. Rapor toplam süreyi, tamamlanan
  analizleri, ekrana ulaşan güncel sonuç sayısını ve en yüksek ısınma durumunu içerir.
- Güvenli yön, boş yol veya kesin metre uzaklığı kararı verilmez. Kutunun merkezdeki %40'lık
  genişlik/yükseklik bölgesinden medyan alınır. Az/geçersiz örnek veya çok dağınık derinlikte
  metre gösterilmez. Bu işlem nesne segmentasyonu değildir; kutudaki boşluk/örtüşme/arka plan
  ve modelin ortam uyumsuzluğu hâlâ yanlış sonuç üretebilir. `≈` bu nedenle korunur.

Bu sürüm CPU temel ölçümüdür. POCO'nun GPU/NPU'sunun kullanıldığı iddia edilmez.
Donanım hızlandırma/kuantizasyon kararları gerçek cihaz ölçümü ve doğruluk karşılaştırmasıyla verilmeli.

## Süreleri nasıl yorumlayacağız?

`Cihazı ölç`: kamera kapalı; önceden hazırlanmış tensörler; 3 ısınma ve 30 ölçüm/model.
Bu ölçüm yalnızca ONNX çıkarımını kapsar, kamera/RGB dönüşümü/ön işlemeyi kapsamaz.
İlk çağrı ayrıca kaydedilir. Gerçek cihaz raporu model adı, Android sürümü, backend,
iş parçacığı sayısı, bellek ve ısınma durumunu içerir.

Canlı ölçüm: son 120 örnekte model ön işleme + çıkarım + son işleme süreleri ve analiz
callback girişinden UI güncellemesine kadar olan süre kaydedilir. Sensörün pozlama süresi
ve callback öncesindeki kamera gecikmesi bu ölçüme dahil değildir. İlk çağrılar dahildir.
Kamera ön izlemesinin akıcılığı ile modelin saniyedeki analiz sayısı farklıdır.

RTX 4070'te önceki fotoğraf betikleri yaklaşık 15 ms YOLO ve 54 ms derinlik göstermişti.
Bu telefon tahmini değildir. Yeni küçük ONNX girdileri Windows i7-14700HX CPU'da 4 iş parçacığıyla
yalnızca çıkarım için yaklaşık 6.9 ms ve 81.6 ms ortalama verdi (10 tekrar).
Girdi/çalıştırma motoru/ölçüm kapsamı değiştiğinden bu iki deney doğrudan karşılaştırılamaz.
POCO üzerinde yapılan ilk gerçek ölçümler aşağıdadır; bilgisayar sayılarından türetilmemiştir.

## 29 Ekim 2026 — 0.1.0 ilk gerçek telefon ölçümü (eski işleyiş)

POCO X6 Pro (cihaz kodu 2311DRK48G), Android 15 / API 35; APK 0.1.0, ORT CPU,
model başına iki iş parçacığı, USB bağlı. Kurulum ve uygulamanın açılması başarılı.

Kullanıcı uygulamadaki `Cihazı ölç` düğmesini çalıştırdı. Üç ısınma sonrası 30 tekrar/model:

| Kamera kapalı, yalnızca çıkarım | Ortalama | P95 |
| --- | ---: | ---: |
| YOLO26n | 35,9 ms | 47,5 ms |
| Depth Anything Metric | 483,2 ms | 488,8 ms |

Her iki modelin sabit örnek girdide uygulama içi sayısal kontrolü geçti. Rapor:
`reports/android-live/reports/benchmark-1793273981854.json`.
İlk çağrı değerleri bu ölçüm oturumunun ilk çağrılarıdır; uygulama önceden kamera çalıştırdığı
için bunlar soğuk başlangıç süresi olarak yorumlanmamalıdır.

Telefondan alınan **21,815 saniyelik canlı kamera** kaydı; derinlik açık:

| Canlı ölçüm | Sonuç |
| --- | ---: |
| Tamamlanan / arayüze iletilen güncel sonuç | 231 / 231 |
| Oturum boyunca analiz hızı | 10,59 analiz/sn |
| YOLO ön işlem + çıkarım + son işlem, son 120 örnek | 65,4 ms ortalama / 74,1 ms P95 |
| Derinlik ön işlem + çıkarım + son işlem, 25 örnek | 561,2 ms ortalama / 586,5 ms P95 |
| Kamera karesini bitmap'e dönüştürme, son 120 örnek | 20,8 ms ortalama |
| Analiz callback girişinden arayüz güncellemesine, son 120 örnek | 90,4 ms ortalama / 103 ms P95 |
| Rapor anındaki süreç belleği (PSS) | yaklaşık 371 MiB |

Rapor: `reports/android-live/reports/live-1793273964618.json`.
İki modelin eşzamanlı çalışması ve ön/son işleme nedeniyle canlı süreler ayrı model testinden farklıdır.
Analiz/saniye, kamera ön izleme FPS'i değildir. Gecikme ölçümü sensör pozlamasını ve gerçek ekran
tarama/gösterim süresini kapsamaz. Derinlik daha seyrek güncellenir (bu kayıtta 25 işlem).
Android'in bildirdiği en yüksek ısıl kısıtlama seviyesi bu kısa oturumda 0'dı; bu, sıcaklık
derecesi veya uzun süre ısınmayacağına dair bir sonuç değildir.

Ayrı Android instrumentation test APK'sının kurulumu telefon tarafından
`INSTALL_FAILED_USER_RESTRICTED` ile reddedildi; bu test **çalıştırılmadı**.
Yukarıdaki başarılı kontroller ana uygulamanın kendi benchmark işlemine aittir.
Kutu hizalaması görsel olarak doğrulanmadı; gerçek mesafe doğruluğu, yürüyüşte performans,
10 dakikalık ısınma ve pil deneyi henüz yapılmadı.

## 29 Ekim 2026 — 0.2.0 nesne başına mesafe

Kullanıcının belirttiği `Merkez` değeri yalnızca tek piksele aitti. Yeni sürümde merkez sayısı
kaldırıldı; her kutu kendi iç bölgesindeki derinlikle, aynı kamera karesi üzerinde eşleştiriliyor.
Yeni APK telefona kuruldu ve masaüstündeki `Gorme-Asistani.apk` güncellendi.
Kullanıcı kutular üzerinde mesafelerin göründüğünü doğruladı.

- 12 JVM testi geçti. Yeni testler farklı karelerin eşlenmesini reddetme, iki ayrı nesnenin farklı
  mesafeleri, çözünürlük dönüşümü, kenar/arka plan, aykırı değer, karışık bölge, geçersiz ve küçük kutuları kapsar.
- Android Lint sıfır hata, 52 uyarı; APK imzası, model özetleri ve hizalama kontrolleri geçti.
- Telefonda `Cihazı ölç` içindeki iki model kontrolü ve gerçek Bitmap → iki model → nesne mesafesi
  denemesi geçti. Sayısal kontrol, fiziksel mesafe doğruluğu değildir.
- 29,231 saniyede 38 sonuç üretildi ve arayüze iletildi: **1,30 analiz/sn**.
- Analiz başlangıcından arayüze ortalama **593,4 ms**, P95 **684 ms**.
- Aynı kare üzerinde eşzamanlı model çalışmasında YOLO toplamı ortalama 70,7 ms,
  derinlik toplamı 530,7 ms. Kamera dönüşümü ortalama 28,0 ms.
- Kamera kapalı 30 tekrarlık testte YOLO çıkarımı 33,5 ms, derinlik çıkarımı 482,2 ms.

Kaynaklar: `reports/android-live/reports/live-1793274768825.json` ve
`reports/android-live/reports/benchmark-1793274786565.json`.
Kamera ön izlemesi bu analiz hızından bağımsızdır. Hızın önceki sürüme göre azalması,
her kutuya kendi karesinden mesafe eşlenmesinin CPU üzerindeki maliyetidir.

Son kayıtta TV için 19,2 m, koltuk için 7,5 m üretildi. Kullanıcı bunun oda içinde olduğunu
ve oda boyutunun en fazla yaklaşık 5 m olduğunu belirtti. Bu gözlem, değerleri gerçek mesafe
olarak kabul edemeyeceğimizi gösterir; tek tek ölçülmüş referanslar olmadığı için hata yüzdesi
hesaplanmadı. Mevcut ağırlık dış ortam için eğitilmiştir. Ortam uyumsuzluğu, küçültülmüş giriş
ve kutu içi örnekleme ayrı ayrı değerlendirilmelidir. Kullanıcının önceliği dış ortam olduğundan
iç ortam ağırlığı yüklenmedi; ağırlıklar bu güncellemede değiştirilmedi veya yeniden eğitilmedi.

## 0.3.0 — Derinliği beklemeyen nesne tespiti

Kullanıcının 0.2.0'daki yavaşlık bildirimi üzerine analiz worker'ındaki `Future.get()` beklemesi
kaldırıldı. YOLO güncel kutuları yayınlar ve kamera karesini serbest bırakır; derinlik ayrı worker'da
tek iş olarak çalışır. İki sonuç kendi kaynak karesinde eşleştirildikten sonra, yalnızca geçerli
kutu izlerinde tarihsel mesafe olarak gösterilir. Belirsiz/kaybolmuş izde `mesafe bekleniyor`
yazar. Model mesafesinin belirsizliği ile iz eşleme belirsizliği ayrı tutulur.

Derleme, 22 JVM testi, sıfır hatalı Android Lint (52 uyarı) ve APK imza/model/hizalama kontrolleri
geçti. Yeni 10 test; derinlik beklerken yeni tespit, iz kaybı, aynı sınıfta karışan kutular,
hareket edip geri dönme, zaman aşımı, sınıf/oturum/görüntü boyutu değişimi ve hareket eden
kutunun eski mesafeyi kaybetmesini kapsar. Telefon bağlı olmadığından bu sürümün gerçek
hız testi henüz yapılmadı. 0.2.0 veya 0.1.0 süreleri 0.3.0 ölçümü olarak kullanılamaz.

Canlı rapora `completed_depth_frames`, `depth_updates_per_second`, `depth_arrival_to_ui`,
`accepted_distance_updates` ve eşleme yöntemi eklendi. Ana `analyses_per_second` artık
YOLO kutu güncelleme hızını temsil eder; mesafe güncelleme hızı ayrıdır.

## Model güncellemesi ve iç/dış ortam seçimi

Hazır ağırlıklar değiştirilebilir veya ölçülü eğitim verisiyle ek eğitim yapılabilir. YOLO'nun
nesne etiketleri/kutuları ile derinlik eğitiminin metre cinsinden referansları farklı veri türleridir.
Normal uygulama kullanımı modelleri kendiliğinden yeniden eğitmez.

Depth Anything V2'nin metrik iç/dış ağırlıkları ayrıdır: iç ortam Hypersim, dış ortam Virtual KITTI 2
ile uyarlanmıştır. İç model gerekirse aynı uygulamaya eklenebilir. Önerilen ilk geçiş yöntemi,
kullanıcının İç/Dış seçmesidir; YOLO sabit kalır, yalnızca etkin derinlik oturumu değiştirilir,
geçiş sırasında eski mesafeler temizlenir. İki derinlik modelinin sonuçları doğrudan ortalanmaz.
Otomatik ortam seçimi ek bir sınıflandırma/karar ve geçiş kararlılığı çalışması gerektirir;
mevcut uygulamada yoktur. `max_depth` değerini azaltmak iç ortam modeline geçmek değildir.

Kaynaklar: [Depth Anything metrik modelleri ve ek eğitim](https://github.com/DepthAnything/Depth-Anything-V2/blob/main/metric_depth/README.md),
[YOLO özel veriyle eğitim](https://docs.ultralytics.com/modes/train/).

## Mobil aktarım doğrulaması

`scripts/export_mobile.py` sabit girdilerle ONNX dosyalarını üretir, ONNX denetimini çalıştırır
ve PyTorch referansıyla karşılaştırır. Güçlü YOLO kutuları bir giriş pikselinden küçük farkla
eşleşti; derinlik için tüm pikseller `rtol=0.002, atol=0.01 m` toleransını geçti.
Bu sayısal aktarım doğrulamasıdır; gerçek mesafe doğruluğu veya engel kaçırma testi değildir.

`android/app/src/main/assets/models.json` girdi/çıktı düzenini, model özetlerini ve kaynağı tutar.
Model dosyaları APK içine paketlenir, ilk kullanımda internete gerek kalmaz.

## Geliştirme ve cihaz testleri

28 Ekim 2026 doğrulaması:

- APK ve cihaz testi APK'sı başarıyla derlendi. Dağıtılan APK yaklaşık 134 MB.
- Beş JVM testi geçti: dikey/yatay kutu dönüşümü, sonuç eskimesi, yavaş/ısınmış derinlik
  zamanlaması ve son örneklerden P95 hesaplama.
- Android Lint: sıfır hata, 53 uyarı. Uyarılar çoğunlukla Türkçe metinlerin kaynak dosyasına
  taşınması, sabit bağımlılık sürümleri ve telefon dışı ekran/ABI desteğiyle ilgilidir.
- APK imzası, paket içindeki iki modelin SHA-256 özetleri ve 16 KB ZIP/ELF hizalaması doğrulandı.
- Paket internet izni istemiyor. Yerel rapor `reports/android-package.json` içinde.
- **ADB'de bağlı telefon yoktu.** Android model çalışma testi, kamera hizalaması ve cihaz FPS testi
  henüz yürütülmedi; APK derlenmesi bunların geçtiği anlamına gelmez.

```powershell
.\.venv\Scripts\python.exe -m pip install -r requirements-mobile.txt -c constraints.txt
.\.venv\Scripts\python.exe scripts/export_mobile.py
.\.venv\Scripts\python.exe scripts/bootstrap_android.py
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/build_android.ps1

# Telefon bağlı ve yetkilendirilmiş olmalı:
.\.venv\Scripts\python.exe scripts/android_device.py install
.\.venv\Scripts\python.exe scripts/android_device.py test
.\.venv\Scripts\python.exe scripts/android_device.py reports
```

SDK/Gradle, `%LOCALAPPDATA%/GormeAsistani/tools` altında tutulur; global PATH değiştirilmez.
Temiz kurulumda Java 17+ (bu bilgisayarda Java 21) gerekir. Gradle 8.11.1 / AGP 8.9.2 /
Kotlin 2.1.20 / compileSdk 35 sürümleri sabittir. `android/local.properties` makineye özeldir.
Android Studio varsa `android/` klasörünü açarak aynı projeyi geliştirebilirsin.
Gradle 8'in Windows argüman dosyası kodlama sorunu için JVM `file.encoding=COMPAT` kullanır.
Bu makinenin Türkçe yerel kodlaması proje yolundaki `ı` harfini korur; sistem ayarı değiştirilmez.
Farklı sistem kodlamasında bu yol temsil edilemiyorsa projeyi ASCII karakterli bir konuma kopyala.
İlgili [Gradle hata kaydı](https://github.com/gradle/gradle/issues/30304).

Gerçek cihaz testinde model başına 30 tekrar yapılır, sonuç `reports/android-device-benchmark.json`
dosyasına alınır. Kamera koordinat hizalaması, yürürken hareket bulanıklığı, uzun süreli ısınma,
pil ve yerel saha görüntülerinde doğruluk ayrıca gerçek telefonda değerlendirilmelidir.

## Telefonda ilk deneme sırası

1. `Cihazı ölç` ile modellerin ayrı sürelerini kaydet.
2. Derinlik kapalıyken kamerayı 1 dakika çalıştırıp durdur.
3. Derinlik açıkken aynı ortamda 1 dakika çalıştırıp durdur.
4. Derinlik açıkken sabit ve kontrollü ortamda 10 dakika çalıştır; ısınma ve gecikme değişimini incele.
5. Bir nesneyi görüntünün sol/sağ/üst/alt kenarlarında tutup kutuların görüntüye hizalandığını kontrol et.
6. Bilinen mesafelerdeki nesnelerle derinlik hatasını ölç. Düşük giriş çözünürlüğünü kabul etmeden
   önce küçük/uzaktaki nesneleri ve ışık değişimlerini ayrıca dene.

İlk sürümün kabul ölçütleri: kare kuyruğunun büyümemesi, eski sonuçların gizlenmesi,
kamera durdurulunca yeni sonuç yayınlanmaması ve iki modelin cihazda sayısal testi geçmesi.
Hedef FPS/gecikme ve doğruluk eşiği, bu cihaz ölçümleri üzerinden birlikte belirlenecek.

Kaynaklar: [CameraX analiz kuyruğu](https://developer.android.com/media/camera/camerax/analyze),
[CameraX koordinat dönüşümü](https://developer.android.com/media/camera/camerax/transform-output),
[ONNX Runtime mobil](https://onnxruntime.ai/docs/tutorials/mobile/),
[Ultralytics model aktarımı](https://docs.ultralytics.com/modes/export/).
