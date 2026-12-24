# Görme Asistanı

Görme engelli kullanıcılar için Android toplu taşıma asistanı. Proje durağa yürürken
engel uyarısı, ESHOT hat numarasını okuma, durak takibi ve sesli iniş bildirimini kapsar.

Ana uygulamada cihaz üzerinde ONNX algılama ve sesli engel uyarısı var.
Özelliklerin doğrulama durumunu ve sıradaki işleri [proje dokümantasyonundan](docs/README.md)
takip edin.

**Güncel prototip kararı:** Danışman geri bildirimiyle mevcut Adım Lab üzerinde
tek semantik segmentasyon + derinlik + GPS + ses hattı geliştiriliyor.
Canlı aday YOLO26n-sem 7. tur; ayrı nesne modeli/V3 entegrasyonu durduruldu.
Ana `android/` uygulaması korunuyor. Kaçınma yönleri ve mesafe anonsu
doğrulama bekliyor. [Karar](docs/adr/0012-semantik-derinlik-yaya-prototipi.md)
ve [test/cihaz raporu](benchmark/results/semantik-yaya-prototipi-2026-12-24.md).

## Klasörler

| Klasör | İçerik |
|---|---|
| [`android/`](android/) | Android uygulaması (Kotlin, Jetpack Compose, CameraX), çok modüllü Gradle projesi |
| [`ml/`](ml/) | Model araştırması, export ve masaüstü değerlendirme (Python) |
| [`benchmark/`](benchmark/) | Ortak test seti tanımı, metrikler, sonuç şablonları |
| [`docs/`](docs/README.md) | Güncel proje durumu ve mimari karar kayıtlarına bağlantılar |
| [`CLAUDE.md`](CLAUDE.md) | Mimari kurallar, modül sınırları, güvenlik ilkeleri (ekip + yapay zekâ asistanı için) |

## Android kurulumu

1. **Android Studio**'nun güncel kararlı sürümünü kurun: <https://developer.android.com/studio>.
   JDK ayrıca kurmanız gerekmez, Android Studio kendi JDK'sıyla gelir.
2. Android Studio'da **`android/` klasörünü** açın (repo kökünü değil).
3. İlk açılışta Gradle eşitlemesi gerekli dosyaları indirir. SDK Manager eksik bileşen
   isterse **Android SDK Platform 37** ve **Build-Tools 36+** kurun.
4. Tableti hazırlayın (Samsung Galaxy Tab A9+):
   - Ayarlar → Tablet hakkında → Yazılım bilgileri → **Yapım numarası**na 7 kez dokunun.
   - Ayarlar → Geliştirici seçenekleri → **USB hata ayıklama**yı açın.
   - USB ile bağlayın ve tabletteki "USB hata ayıklamaya izin ver?" sorusunu onaylayın.
5. Android Studio'da **Run ▶** düğmesine basın (veya terminalde aşağıdaki komutu çalıştırın).

```bash
cd android && ./gradlew installBitirmeDebug
```

6. **Türkçe ses kontrolü:** Ekranda "Türkçe ses verisi eksik" yazarsa tablette
   Ayarlar → Genel yönetim → Metin okuma çıkışı → tercih edilen motor → Türkçe ses paketini indirin.

Açılış ekranı **ARCore derinlik desteği**ni de gösterir. Bu bilgiyi
[ADR 0001](docs/adr/0001-derinlik-arcore-vs-depth-anything-v2.md)'e not edin.

### Testler

```bash
cd android && ./gradlew test
```

## Python (ml/) kurulumu

Python 3.12 önerilir.

```bash
cd ml && python -m venv .venv && .venv/Scripts/activate && pip install -r requirements.txt
```

(macOS/Linux'ta `source .venv/bin/activate`.) GPU için önce PyTorch'u
[pytorch.org](https://pytorch.org/get-started/locally/) komutuyla kurun. Ayrıntılar: [`ml/README.md`](ml/README.md).

## Gizli bilgiler ve büyük dosyalar

- API anahtarları (harita vb.) `android/local.properties` veya `android/secrets.properties`
  içine yazılır. İkisi de `.gitignore`'da. **Koda anahtar yazmayın.**
- Model ağırlıkları (`.pt`, `.onnx`, `.tflite`) ve veri setleri git'e girmez. Paylaşmak gerekirse
  GitHub Release asset'i veya Git LFS kullanılır (bkz. [`.gitattributes`](.gitattributes)).
- Keystore (`*.jks`, `*.keystore`) asla commit'lenmez.

## Çalışma akışı

`main` korunur. Her iş bir branch'te yapılır (`feature/...`, `ml/...`, `docs/...`), PR ile birleştirilir.

## Adım Lab araştırma projesi

Ekip arkadaşının bağımsız deney projesi depo kökündeki `app/`, `core/`,
`sanpo_colab/` ve `tools/` klasörlerinde bulunur. Kurulum, model sonuçları ve
saha sınırları için [Adım Lab rehberine](ADIM_LAB.md) bakın. Ana toplu taşıma
uygulaması `android/` altında kalır; iki uygulama arasında entegrasyon yapılmadı.

---

## Adım Lab 0.7 · Dört SANPO modeliyle Android saha deneyi

**Bağımsız deney dalı** · `deney/adim-lab-05-pidnet-sanpo` · Android 0.7.0

Bu çalışma, telefon kamerasının kaldırım tahminini ARCore derinliği ve isteğe bağlı GPS rotasıyla birlikte inceliyor. Göğüs kamerası görüntülerinde eğittiğimiz dört modelin taşıt yolunu ne sıklıkla kaldırım sandığını ölçüyoruz. Katkı isteklerini bu dala yönlendirin.

| Nereden başlayayım? | İçerik |
|---|---|
| [Mimari ve ilk katkı](docs/MIMARI.md) | Klonlama, veri akışı, karar gerekçeleri ve yeni model entegrasyonu |
| [PIDNet-S eğitimi](sanpo_colab/README.md) | Veri hazırlığı, Colab, eğitim ayarları ve tur seçimi |
| [Dört modelin sonuçları](docs/results/sanpo/dort_model.md) | Doğrulama ve stres ölçümleri, sınıf hataları ve sınırlamalar |
| [Android kurulumu](#yeniden-üretme) ve [deney planı](docs/YON-05.md) | APK üretimi, model karşılaştırma, GPS ve ses deneyleri |

### Hangi modeli kullanıyoruz?

**ARCore olmadan** ana ekranda **Dört modeli karşılaştır → Yalnız kamera ile kaydet** seçin. Uygulama 30 saniye boyunca en fazla 90 kare kaydeder ve dört modeli aynı görüntüler üzerinde sırayla çalıştırır. Derinlik, mesafe ve yön ölçülmez. Tek modeli canlı denemek için **Gelişmiş → Canlı test** altında ARCore Raw Depth kapalıyken modeli seçin.

**ARCore ile** karşılaştırma penceresinden **ARCore ile kaydet** seçin. **Saha testini başlat** varsayılan olarak PP-MobileSeg-Tiny 3. turu CPU ve ARCore Raw Depth ile kullanır. **Yön deneyi · GPS ve ses** ve **Gelişmiş** bölümlerinde dört model de seçilebilir.

| Model | Veri ve tur | Girdi | Doğrulamada yol → kaldırım ↓ | Alt orta bölgede aynı hata ↓ |
|---|---|---|---:|---:|
| PP-MobileSeg-Tiny | SANPO 3 | 512 × 288 | %10,59 | %12,84 |
| PIDNet-S | SANPO 5 | 512 × 288 | %5,45 | %7,07 |
| YOLO26n-sem | SANPO 7 | 512 × 288 | %5,95 | %7,82 |
| SwiftNet-R18 | SANPO 10 | 512 × 288 | %4,81 | %6,82 |

Değerler ağırlık dosyalarındaki eğitim doğrulamasından gelir. PP 10 ve PID 6 daha yüksek mIoU elde etse de burada seçilen turların taşıt yolunu kaldırım olarak işaretleme oranı daha düşük. SwiftNet 10 doğrulamada en yüksek mIoU değerini aldı. YOLO 7, YOLO 10’a göre hem doğrulamada hem stres grubunda daha az yolu kaldırım olarak etiketledi. Bunlar eğitim doğrulaması ve stres ölçümleridir. Telefonda hız ve saha performansı ayrıca ölçülmelidir. [Model dosyaları, etiketler ve kontroller](docs/MIMARI.md#sanpo-modelleri).

**Yalnızca gözetimli ölçüm.** Görüş dışına çıkan baş hizası engelinin unutulabildiği ve keskin dönüşte yön tonunun kesilebildiği sentetik testlerde görüldü. Model güncellemesi bu iki karar sorununu çözmez.

### Uygulama ve saha kılavuzu

Kotlin ve Jetpack Compose ile oluşturulmuş Android araştırma uygulaması. Dört modeli aynı sahnede karşılaştırır. ARCore Raw Depth ve kamera pozuyla zemin, engel, hareket, yüzey ve çarpışma olasılığını birlikte inceler. Saha modunda Türkçe konuşma, stereo uyarı ve titreşim bulunur. Henüz bir hareket yardımı olarak kullanılamaz. Yeşil alan, alternatif açı ve sessizlik geçiş izni vermez.

### Yön, GPS ve ses deneyi

Ana ekrandaki **Yön deneyi · GPS ve ses** bölümünde model, rota, ses ve deney ayarlarını bulabilirsiniz. [Mobilio karşılaştırması, ölçümler ve deney sırası](docs/YON-05.md) · [Yön ekranı](docs/screens/guidance.png) · [İşlem seçenekleri](docs/screens/experiments.png) · [Kişisel ses deneyi](docs/screens/personal.png)

**İlk yön deneyinde** PP-MobileSeg ve ARCore Raw Depth ayarını koruyun. SwiftNet-R18 diğer üç modelle aynı açılır listede yer alır. **Tek kameradan derinlik** ölçüm amaçlıdır. Bu deneyde ok, yön sesi ve dönüş anonsu kapalıdır.

1. **Sesi ayarla ve dene** bölümünde düşük sesle başlayın. Sağ, orta ve soldan gelen çift tonu dinleyin. Altı denemeyi doğru bitirip **Kaydet ve çift tonu aç** seçin. İsterseniz ardından **Kişisel ses deneyi** ile ayarları oturarak karşılaştırın. Önceki sürümden geçen kullanıcıların yön sesini yeniden doğrulaması gerekir.
2. İlk testi **GPS ile rota izle** kapalıyken yapın. Modeli seçip **Yerel deneyi başlat** düğmesine dokunun. Gören gözlemciyle trafiğe kapalı alanda, önce sabit durarak deneyin. Yön deneyinde tek ton uyarı, çift ton ve ok önerilen doğrultu içindir. Standart saha testinde tek tonun geldiği taraf tehlikeyi belirtir.
3. GPS isterseniz kesin konum iznini verin. Tek parça bir GPX seçin veya **Adres / ses → Hedefi söyle → Hedefi bul** yolunu izleyin. Çevrimiçi hedefi seçmek başlangıç ve hedefi rota sunucusuna gönderir. **Otomatik rota yenile** açıksa kalıcı sapmada konum ve hedef yeniden gönderilir. **Rotalı deneyi başlat** için başlangıç yakınında güncel GPS ölçümü gerekir. Uygulama rotayı bellekte tutar.
4. Gözlemci beklenen yönü işaretleyip aralığı bitirir. **Durdur ve kaydet** sonrası ZIP veya USB ile ölçümler alınabilir. Adres ve GPS koordinatları rapora yazılmaz.

### İlk saha denemesi · USB bağlantısız

[Ana ekranı açın](docs/screens/quick.png). Bu görüntü Robolectric testinde oluşturuldu. İlk kullanımda Gelişmiş bölümüne girmeniz gerekmez.

1. **Kurulumdan sonra kabloyu çıkarın.** Gören bir gözlemciyle, trafiğe kapalı, düz ve izinli bir dış mekânda durun. Arka kamerayı önünüzdeki alana çevirip telefonu göğüs hizasında dik tutun. İlk denemeyi yürümek zorunda kalmadan yapın. Kamera iznini verin. Google Play AR hizmeti kurulumu istenirse kurulumdan sonra testi yeniden başlatın.
2. **Saha testini başlat** ile canlı denemeyi açın. Telefonu yavaşça yana hareket ettirip derinlik ölçümünü bekleyin. Bir gözlemci, sabit durduğunuz sırada görüş alanına örneğin bir karton kutu yerleştirip kaldırabilir. Yaklaşık bir dakika deneyin. İlk ayar PP-MobileSeg-Tiny, CPU ve ARCore Raw Depth kullanır. Türkçe çevrimdışı ses, uyarı tonu ve titreşim açıktır. Sesin geldiği taraf olası tehlikenin tarafıdır. Bu mod fotoğraf kaydetmez.
3. **Durdur ve kaydet** düğmesine dokunun. **Sonuçlar kaydedildi** yazısı dosyalar kapandıktan sonra çıkar. Bu mesaj kayıt durumunu bildirir. Ekrandaki derinlik, model ve ses uyarılarını ayrıca kontrol edin.
4. **Dört modeli karşılaştır** ile yüz veya plaka içermeyen bir alan seçin. **Yalnız kamera ile kaydet** veya **ARCore ile kaydet** seçeneklerinden birini kullanın. İkinci seçenek kamera pozlarını ve yerel 3B noktaları da saklar. Süre ilk görüntüyle başlar. Bu aşamada canlı sesli uyarı verilmez. Ardından kamera kapanır ve dört model aynı kareleri işler. **Dört sonuç ve kayıt onayı gelene kadar uygulamayı açık tutun.** Süreler işlem hızını gösterir. Doğruluk için referans gerekir.
5. **Test geçmişi** bölümünde biten oturumlar görünür. Ekranı kilitlemek veya başka uygulamaya geçmek testi kesebilir. Erken durdurduğunuz kaydın kareleri yazılmışsa geçmişteki **Karşılaştır** düğmesiyle tekrar işleyebilirsiniz. Zorla kapatılan uygulamanın son oturumu kaybolabilir. Sonuçları almadan uygulamayı kaldırmayın veya verilerini temizlemeyin.

#### Sonuçları nasıl alacağız?

- **USB varsa** bilgisayara testten sonra bağlayın. Yetkili debug bağlantısı ile aşağıdaki Report işlemi tüm kapanmış oturumları okur. Karşılaştırma maskeleri alınır. Fotoğrafları almak ayrı bir işlemdir.
- **USB yoksa** son ekrandan **Son raporu ZIP olarak kaydet** düğmesini kullanın. Geçmişteki **ZIP kaydet** de aynı işlemi yapar. Saha testi ve model karşılaştırması için ayrı birer ZIP alın. Model karşılaştırmasının ZIP'i, kaynak kamera kaydının ölçümlerini de kapsar. ZIP içinde cihaz modeli, oturum zamanları, model kimlikleri, ölçümler ve olaylar bulunur. JPEG, maske, kamera pozu ve nokta bulutu dışarı aktarılmaz. Dosya seçicide yerel bir klasör seçin. İnceleme için dosyayı ayrıca iletmeniz gerekir. Otomatik aktarım yapılmaz.
- Görüntü ve 3B kaydı kaldırmak için **Gelişmiş → Karşılaştır** bölümünden kaynak kaydı seçip silme seçeneğini onaylayın. Sayısal sonuçlar ve model maskeleri kalır.
- ZIP raporunu bilgisayarda okumak için proje kökünde `.\.tools\py\Scripts\python.exe tools/review.py --archive "C:\...\Adim-....zip"` kullanılır. Her ZIP ayrı bir `reports/imported/adim-.../rapor.md` dosyasına işlenir. USB ile alınan dosyalar korunur.

**Gelişmiş bölümünde** tek model, sensör, gözlemci işaretleri ve kayıt ayarları bulunur. [0.2 cihaz test planı](docs/SAHA-02.md) · [Saha ayarları](docs/screens/field.png) · [Canlı test ayarları](docs/screens/preview.png)

[Harvard ile teknik karşılaştırma](docs/KARARLAR.md) · [Önceki sürümün dört karelik kontrolü](docs/results/sanpo/sonuc.md) · [Test ekranı](docs/screens/preview.png)

0.7 sürümünde dört eğitim karesiyle yapılan yerel kontrolün raporu `reports/sanpo/sonuc-07.md` dosyasında, görselleri `reports/sanpo/masks-07/gallery.html` sayfasında bulunur. Bu örnekler bağımsız doğruluk ölçümü için kullanılamaz.

### Yerel derleme çıktıları

- Uygulama `app/build/outputs/apk/debug/app-debug.apk` içinde. Test paketi `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` içinde. Android 9 veya üstü, arm64-v8a ya da x86_64 için derlendi. Kamera izni çalışma anında istenir.
- Gradle 8.14.1, AGP 8.11.1, Kotlin 2.2.21, JDK 21 ve Android SDK 36 kullanıldı. Kendi SDK yolunuzu local.properties içinde tanımlayın.
- app modülü Android ekranı, kamera, oturum, veri ve model adaptörlerini içerir. core, Android'den bağımsız sınıf eşleme, maske geometrisi, yüzdelikler ve derinlik hesabını içerir. tools dizinindeki Python ortamı sadece hazırlama, kontrol ve raporlama içindir.
- Bu APK SANPO ile eğitilmiş PP, PIDNet, YOLO ve SwiftNet’i ve derinlik modellerini içerir. Görüntü işleme cihazda gerçekleşir. Çevrimiçi rota, adres ve ses tanıma harici hizmet kullanabilir. Kayıtlar ve model ağırlıkları Git kapsamı dışında. Bu araştırma paketi mağaza dağıtımı için hazırlanmadı.

### Cihaz bağlantısı

PowerShell 7 içinde proje kökünden çalıştırılır. USB hata ayıklama için telefon sahibi bilgisayarı yetkilendirir. Birden çok telefonda -Serial ile hedef açıkça seçilir.

~~~powershell
.\tools\phone.ps1 -Mode Check
.\tools\phone.ps1 -Mode InstallTest
~~~

InstallTest iki debug paketini yükler. İki cihaz testi yüzey ve derinlik modellerinin açılmasını, çıktı şekillerini ve hazır SANPO karesinde bilgisayar ile maske uyumunu sınar. PP, PIDNet, YOLO ve SwiftNet için %99 piksel uyumu teknik kontrol eşiğidir. Bu eşik model doğruluğunu ölçmez. Kamera ve ARCore ayrı test edilir. İki test geçerse ana ekran açılır. Uygulama ve veri silme komutu yoktur.

Canlı ölçümleri izlemek için uygulama açıldıktan sonra PowerShell içinde `.\tools\phone.ps1 -Mode Live` çalıştırılır. Komut yalnız uygulama sürecinin AdimLive etiketli satırlarını izler. Ctrl+C izlemeyi durdurur.

### Gelişmiş bölümünde saha protokolü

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

### Ölçüm tanımları

- frames.csv ile giriş hazırlığı, çalışma motoru, son işlem, toplam süre ve görüntünün uygulamaya ulaşmasından maskenin hazır olmasına kadar geçen süre izlenir. Saat tabanı Camera2 REALTIME ile uyumluysa sensör zamanından maske hazır olana dek geçen süre age_ms alanına yazılır. Boş değer ölçülemeyen örneği belirtir. Ses veya titreşim başlangıcı bu sürede yoktur.
- health.csv saniyelik kamera teslimi, üretilen maskeler, işçi doluyken atlanan RGB örnekleri, yeni derinlik, pil yüzdesi, Android termal düzeyi ve PSS belleğini tutar. Atlanan sayısı sürücü kayıplarını ve bilinçli örnekleme sınırını içermez. Pil yüzdesi enerji ölçeri yerine geçmez. change alanı ardışık maskelerin ham piksel farkıdır, kamera hareketi telafi edilmemiştir.
- depth.csv işlenen güncel derinlik zamanını, merkez kapsamasını, filtrelenmiş toplam nokta sayısını ve varsa aday mesafesini kaydeder. scene.csv kararları, signals.csv çıkış isteklerini, quality.csv görüntü özetini, replayed.csv kayıt üzerinden hesaplanan kararları içerir. Ham derinlik görüntüleri saklanmaz. Kayıt açıksa yerel 3B noktalar ve kamera pozları cihaz içinde tekrar işlenebilir.
- Render edilen 256 piksel uzun kenarlı maskeler PGM olarak yazılır. 0 diğer, 1 yol ve 2 kaldırım. Dört modelin maskelerinde 5 bordür, 7 arazi, 9 merdiven, 10 kaplamalı patika, 11 yaya geçidi. Dört modelin sekiz sınıftaki uyuşmazlığı ayrıca verilir. Üç sınıflı referans kıyasında ek sınıflar diğer olarak gruplanır. Bilgisayarda elle işaretlenen tek kanallı PNG dosyaları reports/device/<kaynak-id>/labels/0001.png biçiminde eklenebilir. Etiket 0 yok say, 1 yol, 2 kaldırım, 3 diğer. Maske ve fotoğraf aynı yönde ve kadrajda olmalı. Sonra .tools/py/Scripts/python.exe tools/review.py çalıştırılır.
- Yolun kaldırım sanılma oranı gerçek yol içindeki kaldırım tahminidir. Kaldırım yakalama gerçek kaldırımın doğru bulunan payıdır. IoU kesişim alanını birleşim alanına böler. Paydası olmayan oran eksik bırakılır. Tam görüntü ve alt orta bölge ayrı raporlanır. Etiketsiz sahnede doğruluk hesaplanmaz.
- Canlı araştırma hedefleri ≥5 yeni maske/sn ve P95 maske yaşı ≤300 ms. Bunlar ölçülmüş sonuç değildir. ARCore ile ve yalnız ARCore koşullarında engel kaçırma karşılaştırılmadan hız tek başına seçim ölçütü olamaz.

### Yeniden üretme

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
.\.tools\py\Scripts\python.exe tools/smoke.py
.\tools\prepare_experiments.ps1
.\.tools\py\Scripts\python.exe tools/test_review.py
.\gradlew.bat -PsanpoHost :core:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
~~~

prepare_experiments.ps1 isteğe bağlı Outdoor 238 modelini üretir. -PsanpoHost seçeneği Kotlin çıkarımını masaüstü ONNX Runtime ve Robolectric ile ayrıca sınar. Model referans kareleri yalnız test APK’sına girer. Android cihazında kamera, ARCore, ses ve NNAPI ayrıca denenmelidir.
