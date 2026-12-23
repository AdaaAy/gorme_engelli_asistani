# Adım Lab 0.2 · Saha deneyi ve kabul planı

> Bu sayfa 0.2 sürümünü anlatır. 0.4 sürümündeki ek izinler, seslerin anlamları ve yön deneyi için [güncel notları](YON-04.md) okuyun.

Bu sürüm kontrollü teknik deney içindir. Test boyunca gören bir gözlemci bulunmalı. Yönlü ses tehlikenin geldiği tarafı tarif eder. Uygulama geçiş izni vermez ve yol geçişi için kullanılmamalıdır. Fiziksel telefonda henüz sınanmadı.

`app/build/outputs/apk/debug/app-debug.apk` · `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` · [Ekran önizlemesi](screens/field.png) · [Kurulum ve komutlar](../README.md)

## Harvard çalışmasından bu sürüme

[Mobilio](https://github.com/Harvard-Slade-Lab/Mobilio) araştırmasındaki göğüs hizasında telefon, fiziksel engelleri ve yüzey sınıflarını ayrı değerlendirme, çevre hafızası ve olası geçişleri inceleme fikirlerini kullandık. C# kodu, Unity sahnesi veya Harvard ağırlıkları aktarılmadı. Android sürümünün karar mekanizması, parametreleri ve sesleri bu proje için yazıldı. Harvard'ın kullanıcı deneylerinin sonuçları Adım'ın performansını göstermez.

| Alan | Bu sürümdeki karar | Saha sınırı |
|---|---|---|
| Algılama | CameraX ile RGB veya tek ARCore oturumunda kamera, VIO ve Raw Depth. Ağ çalışması ayrı iş parçacığında. Ağ yüklenirken geometri başlar. Yakalanan model hatasında AR çalışmaya devam eder. | Aynı telefonun işlemci, güç ve sıcaklık bütçesi paylaşılır. Donanım hatasından kaynaklanan süreç kapanması ayrı değerlendirilir. |
| Koordinatlar | Kamera pozu, yakın bir ARCore referansına göre hesaplanır. Kameranın fiziksel yönü ile ekrandaki döndürme ayrı tutulur. | ARCore görsel ve eylemsiz ölçümleri kendi içinde birleştirir. Ham IMU'dan ikinci bir konum takipçisi çalışmaz. |
| Derinlik | Her yeni ham zaman damgasına ait derinlik ve güven görüntüsü bir arada değerlendirilir. Tek başına duran aykırı noktalar elenir. | İnce direk, cam ve tek piksellik hedefler kaybolabilir. Boş veri çukur sayılmaz. |
| Zemin | Eğimle sınırlı RANSAC ile yerel düzlem ve kamera yüksekliği hesaplanır. | Basamak, yokuş kırığı ve büyük düz yüzeyler zemini yanıltabilir. Sabit yükseklikli ilk Corridor kodu geçmiş sürümün test referansıdır. Canlı akış Navigator kullanır. |
| Hafıza | Yatayda 10 cm hücreler, yükseklikte zemin, alçak, gövde, baş ve düşüş katmanları. Tekrar, güncellik ve yüzey kanıtı ayrıdır. | Katmanlı yerel haritadır. Görülmeyen bölgelerin veya bir engelin arkasının açık olduğunu söylemez. |
| Hareket | Kamera hareketi referansa göre hesaplanır. Komşu engel hücreleri kümelenir, ardışık kümeler beklenen konumlarına göre ilişkilendirilir. Göreli hızla genişletilmiş gövde çevresine ilk temas zamanı tahmin edilir. | Kısa süreli takip, kimlik veya insan tanıma sağlamaz. Birbirinin önünden geçen hedefler karışabilir. |
| Yüzey | PIDNet-S, YOLO26n-sem veya PP-MobileSeg-Tiny seçilir. Geometri, maskeyi üreten kameranın bakışına geri yansıtılır. | Örtülme ve hareketli nesneler eşleşmeyi bozabilir. Maske yokken fiziksel alarm çalışır. Yol/kaldırım tahmini fiziksel engeli iptal edemez. |
| Geçiş | Yan sınırlar, gövde payı ve ölçülmüş kaldırım desteğiyle yedi yönde aday aranır. | Açı yalnız geliştirici ekranındadır. En yakın engeller arasındaki aralık, tüm geçişin ölçüsü değildir. |
| Geri bildirim | Türkçe çevrimdışı konuşma, stereo seviye farkı ve kısa titreşim kalıpları. Tekrar ve öncelik denetimi vardır. | Stereo yön işareti kulaklık düzenine bağlıdır. Baş takipli 3B ses yok. Türkçe çevrimdışı ses yoksa ekran bildirir. |
| Kullanım | Büyük başlık ve düğmeler, erişilebilir açma/kapama satırları, saha ekranı, test ekranı ve gözlemci işaretleri. | TalkBack ve fiziksel ses çıkışı gerçek cihazda ayrıca sınanmalı. |

[Google'ın Pose açıklaması](https://developers.google.com/ar/reference/java/com/google/ar/core/Pose) farklı karelerin sayısal dünya koordinatlarına doğrudan güvenilmemesini vurgular. Bu yüzden konum hafızasını tek referansa bağladık. [Raw Depth rehberi](https://developers.google.com/ar/develop/java/depth/raw-depth) yeni zaman damgasını ve güven haritasını, [derinlik koordinatları rehberi](https://developers.google.com/ar/develop/java/depth/developer-guide) kamera ve doku görüntülerinin farklı kadrajlarını açıklar. Çıkış için Android [TextToSpeech](https://developer.android.com/reference/android/speech/tts/TextToSpeech) ve [titreşim API'leri](https://developer.android.com/develop/ui/views/haptics/haptics-apis) kullanıldı.

## Ayarlanacak deney parametreleri

Bunlar güvenlik veya ürün garantisi değildir. Saha oturumuna başlamadan sürümü, donanımı, seçilen genişliği ve modeli kaydedin. Eşik değiştirilirse karşılaştırmayı yeni sürümde tekrarlayın.

- Ham güven en az 128/255. Kabul edilen optik Z 0,20–6 m. Yakın komşu tutarlılığı aranır. Merkez kapsaması, ortadaki yarı genişlik ve yarı yükseklikte geçerli örnek payıdır.
- En fazla 72 düzlem örneği. Düzlem için en az 20 uyumlu nokta, %28 destek, en az 45 cm en ve 65 cm derinlik yayılımı. Zemin artığı en çok 5,5 cm. Düşey kamera yüksekliği 0,80–1,85 m. Önceki düzlem en fazla 350 ms tutulur. Düzlem tutulurken açı adayı üretilmez.
- Yerel zemine göre 8,5–40 cm alçak, 40–148 cm gövde, 148–218 cm baş bandı. Ölçülen 10,5 cm ve daha fazla düşüş ayrı incelenir. Düşüş uyarısı çukur sınıflandırması değildir. Birden çok alçak yükselti yalnız basamak ihtimalidir.
- Engel için iki yeni ölçüm veya küme takibi. 85 cm'den yakın, yoğun ve en az üç hücrelik engelde ilk ölçümle uyarı mümkün. Hareket izleri için en yakın 128 küme izlenir. Sabit hız varsayımıyla 2,2 saniyeye kadar öngörü, 1,05 saniyeden kısa temas veya 85 cm altında öncelikli uyarı.
- Varsayılan gövde 56 cm, her yanda 14 cm pay. Adaylar 0°, ±12°, ±24°, ±36°. Ölçülmüş zemin desteği 0,65–2,15 m arasında, altı boyuna dilimin her birinde sol, merkez ve sağda aranır. İlk 65 cm tam gözlenmiş varsayılmaz. Hareket, çakışma, yetersiz zemin ve eski maskeler adayları kısıtlar.
- Maske en fazla 300 ms yaşta, aynı referansta, 45 cm'den az yatay ve 25 cm'den az düşey hareketle kabul edilir. İki farklı güncel maskede yol kanıtı aranır. Merkezdeki tehlike işaretleri semantik sınıftan önce gelir.
- Konum kaybında yerel hafıza ve yön bilgisi temizlenir. Derinlik 450 ms boyunca yenilenmezse ayrı bir gözetim zamanlayıcısı güncellik uyarısı verir. Anlık 350 ms üzeri gecikmiş derinlik karara girmez.
- Canlı semantik örnekleme alt sınırı normal koşulda 130 ms. Android termal düzeylerine göre 220/400/900 ms olur. Yavaş model ayrıca aralığı uzatır. Derinlik hattına bu bekleme uygulanmaz. Kamera parlaklığı, kontrastı ve komşu örneklerin farkı kaba görüntü kalite göstergesidir.
- En yüksek tehlike, görece düşük öncelikli sesi kesebilir. Aynı acil uyarı en erken 1,4 sn, diğer tehlikeler 3,2 sn sonra tekrarlanır. Veri kaybı için yaklaşık 0,8 sn süreklilik aranır. Bu süreleri gerçek ses ve kullanıcı geri bildirimiyle kalibre edin.

## Cihazla birlikte uygulanacak sıra

1. **Kurulum.** USB bağlantısını doğrulayın. InstallTest iki paketi veri silmeden kurar. Paketlenmiş üç CPU modeli ve aynı görüntüde bilgisayar/telefon sınıf eşleşmesi sınanır. Cihaz testleri sonuçlanmadan ölçüm karşılaştırmasına geçmeyin.
2. **Sensör referansı.** Canlı testte yalnız sensör ve ARCore açık, kayıt ve uyarılar kapalı. Gözetimli, trafiğe kapalı düz bir alanda 60 saniye. VIO başlangıcı, eğim, kamera yüksekliği, geçerli merkez kapsaması ve yeni derinlik sayısını izleyin. Farklı yönlere kısa kamera hareketleriyle referansın eski veriyi taşımadığını kontrol edin.
3. **Kontrollü hedefler.** Gözlemci yumuşak bir hedefi önceden ölçülmüş konumlarda gösterir. Kullanıcı hedefe doğru yürümek zorunda değildir. Baş hizası, gövde, yere yakın hedef ve boş alan için tekrarlı ölçüm alın. Canlı testte “Engel var” veya “Boş kontrol” ile denemeyi başlatıp aynı düğmeyle bitirin. Hedefi ve mesafeyi gözlemci notuna yazın. Sonuçlar işaretlerden bağımsız hesaplanır. Test amacıyla gerçek düşüş, trafik veya çarpışma riski yaratmayın.
4. **Dönüş ve hata koşulları.** Kayıt kapalıyken lensin kapanması, düşük ışık, hızlı dönüş, uygulamanın durması ve tekrar açılması kontrol edilir. Kayıp ölçüm, eski engel ve sesin ne zaman silindiğini denetleyin.
5. **Aynı sahnede üç model.** Test ekranında izinli bir AR kaydı oluşturup durdurun. Karşılaştır sekmesinde aynı kaydı işleyin. Bir model çok yavaşsa 3B eşleşme az olabilir. Bu durum semantik kararların uygulamada kullanılamadığını gösterebilir.
6. **Canlı performans.** Modelleri tek tek, RGB kaydı kapalı iken, benzer termal başlangıçta aynı test düzeniyle çalıştırın. Her biri için ilk 60 sn, ardından uygun adaylar için 15–30 dk. CPU ve varsa GPU koşullarını karıştırmayın. İlk hedefler saniyede en az beş maske ve P95 yaş en çok 300 ms. Sensör referansı ile ham derinlik hızı ve işaretli engel hataları karşılaştırılır.
7. **Uyarı testi.** Saha modu ARCore'u açar, görüntü ve 3B kayıt yapmaz. Çıktıları tek tek ve birlikte sınayın. Önce telefon sabitken gözlemci doğrulaması yapın. Yön ve titreşim kalıbını kontrol edin. Durdurulduğunda ses ve titreşimin sonlanmasını kontrol edin.
8. **Rapor.** USB üzerinden Live anlık sayısal özet, Report cihazdaki bitmiş oturumlar, Pictures seçili kaynak görüntüler içindir. Saha verisini dış servise göndermeyin. Galeri ve aday hatalar gözlemci referansıyla incelenir. Eksik veri aralığı başarı olarak sayılmaz.

## Kayıt ve kanıt sınırları

- Uygulamanın sistem izinleri kamera ve titreşimdir. Uygulamada internet, mikrofon veya GPS izni yoktur. AR hizmeti ve sistem TTS motoru Android'in ayrı bileşenleridir. Saha modu ve test modu varsayılan olarak yalnız sayısal günlük yazar.
- Açıkça etkinleştirilen AR kaydında en çok 90 JPEG, poz ve kamera parametreleri ile en çok 300 filtrelenmiş 3B kare cihazın özel dizinine yazılır. 3B noktalar yerel koordinatlardadır, yine de çevre biçimini gösterebilir. Geciken yazıcıda 3B örnek atlanır ve geometry_busy işareti kaydedilir. Ortak ölçüm için tek kayıt tekrar kullanılır. Görüntü silme işlemi ilişkili poz ve nokta dosyalarını da siler. Önceden üretilmiş maskeler ve sayısal sonuçlar kalır.
- Tekrar oynatma CPU üzerinde ölçülen model süreleriyle maskelerin hazır olabileceği anı tahmin eder. Gelecekteki bir maske geçmiş derinliğe uygulanmaz. Modelin aktif kamera ve ARCore yükü altındaki hızı ayrıca ölçülür. Tekrar oynatma ses vermez.
- scene.csv içindeki kamera süresi yalnız uyumlu zaman tabanında hesaplanır. signals.csv çıkış çağrılarını ve TTS başlangıç bildirimini içerir. Sistemin çağrı zamanı fiziksel hoparlör veya titreşim gecikmesini doğrulamaz.
- Gözlemci pencereleri fiziksel kararları tarar. İşaretli aralıkta alarm bulunmaması eksik veri veya kaçırma adayı olarak ayrılır. İşaretin zamanı, aralıkta başka hedefler bulunması ve kullanıcı tepkisi sonuçları etkiler. Bunlar klinik veya kullanıcı güvenliği kanıtı değildir.

## Teslim doğrulaması

33 JVM çekirdek testi, 4 Android ortam benzetimi testi ve 6 Python analiz testi geçti. Dört SANPO eğitim karesi üzerinde hazır model kontrolü tekrarlandı. Debug APK imza ve ZIP hizalama kontrollerinden geçti. Android Lint 0 hata ve 20 uyarı bildirdi. Uyarılar bağımlılık güncellemeleri, sabit yönelim, kaldırılan izinlerin bildirimleri, yedekleme ve Kotlin kullanım önerilerini içeriyor. Fiziksel cihazda iki paket testi ve yukarıdaki protokol henüz uygulanmadı.
