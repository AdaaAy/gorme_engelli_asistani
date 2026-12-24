# Adım Lab 0.5 · Android dış mekân algılama ve SANPO ile PIDNet-S eğitimi

Bu belge 0.5 sürümünün tarihsel rehberidir. Güncel tek model prototipi ve
kapalı kaçınma/mesafe yetkisi için [ADR 0012](docs/adr/0012-semantik-derinlik-yaya-prototipi.md)
ve [doğrulama raporunu](benchmark/results/semantik-yaya-prototipi-2026-12-24.md)
esas alın; aşağıdaki eski varsayılanları güncel saha ayarı olarak kullanmayın.

**Bağımsız deney dalı** · `deney/adim-lab-05-pidnet-sanpo` · Android 0.5.0

Bu çalışma, telefon kamerasının kaldırım tahminini ARCore derinliği ve isteğe bağlı GPS rotasıyla birlikte inceliyor. Aynı zamanda göğüs kamerası görüntülerinde eğittiğimiz PIDNet-S'in yolu ne sıklıkla kaldırım sandığını ölçüyoruz. Eski dallardan bağımsız bir geçmişle başlıyoruz. Katkı isteklerini bu dala yönlendirin.

| Nereden başlayayım? | İçerik |
|---|---|
| [Mimari ve ilk katkı](docs/MIMARI.md) | Klonlama, veri akışı, karar gerekçeleri ve yeni model entegrasyonu |
| [PIDNet-S eğitimi](sanpo_colab/README.md) | Veri hazırlığı, Colab, eğitim ayarları ve tur seçimi |
| [Sonuç raporu](docs/results/sanpo/PIDNet_05_06.md) | Doğrulama ve stres ölçümleri, sınıf hataları ve sınırlamalar |
| [Android kurulumu](#yeniden-üretme) ve [deney planı](docs/YON-05.md) | APK üretimi, model karşılaştırma, GPS ve ses deneyleri |

## Hangi modeli kullanıyoruz?

Android'de varsayılan PP-MobileSeg-Tiny ve ARCore Raw Depth. Uygulamadaki PIDNet-S hazır Cityscapes ağırlıklarını kullanıyor. **SANPO ile eğittiğimiz 5. ve 6. tur modelleri henüz uygulamaya bağlanmadı.**

| Doğrulama ölçüsü | 5. tur | 6. tur |
|---|---:|---:|
| mIoU ↑ | %54,08 | %57,07 |
| Yol → kaldırım ↓ | %5,45 | %9,23 |
| Alt orta yol → kaldırım ↓ | %7,07 | %13,01 |
| Kaldırım IoU ↑ | %83,13 | %82,69 |

6. tur ortalama sınıf başarısında önde. 5. tur kritik yol karışmalarında daha az hata yapıyor. Stres kümesinde iki turun da kaldırım kesinliği %5'in altında. Bu nedenle ikisini de araştırma referansı olarak tutuyoruz. Fiziksel telefon ve kontrollü saha doğrulaması bekliyor.

## Uygulama ve saha kılavuzu



Kotlin ve Jetpack Compose ile oluşturulmuş Android araştırma uygulaması. Üç hazır modeli aynı sahnede karşılaştırır. ARCore Raw Depth ve kamera pozuyla zemin, engel, hareket, yüzey ve çarpışma olasılığını birlikte inceler. Saha modunda Türkçe konuşma, stereo uyarı ve titreşim bulunur. Henüz bir hareket yardımı olarak kullanılamaz. Yeşil alan, alternatif açı ve sessizlik geçiş izni vermez.

## Yön, GPS ve ses deneyi

Ana ekrandaki **Yön deneyi · GPS ve ses** bölümünde model, rota, ses ve deney ayarlarını bulabilirsiniz. [Mobilio karşılaştırması, ölçümler ve deney sırası](docs/YON-05.md) · [Yön ekranı](docs/screens/guidance.png) · [İşlem seçenekleri](docs/screens/experiments.png) · [Kişisel ses deneyi](docs/screens/personal.png)

**İlk denemede** PP-MobileSeg ve ARCore Raw Depth ayarını koruyun. **Sekiz yüzey modeli** seçeneği Mapillary ile önceden eğitilmiş SwiftNet R18'i açar. 512 ve 384 piksel ayrı ayrı denenebilir. **Üç modeli karşılaştır** eski kayıtlarla uyum için PP, PIDNet ve YOLO'yu içerir. **Tek kameradan derinlik** ölçüm amaçlıdır. Bu deneyde ok, yön sesi ve dönüş anonsu kapalıdır.

1. **Sesi ayarla ve dene** bölümünde düşük sesle başlayın. Sağ, orta ve soldan gelen çift tonu dinleyin. Altı denemeyi doğru bitirip **Kaydet ve çift tonu aç** seçin. İsterseniz ardından **Kişisel ses deneyi** ile ayarları oturarak karşılaştırın. Önceki sürümden geçen kullanıcıların yön sesini yeniden doğrulaması gerekir.
2. İlk testi **GPS ile rota izle** kapalıyken yapın. Modeli seçip **Yerel deneyi başlat** düğmesine dokunun. Gören gözlemciyle trafiğe kapalı alanda, önce sabit durarak deneyin. Yön deneyinde tek ton uyarı, çift ton ve ok önerilen doğrultu içindir. Standart saha testinde tek tonun geldiği taraf tehlikeyi belirtir.
3. GPS isterseniz kesin konum iznini verin. Tek parça bir GPX seçin veya **Adres / ses → Hedefi söyle → Hedefi bul** yolunu izleyin. Çevrimiçi hedefi seçmek başlangıç ve hedefi rota sunucusuna gönderir. **Otomatik rota yenile** açıksa kalıcı sapmada konum ve hedef yeniden gönderilir. **Rotalı deneyi başlat** için başlangıç yakınında güncel GPS ölçümü gerekir. Uygulama rotayı bellekte tutar.
4. Gözlemci beklenen yönü işaretleyip aralığı bitirir. **Durdur ve kaydet** sonrası ZIP veya USB ile ölçümler alınabilir. Adres ve GPS koordinatları rapora yazılmaz.

## İlk saha denemesi · USB bağlantısız

[Ana ekranı açın](docs/screens/quick.png). Bu görüntü Robolectric testinde oluşturuldu. İlk kullanımda Gelişmiş bölümüne girmeniz gerekmez.

1. **Kurulumdan sonra kabloyu çıkarın.** Gören bir gözlemciyle, trafiğe kapalı, düz ve izinli bir dış mekânda durun. Arka kamerayı önünüzdeki alana çevirip telefonu göğüs hizasında dik tutun. İlk denemeyi yürümek zorunda kalmadan yapın. Kamera iznini verin. Google Play AR hizmeti kurulumu istenirse kurulumdan sonra testi yeniden başlatın.
2. **Saha testini başlat** ile canlı denemeyi açın. Telefonu yavaşça yana hareket ettirip derinlik ölçümünü bekleyin. Bir gözlemci, sabit durduğunuz sırada görüş alanına örneğin bir karton kutu yerleştirip kaldırabilir. Yaklaşık bir dakika deneyin. İlk ayar PP-MobileSeg-Tiny, CPU ve ARCore Raw Depth kullanır. Türkçe çevrimdışı ses, uyarı tonu ve titreşim açıktır. Sesin geldiği taraf olası tehlikenin tarafıdır. Bu mod fotoğraf kaydetmez.
3. **Durdur ve kaydet** düğmesine dokunun. **Sonuçlar kaydedildi** yazısı dosyalar kapandıktan sonra çıkar. Bu mesaj kayıt durumunu bildirir. Ekrandaki derinlik, model ve ses uyarılarını ayrıca kontrol edin.
4. **Üç modeli karşılaştır** seçeneği ayrı bir deney başlatır. Yüz veya plaka içermeyen bir sahnede **30 saniye kaydet** ile onay verin. Telefon en fazla 90 fotoğraf, kamera pozları ve yerel 3B noktalar saklar. Süre ilk görüntüyle başlar. Bu aşamada canlı sesli uyarı verilmez. Ardından kamera kapanır ve aynı kareleri PIDNet-S, YOLO26n-sem ve PP-MobileSeg-Tiny sırayla işler. **3 modelin sonuçları ve kayıt onayı gelene dek uygulamayı açık tutun.** Süreler telefonun hızını gösterir. Doğruluk için referans gerekir.
5. **Test geçmişi** bölümünde biten oturumlar görünür. Ekranı kilitlemek veya başka uygulamaya geçmek testi kesebilir. Erken durdurduğunuz kaydın kareleri yazılmışsa geçmişteki **Karşılaştır** düğmesiyle tekrar işleyebilirsiniz. Zorla kapatılan uygulamanın son oturumu kaybolabilir. Sonuçları almadan uygulamayı kaldırmayın veya verilerini temizlemeyin.

### Sonuçları nasıl alacağız?

- **USB varsa** bilgisayara testten sonra bağlayın. Yetkili debug bağlantısı ile aşağıdaki Report işlemi tüm kapanmış oturumları okur. Karşılaştırma maskeleri alınır. Fotoğrafları almak ayrı bir işlemdir.
- **USB yoksa** son ekrandan **Son raporu ZIP olarak kaydet** düğmesini kullanın. Geçmişteki **ZIP kaydet** de aynı işlemi yapar. Saha testi ve model karşılaştırması için ayrı birer ZIP alın. Model karşılaştırmasının ZIP'i, kaynak kamera kaydının ölçümlerini de kapsar. ZIP içinde cihaz modeli, oturum zamanları, model kimlikleri, ölçümler ve olaylar bulunur. JPEG, maske, kamera pozu ve nokta bulutu dışarı aktarılmaz. Dosya seçicide yerel bir klasör seçin. İnceleme için dosyayı ayrıca iletmeniz gerekir. Otomatik aktarım yapılmaz.
- Görüntü ve 3B kaydı kaldırmak için **Gelişmiş → Karşılaştır** bölümünden kaynak kaydı seçip silme seçeneğini onaylayın. Sayısal sonuçlar ve model maskeleri kalır.
- ZIP raporunu bilgisayarda okumak için proje kökünde `.\.tools\py\Scripts\python.exe tools/review.py --archive "C:\...\Adim-....zip"` kullanılır. Her ZIP ayrı bir `reports/imported/adim-.../rapor.md` dosyasına işlenir. USB ile alınan dosyalar korunur.

**Gelişmiş bölümünde** tek model, sensör, gözlemci işaretleri ve kayıt ayarları bulunur. [0.2 cihaz test planı](docs/SAHA-02.md) · [Saha ayarları](docs/screens/field.png) · [Canlı test ayarları](docs/screens/preview.png)

[Harvard ile teknik karşılaştırma](docs/KARARLAR.md) · [Dört karelik yerel kontrol](docs/results/sanpo/sonuc.md) · Yerel galeri · `reports/sanpo/masks/gallery.html` · [Test ekranı](docs/screens/preview.png)

## Yerel derleme çıktıları

- Uygulama `app/build/outputs/apk/debug/app-debug.apk` içinde. Test paketi `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` içinde. Android 9 veya üstü, arm64-v8a ya da x86_64 için derlendi. Kamera izni çalışma anında istenir.
- Gradle 8.14.1, AGP 8.11.1, Kotlin 2.2.21, JDK 21 ve Android SDK 36 kullanıldı. Kendi SDK yolunuzu local.properties içinde tanımlayın.
- app modülü Android ekranı, kamera, oturum, veri ve model adaptörlerini içerir. core, Android'den bağımsız sınıf eşleme, maske geometrisi, yüzdelikler ve derinlik hesabını içerir. tools dizinindeki Python ortamı sadece hazırlama, kontrol ve raporlama içindir.
- Bu APK hazır modelleri içerir. SANPO eğitimi ayrı yürütüldü. Görüntü işleme cihazda gerçekleşir. Çevrimiçi rota, adres ve ses tanıma harici hizmet kullanabilir. Kayıtlar ve indirilen modeller Git kapsamı dışında. Bu araştırma paketi mağaza dağıtımı için hazırlanmadı.

## Cihaz bağlantısı

PowerShell 7 içinde proje kökünden çalıştırılır. USB hata ayıklama için telefon sahibi bilgisayarı yetkilendirir. Birden çok telefonda -Serial ile hedef açıkça seçilir.

~~~powershell
.\tools\phone.ps1 -Mode Check
.\tools\phone.ps1 -Mode InstallTest
~~~

InstallTest iki debug paketini yükler. İki cihaz testi yüzey ve derinlik modellerinin açılmasını, çıktı şekillerini ve hazır SANPO karesinde bilgisayar ile maske uyumunu sınar. PP, PIDNet, YOLO ve paketteki SwiftNet 512 için %99 piksel uyumu teknik kontrol eşiğidir. Bu eşik model doğruluğunu ölçmez. Kamera ve ARCore ayrı test edilir. İki test geçerse ana ekran açılır. Uygulama ve veri silme komutu yoktur.

Canlı ölçümleri izlemek için uygulama açıldıktan sonra PowerShell içinde `.\tools\phone.ps1 -Mode Live` çalıştırılır. Komut yalnız uygulama sürecinin AdimLive etiketli satırlarını izler. Ctrl+C izlemeyi durdurur.

## Gelişmiş bölümünde saha protokolü

1. Telefonu dik ve göğüs hizasında tutun. İlk testi sabit konumda, trafiğe kapalı alanda, gören gözlemciyle yapın. Bu sürümle yola çıkmayın. İzinli ve kişileri tanımlamayan sahneler kullanın.
2. Canlı testte Yalnız sensör ve ARCore açık, kayıt kapalı olarak 60 saniye veri kalitesini inceleyin. Bundan sonra karşılaştırma kaydını açarak yaklaşık 30 saniye örnek alın. Kayıt hızı en çok yaklaşık 3,3 kare/sn, üst sınır 90 JPEG ve 300 yerel nokta bulutu. Ses ve GPS kaydı yapılmaz. Kaynak görüntüler ve yerel 3B veriler uygulamanın kendi alanında kalır. Karşılaştır sekmesinden seçili kaydın görüntülerini ve yerel 3B verilerini silebilirsiniz.
3. Karşılaştır sekmesinde kaydı seçin. CPU üzerinde üç model sırayla aynı JPEG'leri işler. Sıra döndürülür, her modele ayrıca üç ısınma geçişi yapılır. Süre kamera, diskten JPEG okuma ve arayüz çizimini içermez. P50 ve P95 ön işleme, model ve son işlemin toplamını gösterir. Deneyi benzer başlangıç sıcaklığında tekrarlayın.
4. AR kaydında aynı konum ve nokta bulutları da geriye dönük işlenir. Canlı testte kaydı kapatıp gören bir gözlemcinin Engel var ve Boş kontrol aralıklarını işaretlemesini sağlayın. ARCore desteği cihaz modeline göre varsayılmaz. Play hizmeti kurulumu gerekiyorsa Android kullanıcıya sorar.
5. Aynı sabit düzenle her modeli tek tek deneyin. PIDNet için GPU ayrıca denenebilir. GPU isteği her işlemin hızlandırıldığını kanıtlamaz. Ön testten geçen adaylarda 15–30 dakika, benzer parlaklık, şarj durumu ve ortam sıcaklığında ölçün. Engel sayısı, yeri, kaçırılan ve hatalı algılanan olaylar için ayrı bir gözlem kaydı gereklidir.
6. Oturumu Durdur ile bitirin. Bilgisayarda ölçüm raporu almak için aşağıdaki ilk komutu kullanın. İkinci komut yalnız seçili kaynak kaydın fotoğraflarını da aktarır. Kimlik, raporda Kaynak kayıt satırında bulunur. Uygulama kendi başına bilgisayara dosya göndermez.

~~~powershell
.\tools\phone.ps1 -Mode Report
.\tools\phone.ps1 -Mode Pictures -Session '<kaynak-oturum-kimliği>'
~~~

Rapor yolu reports/device/rapor.md. Sayısal kayıt, tahmin maskeleri ve cihaz modeli ilk adımda alınır. Görüntüler seçildiyse yerel HTML galeri kaynak, PIDNet, YOLO ve PP çıktılarını hizalar. Alt orta bölgedeki uyuşmazlık ile inceleme sırasını belirler. Telefonda fotoğraf silmek bilgisayara önceden aktarılan kopyayı silmez. USB çekimi yalnız yetkili ADB ve debug uygulamasının kendi run-as erişimiyle çalışır.

## Ölçüm tanımları

- frames.csv ile giriş hazırlığı, çalışma motoru, son işlem, toplam süre ve görüntünün uygulamaya ulaşmasından maskenin hazır olmasına kadar geçen süre izlenir. Saat tabanı Camera2 REALTIME ile uyumluysa sensör zamanından maske hazır olana dek geçen süre age_ms alanına yazılır. Boş değer ölçülemeyen örneği belirtir. Ses veya titreşim başlangıcı bu sürede yoktur.
- health.csv saniyelik kamera teslimi, üretilen maskeler, işçi doluyken atlanan RGB örnekleri, yeni derinlik, pil yüzdesi, Android termal düzeyi ve PSS belleğini tutar. Atlanan sayısı sürücü kayıplarını ve bilinçli örnekleme sınırını içermez. Pil yüzdesi enerji ölçeri yerine geçmez. change alanı ardışık maskelerin ham piksel farkıdır, kamera hareketi telafi edilmemiştir.
- depth.csv işlenen güncel derinlik zamanını, merkez kapsamasını, filtrelenmiş toplam nokta sayısını ve varsa aday mesafesini kaydeder. scene.csv kararları, signals.csv çıkış isteklerini, quality.csv görüntü özetini, replayed.csv kayıt üzerinden hesaplanan kararları içerir. Ham derinlik görüntüleri saklanmaz. Kayıt açıksa yerel 3B noktalar ve kamera pozları cihaz içinde tekrar işlenebilir.
- Render edilen 256 piksel uzun kenarlı maskeler PGM olarak yazılır. 0 diğer, 1 yol ve 2 kaldırım. Bilgisayarda elle işaretlenen tek kanallı PNG dosyaları reports/device/<kaynak-id>/labels/0001.png biçiminde eklenebilir. Etiket 0 yok say, 1 yol, 2 kaldırım, 3 diğer. Maske ve fotoğraf aynı yönde ve kadrajda olmalı. Sonra .tools/py/Scripts/python.exe tools/review.py çalıştırılır.
- Yolun kaldırım sanılma oranı gerçek yol içindeki kaldırım tahminidir. Kaldırım yakalama gerçek kaldırımın doğru bulunan payıdır. IoU kesişim alanını birleşim alanına böler. Paydası olmayan oran eksik bırakılır. Tam görüntü ve alt orta bölge ayrı raporlanır. Etiketsiz sahnede doğruluk hesaplanmaz.
- Canlı araştırma hedefleri ≥5 yeni maske/sn ve P95 maske yaşı ≤300 ms. Bunlar ölçülmüş sonuç değildir. ARCore ile ve yalnız ARCore koşullarında engel kaçırma karşılaştırılmadan hız tek başına seçim ölçütü olamaz.

## Yeniden üretme

Gereksinimler Windows x64, CPython 3.12, uv, Android SDK 36 ve JDK 21. Başka makinede local.properties içine kendi sdk.dir değerini girin. İlk hazırlık ağırlıkları ve seçili SANPO örneklerini indirir. Python ortamları .tools/py ve .tools/surfaces-env altındadır. Tam 0.5 paketi için prepare_experiments.ps1 adımını dahil edin. Bu adım olmadan SwiftNet ve Outdoor 238 seçenekleri temiz kurulumda görünmez.

~~~powershell
uv venv .tools/py --python 3.12
uv pip install --python .tools/py/Scripts/python.exe -r tools/requirements.txt
.\.tools\py\Scripts\python.exe tools/prepare_models.py
.\.tools\py\Scripts\python.exe tools/smoke.py
.\tools\prepare_experiments.ps1
.\.tools\py\Scripts\python.exe tools/test_review.py
.\gradlew.bat :core:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
~~~

smoke.py ayrıca test APK'sına özel 512 ve 1024 piksel girişler ve üç beklenen maske üretir. Ana uygulamada SANPO görüntüsü bulunmaz. Bu yerel hazırlıktan sonra APK çevrimdışı çıkarım yapabilir. İlk ARCore hizmet kurulumu gerekebilir.
