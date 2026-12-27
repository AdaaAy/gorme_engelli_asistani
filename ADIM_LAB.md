# Adım Lab 0.9 · Ayrıntılı uygulama rehberi

Bu belge 0.9 deney dalından gelir. `main` için [ADR 0012](docs/adr/0012-semantik-derinlik-yaya-prototipi.md) esastır:
canlı zemin modeli PP Vistas 50 + SANPO 9 + dikey 10'dur ([ADR 0019](docs/adr/0019-yeni-zemin-modelleri.md)), kaçınma yönü ve mesafe kapalıdır. Aşağıdaki model seçimi ve
yön oku anlatımları yalnız geçmiş sürümleri tarif eder. Güncel durum [devam notunda](docs/DEVAM-0.13.0.md).

**Bağımsız deney dalı** · `deney/adim-lab-05-pidnet-sanpo` · Android 0.9.0

Bu çalışma, telefon kamerasının kaldırım tahminini ARCore derinliği ve isteğe bağlı GPS rotasıyla birlikte inceliyor. Göğüs kamerası görüntülerinde eğittiğimiz dört modelin taşıt yolunu ne sıklıkla kaldırım sandığını ölçüyoruz. Katkı isteklerini bu dala yönlendirin.

| Nereden başlayayım? | İçerik |
|---|---|
| [0.13.0 devam notu](docs/DEVAM-0.13.0.md) | Güncel durum, bilinen sorunlar ve sıradaki işler |
| [Mimari ve ilk katkı](docs/MIMARI.md) | Klonlama, veri akışı, karar gerekçeleri ve yeni model entegrasyonu |
| [PIDNet-S eğitimi](sanpo_colab/README.md) | Veri hazırlığı, Colab, eğitim ayarları ve tur seçimi |
| [Dört modelin sonuçları](docs/results/sanpo/dort_model.md) | Doğrulama ve stres ölçümleri, sınıf hataları ve sınırlamalar |
| [Android kurulumu](#yeniden-üretme) ve [deney planı](docs/YON-05.md) | APK üretimi, model karşılaştırma, GPS ve ses deneyleri |

## 0.9.0 sürümünü deneme

[APK dosyasını indir](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/adim-lab-v0.9.0-sanpo/Adim-Lab-0.9.0-SANPO-debug.apk) · [Geliştirici araçları](docs/screens/tools.png) · [Deneyler ve ölçümler](docs/ADIM-09.md)

1. Ana sayfada **SwiftNet-R18** seçin. **SwiftNet · 256 × 256** seçeneği aynı ağırlıklarla daha küçük bir giriş kullanır. İlk kurulumda kapalıdır. Dört model karşılaştırması her zaman tam boyutlu modelleri kullanır.
2. **Ayarlar → Geliştirici araçları → Telefon hız testi** seçili modeli gerçek kamerayı açmadan ölçer. SwiftNet için iki boyut da denenir. Sonuçlar yalnızca o telefona aittir. Çalışacak motoru **Canlı test ve kayıtlar** içinde ayrıca seçebilirsiniz.
3. AR destekli telefonda **AR derinlik testi** ile 30 saniye ölçün. Gören bir gözlemciyle sabit bir noktada durun. Aydınlık ve dokulu zemini görecek şekilde telefonu yavaşça yana hareket ettirin. **Durdur ve kaydet** ardından **Son raporu ZIP olarak kaydet** seçin. Fotoğraf kaydedilmez. Yönlendirme için ayrıca gözetimli saha testi gerekir.
4. Canlı kamerada tahmini kendi kaynak karesiyle birlikte büyütmek için küçük görüntüye dokunun. Kamera hızı ile güncel yüzey tahmini hızı ayrı gösterilir.

## Hangi modeli kullanıyoruz?

Ana sayfadan **Aktif model** seçin. Başlangıçta PP-MobileSeg-Tiny seçilidir. Tercihiniz kaydedilir ve sonraki canlı test, saha testi ve yönlendirmede kullanılır. Dört model karşılaştırmasında seçimden bağımsız olarak tüm modeller aynı kareleri işler.

[Ana sayfa](docs/screens/quick.png) · [ARCore olmadan](docs/screens/camera.png) · [Hedefe git](docs/screens/guidance.png) · [Ayarlar](docs/screens/settings.png)

| Model | Veri ve tur | Girdi | Doğrulamada yol → kaldırım ↓ | Alt orta bölgede aynı hata ↓ |
|---|---|---|---:|---:|
| PP-MobileSeg-Tiny | SANPO 3 | 512 × 288 | %10,59 | %12,84 |
| PIDNet-S | SANPO 5 | 512 × 288 | %5,45 | %7,07 |
| YOLO26n-sem | SANPO 7 | 512 × 288 | %5,95 | %7,82 |
| SwiftNet-R18 | SANPO 10 | 512 × 288 | %4,81 | %6,82 |

Değerler ağırlık dosyalarındaki eğitim doğrulamasından gelir. PP 10 ve PID 6 daha yüksek mIoU elde etse de burada seçilen turların taşıt yolunu kaldırım olarak işaretleme oranı daha düşük. SwiftNet 10 doğrulamada en yüksek mIoU değerini aldı. YOLO 7, YOLO 10’a göre hem doğrulamada hem stres grubunda daha az yolu kaldırım olarak etiketledi. Bunlar eğitim doğrulaması ve stres ölçümleridir. Telefonda hız ve saha performansı ayrıca ölçülmelidir. [Model dosyaları, etiketler ve kontroller](docs/MIMARI.md#sanpo-modelleri).

**Yalnızca gözetimli ölçüm.** Görüş dışına çıkan baş hizası engelinin unutulabildiği ve keskin dönüşte yön tonunun kesilebildiği sentetik testlerde görüldü. Model güncellemesi bu iki karar sorununu çözmez.

## Telefonda kullanım

Telefonu göğüs hizasında dik tutun. Gören bir gözlemciyle izinli, trafiğe kapalı bir alanda sabit durarak deneyin. Uygulama tek başına yön bulma amacıyla kullanılmamalıdır.

| Yapmak istediğiniz | Ekran |
|---|---|
| Hedef belirtmeden çevreyi denemek | **Yönlendirmeyi başlat**. GPS kullanılmaz. Ok ve doğrulanmış çift ton önerilen yönü, tek ton tehlikeyi bildirir. |
| Adrese gitmek | **Hedefe git**. Kesin konuma izin verin. Adres yazın, sesle arayın veya GPX seçin. Rota başlangıcına yakın ve konum güncelken **Rotayı başlat** açılır. Çevrimiçi seçim başlangıç ve hedefi rota sunucusuna gönderir. Otomatik yenileme isteğe bağlıdır. |
| ARCore desteklenmiyorsa | **Canlı kamerayı aç**. Mesafe ve engel uyarısı olmadan modelin yüzey tahminini gösterir. |
| Dört modeli kıyaslamak | **Modelleri karşılaştır → Kaydı başlat**. 30 saniyede en fazla 90 fotoğraf saklanır. ARCore hazırsa derinlik kaydı varsayılan olarak seçilir ve kapatılabilir. Destek kesin değilse yalnız kamera varsayılandır. Yüz ve plaka içermeyen sahne kullanın. |
| Kayıtları bulmak | **Sonuçlar**. Raporu dışa aktarın veya görüntüsü bulunan kaydı tekrar karşılaştırın. |

ARCore durumu kamera açılmadan kontrol edilir. Raw Depth desteği oturum başında ayrıca doğrulanır. AR kurulumu istenirse tamamladıktan sonra tekrar deneyin. Derinlik desteklenmiyorsa kayıt penceresinde derinliği kapatın. Karşılaştırmada canlı uyarı yoktur. İşlemler bitene kadar uygulamayı açık tutun. **Durdur ve kaydet** kaydı sonlandırır. Erken durdurulan kayıtlar Sonuçlar bölümünden tekrar işlenebilir.

### Ayarlar

- **Yön sesini ayarla** içinde düşük sesle oturarak altı yönü doğrulayın. Altısı doğruysa **Kaydet ve çift tonu aç** seçin. Ses çıkışı değişirse testi tekrarlayın. İnce ayarlar ve [kişisel ses deneyi](docs/screens/personal.png) isteğe bağlıdır.
- **Türkçe konuşma**, **Titreşim** ve omuz genişliği kaydedilir. Örneğin 56 cm için her iki yanda 14 cm payla toplam 84 cm hesaplanır.
- **Geliştirici araçları → Saha testini başlat** seçilen modeli kullanır. Tek ton tehlikenin tarafını bildirir. Fotoğraf kaydedilmez. [Saha ayarları](docs/screens/field.png) üzerinden seçenekler değiştirilebilir.
- **Canlı test ve kayıtlar** içinde kamera, ARCore, gözlemci işaretleri, karşılaştırma ve kayıt silme bulunur. [İşlem deneyleri](docs/screens/experiments.png) tek oturum içindir. Tek kameradan derinlik ölçümü için AR noktaları gerekir. Ok, yön sesi ve dönüş anonsu bu deneyde kapalıdır.

### Sonuçları nasıl alacağız?

- **USB varsa** bilgisayara testten sonra bağlayın. Yetkili debug bağlantısı ile aşağıdaki Report işlemi tüm kapanmış oturumları okur. Karşılaştırma maskeleri alınır. Fotoğrafları almak ayrı bir işlemdir.
- **USB yoksa** son ekrandan **Son raporu ZIP olarak kaydet** düğmesini kullanın. Geçmişteki **ZIP kaydet** de aynı işlemi yapar. Saha testi ve model karşılaştırması için ayrı birer ZIP alın. Model karşılaştırmasının ZIP'i, kaynak kamera kaydının ölçümlerini de kapsar. ZIP içinde cihaz modeli, oturum zamanları, model kimlikleri, ölçümler ve olaylar bulunur. JPEG, maske, kamera pozu ve nokta bulutu dışarı aktarılmaz. Dosya seçicide yerel bir klasör seçin. İnceleme için dosyayı ayrıca iletmeniz gerekir. Otomatik aktarım yapılmaz.
- Görüntü ve 3B kaydı kaldırmak için **Ayarlar → Geliştirici araçları → Canlı test ve kayıtlar → Karşılaştır** bölümünden kaynak kaydı seçip silme seçeneğini onaylayın. Sayısal sonuçlar ve model maskeleri kalır.
- ZIP raporunu bilgisayarda okumak için proje kökünde `.\.tools\py\Scripts\python.exe tools/review.py --archive "C:\...\Adim-....zip"` kullanılır. Her ZIP ayrı bir `reports/imported/adim-.../rapor.md` dosyasına işlenir. USB ile alınan dosyalar korunur.

**Geliştirici araçlarında** tek model, sensör, gözlemci işaretleri ve kayıt ayarları bulunur. [0.2 cihaz test planı](docs/SAHA-02.md) · [Saha ayarları](docs/screens/field.png) · [Canlı test ayarları](docs/screens/preview.png)

[Harvard ile teknik karşılaştırma](docs/KARARLAR.md) · [Önceki sürümün dört karelik kontrolü](docs/results/sanpo/sonuc.md) · [Test ekranı](docs/screens/preview.png)

0.7 sürümünde dört eğitim karesiyle yapılan yerel kontrolün raporu `reports/sanpo/sonuc-07.md` dosyasında, görselleri `reports/sanpo/masks-07/gallery.html` sayfasında bulunur. Bu örnekler bağımsız doğruluk ölçümü için kullanılamaz.

## Yerel derleme çıktıları

- Uygulama `app/build/outputs/apk/debug/app-debug.apk` içinde. Test paketi `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` içinde. Android 9 veya üstü, arm64-v8a ya da x86_64 için derlendi. Kamera izni çalışma anında istenir.
- Gradle 8.14.1, AGP 8.11.1, Kotlin 2.2.21, JDK 21 ve Android SDK 36 kullanıldı. Kendi SDK yolunuzu local.properties içinde tanımlayın.
- app modülü Android ekranı, kamera, oturum, veri ve model adaptörlerini içerir. core, Android'den bağımsız sınıf eşleme, maske geometrisi, yüzdelikler ve derinlik hesabını içerir. tools dizinindeki Python ortamı sadece hazırlama, kontrol ve raporlama içindir.
- Bu APK SANPO ile eğitilmiş PP, PIDNet, YOLO ve SwiftNet’i ve derinlik modellerini içerir. Görüntü işleme cihazda gerçekleşir. Çevrimiçi rota, adres ve ses tanıma harici hizmet kullanabilir. Kayıtlar ve model ağırlıkları Git kapsamı dışında. Bu araştırma paketi mağaza dağıtımı için hazırlanmadı.

## Cihaz bağlantısı

PowerShell 7 içinde proje kökünden çalıştırılır. USB hata ayıklama için telefon sahibi bilgisayarı yetkilendirir. Birden çok telefonda -Serial ile hedef açıkça seçilir.

~~~powershell
.\tools\phone.ps1 -Mode Check
.\tools\phone.ps1 -Mode InstallTest
~~~

InstallTest iki debug paketini yükler. İki cihaz testi yüzey ve derinlik modellerinin açılmasını, çıktı şekillerini ve hazır SANPO karesinde bilgisayar ile maske uyumunu sınar. PP, PIDNet, YOLO ve SwiftNet için %99 piksel uyumu teknik kontrol eşiğidir. Bu eşik model doğruluğunu ölçmez. Kamera ve ARCore ayrı test edilir. İki test geçerse ana ekran açılır. Uygulama ve veri silme komutu yoktur.

Canlı ölçümleri izlemek için uygulama açıldıktan sonra PowerShell içinde `.\tools\phone.ps1 -Mode Live` çalıştırılır. Komut yalnız uygulama sürecinin AdimLive etiketli satırlarını izler. Ctrl+C izlemeyi durdurur.

## Geliştirici araçlarında saha protokolü

1. Telefonu dik ve göğüs hizasında tutun. İlk testi sabit konumda, trafiğe kapalı alanda, gören gözlemciyle yapın. Bu sürümle yola çıkmayın. İzinli ve kişileri tanımlamayan sahneler kullanın.
2. Canlı testte Yalnız sensör ve ARCore açık, kayıt kapalı olarak 60 saniye veri kalitesini inceleyin. Bundan sonra karşılaştırma kaydını açarak yaklaşık 30 saniye örnek alın. Kayıt hızı en çok yaklaşık 3,3 kare/sn, üst sınır 90 JPEG ve 300 yerel nokta bulutu. Ses ve GPS kaydı yapılmaz. Kaynak görüntüler ve yerel 3B veriler uygulamanın kendi alanında kalır. Karşılaştır sekmesinden seçili kaydın görüntülerini ve yerel 3B verilerini silebilirsiniz.
3. Karşılaştır sekmesinde kaydı seçin. CPU üzerinde dört model sırayla aynı JPEG'leri işler. Sıra döndürülür, her modele ayrıca üç ısınma geçişi yapılır. Süre kamera, diskten JPEG okuma ve arayüz çizimini içermez. P50 ve P95 ön işleme, model ve son işlemin toplamını gösterir. Deneyi benzer başlangıç sıcaklığında tekrarlayın.
4. AR kaydında aynı konum ve nokta bulutları da geriye dönük işlenir. Canlı testte kaydı kapatıp gören bir gözlemcinin Engel var ve Boş kontrol aralıklarını işaretlemesini sağlayın. ARCore desteği cihaz modeline göre varsayılmaz. Play hizmeti kurulumu gerekiyorsa Android kullanıcıya sorar.
5. Aynı sabit düzenle her modeli tek tek deneyin. NNAPI ayrıca denenebilir. Hızlandırma isteği her işlemin donanımda çalıştığını kanıtlamaz. Ön testten geçen adaylarda 15–30 dakika, benzer parlaklık, şarj durumu ve ortam sıcaklığında ölçün. Engel sayısı, yeri, kaçırılan ve hatalı algılanan olaylar için ayrı bir gözlem kaydı gereklidir.
6. Oturumu Durdur ile bitirin. Bilgisayarda ölçüm raporu almak için aşağıdaki ilk komutu kullanın. İkinci komut yalnız seçili kaynak kaydın fotoğraflarını da aktarır. Kimlik, raporda Kaynak kayıt satırında bulunur. Uygulama kendi başına bilgisayara dosya göndermez.

~~~powershell
.\tools\phone.ps1 -Mode Report
.\tools\phone.ps1 -Mode Pictures -Session '<kaynak-oturum-kimliği>'
~~~

Rapor yolu reports/device/rapor.md. Sayısal kayıt, tahmin maskeleri ve cihaz modeli ilk adımda alınır. Görüntüler seçildiyse yerel HTML galeri kaynak, PIDNet, YOLO, PP ve SwiftNet çıktılarını hizalar. Alt orta bölgedeki uyuşmazlık ile inceleme sırasını belirler. Telefonda fotoğraf silmek bilgisayara önceden aktarılan kopyayı silmez. USB çekimi yalnız yetkili ADB ve debug uygulamasının kendi run-as erişimiyle çalışır.

## Ölçüm tanımları

- frames.csv ile giriş hazırlığı, çalışma motoru, son işlem, toplam süre ve görüntünün uygulamaya ulaşmasından maskenin hazır olmasına kadar geçen süre izlenir. Saat tabanı Camera2 REALTIME ile uyumluysa sensör zamanından maske hazır olana dek geçen süre age_ms alanına yazılır. Boş değer ölçülemeyen örneği belirtir. Ses veya titreşim başlangıcı bu sürede yoktur.
- health.csv saniyelik kamera teslimi, üretilen maskeler, işçi doluyken atlanan RGB örnekleri, yeni derinlik, pil yüzdesi, Android termal düzeyi ve PSS belleğini tutar. Atlanan sayısı sürücü kayıplarını ve bilinçli örnekleme sınırını içermez. Pil yüzdesi enerji ölçeri yerine geçmez. change alanı ardışık maskelerin ham piksel farkıdır, kamera hareketi telafi edilmemiştir.
- depth.csv işlenen güncel derinlik zamanını, merkez kapsamasını, filtrelenmiş toplam nokta sayısını ve varsa aday mesafesini kaydeder. scene.csv kararları, signals.csv çıkış isteklerini, quality.csv görüntü özetini, replayed.csv kayıt üzerinden hesaplanan kararları içerir. Ham derinlik görüntüleri saklanmaz. Kayıt açıksa yerel 3B noktalar ve kamera pozları cihaz içinde tekrar işlenebilir.
- Render edilen 256 piksel uzun kenarlı maskeler PGM olarak yazılır. 0 diğer, 1 yol ve 2 kaldırım. Dört modelin maskelerinde 5 bordür, 7 arazi, 9 merdiven, 10 kaplamalı patika, 11 yaya geçidi. Dört modelin sekiz sınıftaki uyuşmazlığı ayrıca verilir. Üç sınıflı referans kıyasında ek sınıflar diğer olarak gruplanır. Bilgisayarda elle işaretlenen tek kanallı PNG dosyaları reports/device/<kaynak-id>/labels/0001.png biçiminde eklenebilir. Etiket 0 yok say, 1 yol, 2 kaldırım, 3 diğer. Maske ve fotoğraf aynı yönde ve kadrajda olmalı. Sonra .tools/py/Scripts/python.exe tools/review.py çalıştırılır.
- Yolun kaldırım sanılma oranı gerçek yol içindeki kaldırım tahminidir. Kaldırım yakalama gerçek kaldırımın doğru bulunan payıdır. IoU kesişim alanını birleşim alanına böler. Paydası olmayan oran eksik bırakılır. Tam görüntü ve alt orta bölge ayrı raporlanır. Etiketsiz sahnede doğruluk hesaplanmaz.
- Canlı araştırma hedefleri ≥5 yeni maske/sn ve P95 maske yaşı ≤300 ms. Bunlar ölçülmüş sonuç değildir. ARCore ile ve yalnız ARCore koşullarında engel kaçırma karşılaştırılmadan hız tek başına seçim ölçütü olamaz.

## Yeniden üretme

Windows x64, CPython 3.12, uv, Android SDK 36 ve JDK 21. Başka makinede local.properties içinde sdk.dir yolunu ayarlayın. Eğitim dosyaları ve modeller Git’e eklenmez. [Eğitim kayıtlarını](docs/MIMARI.md#sanpo-modelleri) yerel .tools/sanpo_mobile dizinine koyun. Yükseltirken varsa pidnet_s.tflite, pp-tiny.onnx, walk8.onnx ve yolo26n-sem.onnx dosyalarını app/src/main/assets/models dışına yedekleyin. PP ve YOLO’nun iki aşamalı sürümleri yeniden üretilir.

~~~powershell
uv venv .tools/py --python 3.12
uv pip install --python .tools/py/Scripts/python.exe -r tools/requirements.txt
uv venv .tools/surfaces-env --python 3.12
uv pip install --python .tools/surfaces-env/Scripts/python.exe torch==2.8.0 torchvision==0.23.0 --index-url https://download.pytorch.org/whl/cpu
uv pip install --python .tools/surfaces-env/Scripts/python.exe onnx==1.17.0 onnxruntime==1.22.0 numpy==2.5.5 pillow==13.0.0 ultralytics==8.4.254 requests
.\.tools\py\Scripts\python.exe tools/prepare_models.py
.\.tools\py\Scripts\python.exe tools/smoke.py --samples-only
.\.tools\surfaces-env\Scripts\python.exe tools/export_sanpo.py
.\.tools\surfaces-env\Scripts\python.exe tools/swift_mobile.py
.\.tools\py\Scripts\python.exe tools/smoke.py
.\tools\prepare_experiments.ps1
.\.tools\py\Scripts\python.exe tools/test_review.py
.\gradlew.bat -PsanpoHost :core:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
~~~

prepare_experiments.ps1 isteğe bağlı Outdoor 238 modelini üretir. -PsanpoHost seçeneği Kotlin çıkarımını masaüstü ONNX Runtime ve Robolectric ile ayrıca sınar. Model referans kareleri yalnız test APK’sına girer. Android cihazında kamera, ARCore, ses ve NNAPI ayrıca denenmelidir.
