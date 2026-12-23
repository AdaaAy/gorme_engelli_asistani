# Adım Lab 0.5 · Mobilio karşılaştırması ve dış mekân test planı

**Karar.** Önce PP-MobileSeg-Tiny ve ARCore Raw Depth ile ölçüm alın. SwiftNet R18 ile ayrıntılı yüzeyleri aynı düzenekte ayrıca ölçün. Telefonda sonuç yaşını, yanlış yönü, yön verilemeyen süreyi ve kaçırılan engelleri birlikte görmeden varsayılanı değiştirmeyin. Model eğitimi başlatılmadı.

Bu sürüm gören bir gözlemciyle, trafiğe kapalı alanda prototip testine yöneliktir. Bağımsız yürüyüş, karşıya geçiş ve gerçek trafikte kullanım için doğrulanmadı. Baston veya mevcut hareket yardımının yerini alamaz. Ok, çift ton, haritada kaldırım etiketi ve sessizlik açık bir geçişi garanti etmez.

`app/build/outputs/apk/debug/app-debug.apk` · `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` · [Ekran](screens/guidance.png) · [Deney seçenekleri](screens/experiments.png) · [Kişisel ses ekranı](screens/personal.png)

## Neyi aldık, neyi değiştirdik?

Karşılaştırma [Mobilio makalesindeki yöntem ve ekler](https://arxiv.org/abs/2605.29120) ile [incelenen açık kaynak sürümüne](https://github.com/Harvard-Slade-Lab/Mobilio/tree/9dd54b80e95a48a95bde9d405ce6e632d66fbff9) dayanıyor. Makaledeki katılımcı sonuçları o sisteme ait. Bu projede Unity sahnesi veya orijinal C# uygulaması çalıştırılmıyor. Karar algoritmaları Android için Kotlin ile yazıldı. Aşağıdaki eşikler deney ayarlarıdır.

| Bileşen | Adım Lab uygulaması | Kalan sınır |
|---|---|---|
| Kamera, IMU ve odometri | ARCore pozları, zaman eşleme, yerel referans ve takip kaybında temizleme. 6 m yerel referans yenilemesi GPS geçmişini korur. | Telefonun kamera zaman tabanı, göğüs açısı ve uzun yürüyüşte poz sürüklenmesi ölçülmeli. |
| Fiziksel engel | Raw Depth ve güven verisi, eğime uyumlu RANSAC zemin, 10 cm yatay hücreler, ayrı yükseklik katmanları, yaklaşan hareket ve tahmini çarpışma süresi. | Cam, ince direk, baş hizası, düşüş, eğimli kaldırım ve hareketli insanlarda kaçırma oranları bilinmiyor. |
| Yakın yön | 2,5 m içinde fiziksel veto, gövde genişliği ve iki yanda pay. Adaylar ±48° içinde 6° aralıkla incelenir. Kaldırım için üç şerit ve altı kesitte gözlem gerekir. Yön en az üç derinlik gözlemi ve iki ayrı maskeyle doğrulanır. | Dar veya görünmeyen yerde sonuç sık kesilebilir. Bütün yollar kapalıyken alternatif açı zorlanmaz. |
| Uzun görüş | 20 cm hücrelerde zemin izdüşümü, 15 m üst sınırı, 1° aralıklı ışınlar, en az 5 m kaldırım ve üç bitişik yön. Hedeften 30° üzeri sapmaya izin verilmez. | Düzlem uzatılarak elde edilen tahmin, 15 m fiziksel derinlik ölçümü sağlamaz. Eğim ve örtülme yanılgıya yol açabilir. |
| Yol ayrımı | Seçilen doğrultunun iki yanındaki genişlikler taranır. Yaklaşık 3,6 m ek açılma ve en az üç ardışık kesit aranır. Beklenen dönüşle tutarlı, farklı maskelerde tekrarlanan gözlemler sınırlı düzeltme sağlar. | Bir yan sokağı geniş bir girişten her zaman ayıramaz. Trafik ışıkları, şerit önceliği ve güvenli karşıya geçiş kararı yoktur. |
| GPS ve kamera | Birbirinden en az 30 cm ayrılan en az 20 konum çifti kullanılır. Yansımasız 2B Procrustes dönüşü analitik hesaplanır. Uyum, hareket açıklığı ve kalıntı denetlenir. Başlangıçta geçerli pusula ve manyetik sapma düzeltmesi kullanılır. | Aynı doğrultudaki paralel kaldırımlarda GPS tek başına taraf seçemez. RMS uyum hatası gerçek konum hatasını ölçmez. |
| Rota | Tek parça GPX veya kullanıcı seçimiyle OSRM yaya rotası. Dönüş bilgisi rota adımları ve şekilden çıkarılır. Yaklaşık 30, 12 ve 4 m eşikleri ile Türkçe bildirimler. | Harita doğruluğu, yön duyma süresi ve dönüş zamanlaması saha doğrulaması bekliyor. Sokak ya da şerit düzeyinde garanti yok. |
| Konum düzeltme | Yeni GPS verisine kadar en çok 1,5 sn ve 3 m kamera hareketi kullanılabilir. Görsel dönüş düzeltmesi en fazla ±4 m, 3 sn geçerli. Düzeltme ham GPS sapmasını silemez. | Dönüşe yaklaşırken veya yanal hareket fazla olduğunda kamera ilerlemesi kullanılmaz. |
| Yeniden planlama | Çevrimiçi hedef ve ayrıca açılan otomatik yenileme gerekir. En az üç ayrı hassas GPS ölçümü ve 4 sn kalıcı sapma aranır. Tekrar denemeleri arasında en az 45 sn vardır. | Eski veya uyumsuz yanıt reddedilir. Yerel GPX için ağ isteği yoktur. Gerçek ağda kullanıcının rotasıyla denenmedi. |
| Sekiz yüzey | Mapillary Vistas için önceden eğitilmiş Panoptic SwiftNet R18'in semantik bölümü çalışır. Yol, kaldırım, düz geçit, çizgili geçit, bordür, alçaltılmış bordür, arazi, kapak veya ızgara ayrılır. | Harvard'ın özel PP ağırlıkları incelenen depoda bulunmuyor. İki sistemin eğitim verisi işleme ve sınıf eşlemesinin aynı olduğu varsayılmıyor. |
| Tek kamera | Depth Anything V2 Outdoor Small ve göreli 8 bit sürüm ayrı seçenekler. ARCore özellik noktalarıyla her karede ölçek aranır. | ARCore takibi gerekir. Yön oku, yön sesi ve dönüş anonsu bu modda kapalı. Gözetimli derinlik ve risk gözlemi için tasarlandı. |
| Ses ve kişiselleştirme | Tek uyarı tonu, yükselen çift yön tonu, açıya göre perde ve stereo denge, titreşim, isteğe bağlı Türkçe konuşma. CMA-ES ile kişiye göre üç ses değişkeni aranır. | Oturarak telefon döndürme ölçülür. Ses çıkış gecikmesi, kişinin gerçek dönüşü ve yürüme başarısı ayrı ölçüm gerektirir. |
| İşlem paylaşımı | PP ve YOLO için aynı girdiyi kullanan iki ONNX aşaması ve arada en fazla 22 ms ekran yenileme beklemesi. NNAPI denenir. PIDNet'te LiteRT GPU denenebilir. Başlatma veya yürütme hatasında tek parça CPU'ya dönüş vardır. | NNAPI seçimi donanıma devredilen işlem miktarını kanıtlamaz. Bu düzen Unity Sentis ile aynı zamanlayıcıyı kullanmaz. |
| Gözlemci ve değerlendirme | Beklenen yön aralıkları, temas, yardım talebi, müdahale, yanlış dönüş ve son olayı geri alma. Sayısal ZIP, yerel USB okuma, kayıtlı sahnede üç model. | Gerçek kişi deneyi, insan rehberle karşılaştırma, standart anket ve laboratuvar mesafe incelemesi yapılmadı. |

İlgili kodlar [konum birleştirme](../core/src/main/kotlin/dev/adim/core/Fusion.kt), [rota](../core/src/main/kotlin/dev/adim/core/Route.kt), [uzak yüzey ve ayrım analizi](../core/src/main/kotlin/dev/adim/core/Horizon.kt), [yakın tehlike ve karar](../core/src/main/kotlin/dev/adim/core/Navigator.kt), [tek kamera](../core/src/main/kotlin/dev/adim/core/Mono.kt), [ses optimizasyonu](../core/src/main/kotlin/dev/adim/core/AudioOptimizer.kt) ve [uygulama bağlantısı](../app/src/main/java/dev/adim/lab/Observation.kt) içindedir.

## Eğitim beklemeden bulunan model

[Panoptic SwiftNet kaynak deposundaki](https://github.com/jsaric/panoptic-swiftnet/tree/d1040549e20d734567076a85ecac54faf86f95b2) yayımlanmış psn-r18-mvd.pth dosyası kullanıldı. [Özgün MVD ayarı](https://github.com/jsaric/panoptic-swiftnet/blob/d1040549e20d734567076a85ecac54faf86f95b2/configs/MVD-PanopticSegmentation/panoptic_swiftnet_R_18_mvd_D256_1024crop_baol_rfsampler_uniform_crop.yaml) daha yüksek çözünürlük kullanıyor. [Dönüştürücü](../tools/swift_walk8.py) üç ölçekli omurgayı ve semantik katmanları yüklüyor. Örnek kimliği, merkez ve ofset hesaplarını çıkarıyor. Çok ölçekli normalizasyonun eski ağırlık yükleyicisi farklı anahtarlar beklediği için tüm parametreler ad, şekil, veri tipi ve birebir değerle doğrulandı. Ağ eğitilmedi.

Uygulama 65 sınıf arasından en yüksek skoru alıp [Mapillary kimliklerini](https://github.com/jsaric/panoptic-swiftnet/blob/d1040549e20d734567076a85ecac54faf86f95b2/data/register_mvd.py) sekiz yüzeye ve diğer sınıfına eşler. Yalnız kaldırım etiketi geçiş yönü için olumlu kanıt sağlar. Bordür ve geçitler için bildirimden önce iki ayrı maske gerekir. Fiziksel engel bildirimi önceliklidir. Ana ekrandaki **Üç modeli karşılaştır** deneyine yalnızca PP, PIDNet ve YOLO girer. SwiftNet canlı olarak **Yön deneyi → Sekiz yüzey modeli** altında denenir. Ayrıca izinle alınan yerel JPEG kareleri [bilgisayardaki araçta](../tools/check_walk8.py) tekrar işlenebilir.

Dört farklı [SANPO](https://google-research-datasets.github.io/sanpo_dataset/) eğitim oturumundan etiketli göğüs kamerası örnekleri kullanıldı. Karşılaştırma yalnızca yol ve kaldırım piksellerini kapsıyor. Bu kareler bağımsız bir test kümesi oluşturmuyor.

| Kare | 512 yolun kaldırım sayılması | 512 kaldırım yakalama | 384 yolun kaldırım sayılması | 384 kaldırım yakalama |
|---|---:|---:|---:|---:|
| 1 | %0,67 | %22,76 | %0,25 | %19,09 |
| 2 | %0,00 | %0,00 | %0,00 | %0,00 |
| 3 | %0,00 | %75,43 | %0,00 | %60,54 |
| 4 | %0,00 | %75,55 | %0,00 | %78,44 |

İkinci karede yanlış kaldırım bildiriminin sıfır olmasının nedeni modelin hiçbir pikseli kaldırım saymaması. Model seçerken iki sütunu birlikte okuyun. [512 ölçümü](results/walk8/check/check.json) ve [384 ölçümü](results/walk8/384/check.json) JPEG girişleriyle alındı. [Önceki üç modelin ölçümü](results/sanpo/sonuc.md) özgün görüntüleri kullanır. Kodlama farkı nedeniyle bunları tek bir sıralamaya çevirmeyin. [Mask2Former](https://huggingface.co/facebook/mask2former-swin-large-mapillary-vistas-semantic) bilgisayarda aynı örnekleri işledi. [Tahminleri](results/mapillary/predictions.json) insan etiketi olarak kullanılmıyor.

Aynı girdi ve çözünürlükte [SwiftNet dışa aktarım kontrolü](results/walk8/predictions.json) dört kare × iki boyutta, PyTorch ile ONNX arasında en az %99,999 piksel uyumu verdi. PP ve YOLO'nun iki aşamalı CPU çıktıları da dört karede tek parça sürümleriyle aynıydı. Bu kontroller dönüşüm hatalarını arar.

[Bu bilgisayardaki tek görüntü denemesinde](results/pc-graphs.json) üç ısınmadan sonra sekiz çalıştırmanın ortancası PP için 14,4 ms, SwiftNet 384 için 70,5 ms, SwiftNet 512 için 128,9 ms çıktı. İki iş parçacıklı Outdoor için 79,2 ms, göreli model için 78,1 ms çıktı. Yüzey modelleri dört iş parçacığı kullandı. Ölçüler yalnızca Windows CPU üzerinde ağ çalıştırma süresidir. Kamera, ARCore, çizim, eşzamanlı yük ve Android donanımı dahil değildir.

## Derinlik, ses ve veri sınırları

- [Dış mekân ağırlığı](https://huggingface.co/depth-anything/Depth-Anything-V2-Metric-Outdoor-Small-hf) Virtual KITTI ile eğitilmiş. Mobilio'nun tam ağırlık dosyası doğrulanamadı. Girdi 238 × 238 merkez kırpmasıdır. Optik merkez kırpmayla birlikte düzeltilir. Büyük ağırlıklar yarı hassasiyette saklanır, hesap FP32 yapılır. [Dört karede](results/outdoor-check.json) dönüştürme kaynaklı piksel başına bağıl farkın P95'i en çok %0,028 oldu. [Göreli sürüm](https://huggingface.co/onnx-community/depth-anything-v2-small) görüntünün tamamını kullanır. [Sekiz girişte](results/mono-smoke.json) sonlu ve değişken çıktı verdi. Bağımsız metre doğruluğu ölçülmedi.
- Outdoor için Z, göreli model için 1/Z üzerinde doğrusal uyum aranır. 200 rastgele çift denenir. En çok %5 bağıl Z farkı, en az 40 uyumlu nokta, en az %70 uyum ve yeterli derinlik dağılımı gerekir. Kabul edilmeyen karede önceki ölçek kullanılmaz. 350 ms'yi aşan derinlik ve 300 ms'yi aşan yüzey maskesi elenir. Kamera zamanı bilinmiyorsa uygulamaya teslim süresi alt sınırdır.
- [CMA-ES](https://arxiv.org/abs/1604.00772) perde aralığı, sağ-sol ayrımı ve tekrar hızını uyarlar. 7 aday × en fazla 28 tur. Beş saniye boyunca ortalama mutlak açı hatası başlangıç açısına bölünür. Sensör kesilirse deneme geçersiz olur. Tur sonunda dört çiftlik ön kontrol veya 32 çiftlik karşılaştırma seçilebilir. Tam program 196 arama ve 64 karşılaştırma denemesidir. Yeni ayar ancak mevcut ayardan daha düşük ortalama hatalıysa önerilir. Altı ses tekrar doğrulanmalıdır. Kısa karşılaştırma kalıcı üstünlük kanıtı sağlamaz.
- Ses ayarını ve canlı testi aynı stereo çıkışla yapın. Sürüm değiştiği için eski ses kalibrasyonu yenilenir. Etkin deneyde algılanan ses çıkışı değişikliği kalibrasyonu geçersiz kılar. Android ses çıkışının kulaktaki gerçek yönü bağımsız kontrol edilmelidir.
- Varsayılan yerel deney konum istemez. GPX dosyası telefonda işlenir. Ses ve adres hizmetleri girdi aktarabilir. Çevrimiçi hedef seçiminde başlangıç ve hedef [FOSSGIS rota hizmetine](https://routing.openstreetmap.de/about.html) gönderilir. Sunucu istekleri kaydeder. Otomatik rota yenileme ayrıca açılır. Uygulama koordinatları, adresleri veya ham sesi ZIP'e yazmaz. Yerel açı, yaklaşık kalan mesafe, cihaz modeli ve zamanlar kayıtta yer alır.
- Üç modelin kaynak ve lisans bilgileri [önceki kararlarda](KARARLAR.md). SwiftNet [kaynak lisansı](https://github.com/jsaric/panoptic-swiftnet/blob/d1040549e20d734567076a85ecac54faf86f95b2/LICENSE) ve kullanılan tüm ağırlık ve veri koşulları dağıtım öncesi ayrıca incelenmelidir. Paket yerel araştırma amaçlı bir debug derlemesidir.

## Cihazla yapılacaklar

1. [Kurulum ve ölçüm komutları](../README.md) ile iki cihaz testini çalıştırın. İlk aşamada kamera açmadan paketli modellerin çalışması ve PC ile Android eşleşmesi sınanır. Uygulamayı kaldırmak önceki testleri silebilir.
2. Kabloyu çıkarın. Gören gözlemciyle kapalı parkurda durun. PP, Raw Depth, GPS kapalı ve hızlandırma kapalı başlayın. Önce boş düzenek, sonra gözlemcinin yerleştirdiği yumuşak engel, dar aralık ve ölçüm kaybını deneyin. Kişiyi engele doğru yürütmeyin.
3. Yön deneyi için gözlemci önceden belirlediği sol, düz, sağ veya geçiş yok aralığını işaretler. Takip kesilince eski ok veya yön sesi kalırsa, kapalı geçitte öneri çıkarsa veya alarm yanlış taraftaysa deneyi durdurun. Temas, müdahale, yardım ve yanlış dönüş kayıtları gözlemci girişidir. Kayıt yokluğu başarı göstermez.
4. Aynı düzende PIDNet, YOLO, SwiftNet 512 ve 384 ile ayrı canlı oturumlar alın. İki aşamayı veya GPU'yu yalnız bir değişken olarak ayrıca deneyin. Cihaz sıcaklığı, pil, bellek, maske yenileme, eşleşen geometri, P95 sonuç yaşı ve yanlış yön birlikte değerlendirilir. En az 15 dakikalık sürdürülebilirlik ölçümü ayrı tutulur.
5. Tek kamera ölçümünü kendi oturumunda, ölçülmüş uzaklıklarda sabit hedefle yapın. Yetersiz AR noktası, kötü ölçek, gecikme ve ısı gerekçelerini kontrol edin. Görsel ayrım ve rota için güvenli parkurda önce yerel GPX, sonra istenirse çevrimiçi rota ve ayrı yenileme seçeneğini değerlendirin.
6. Her oturumda **Durdur ve kaydet** kullanın. Kişisel ses deneyinde geri dönün. **Test geçmişi → ZIP kaydet** ile her oturumun sayısal raporu alınır. Yetkili USB bağlantısı sonradan sağlanırsa [rapor aracı](../tools/review.py) kapanmış oturumları okuyabilir. Otomatik yükleme yapılmaz. Fotoğrafların alınması ayrı ve açık bir seçimdir.

## Teslim kontrolü

- 57 çekirdek ve 19 Android yerel testi, 12 Python testi geçti. Android ekranları Robolectric ile incelendi. Lint 0 hata ve 20 uyarı verdi. Uyarılar arasında bağımlılık güncelliği, ekran yönü, kaldırılan depolama izinleri ve Kotlin yardımcı fonksiyonları var.
- İki APK derlendi, imza ve 16 KB ZIP hizalaması kontrol edildi. [Paket özeti ve model kimlikleri](results/package-05.json) yerel dosyalarla karşılaştırıldı. On model dosyası, tek parça ve bölünmüş sürümler dahil. Uygulama hepsini aynı anda çalıştırmaz.
- **Henüz yapılmadı** — Fiziksel Android'de iki cihaz testi, termal ve pil ölçümleri, kamera ve GPS eşlemesi, stereo ve TalkBack, kontrollü dış mekân parkuru, gerçek katılımcı çalışması ve referans mesafe ölçümleri. Elde edilen sonuçlarla Mobilio'dan daha iyi veya eşdeğer performans iddia edilemez.
