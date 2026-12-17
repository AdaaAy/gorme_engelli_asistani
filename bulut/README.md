# Çevre Asistanı • Android 0.11.0

[İlk deneme, beklenen davranış ve sonuçları okuma](TEST_PLAN.md) · [Doğrulama durumu](TEST_RESULTS.md)

**Hedefi söyle** ile tanınan adresi kontrol edin. **Hedefi onayla** adresi ana ekrandaki yazı alanına aktarır. **Tekrar söyle** mikrofonu yeniden açar. **İptal et** veya geri tuşu hedefi kaydetmeden ana ekrana döner. Mikrofon kullanılamıyorsa **Hedefi yaz** alanından devam edin.

Hedefsiz yürümek için ana ekranda **Serbest yürüyüş** düğmesine dokunun. Bu mod yalnızca kamera izni ister. Önceden konum izni verilmiş olsa da GPS ve Haritalar adımları kullanılmaz. Görüntülerin Gemini ile yorumlanması için internet bağlantısı ve Google AI Studio anahtarı gerekir. Engel uyarıları gecikebilir veya bazı engelleri atlayabilir.

Hedefi yazın veya söyleyin. **Yürüyerek** veya **Toplu taşıma** seçin. **Rotayı önizle** ekranında hedefi ve ulaşım şeklini kontrol edin. Harita çizimi temsilîdir. Gerçek güzergâhı görmek için **Rotayı Haritalar’da gör** düğmesine dokunun. Uygulamaya dönüp **Yolculuğu başlat** düğmesine basın. Google Haritalar yol tarifini verir. Gerekirse Haritalar'da rotayı seçip navigasyonu başlatın. Kamera ve sesli betimleme aynı telefonda çalışır. Otobüsteyken bildirimden betimlemeyi duraklatıp inerken sürdürebilirsiniz. Yolculuk sonunda bildirimden **Bitir** seçin.

Gemini 3.5 Flash-Lite, Gemini 3.8 Flash, Robotics ER 2 ve Robotics ER 2 Live seçilebilir. Kamera yaklaşık 600 ms arayla örneklenir. Uygulama en güncel iki kareyi tek görüntüde Google'a iletir. En hızlı ayarında önceki istek tamamlanınca yeni görüntü seçilir. Live için iki gönderim arasında en az bir saniye vardır. Yedi saniyelik güncellik süresi dolan analiz iptal edilir. Google kota hatasında uygulama bekleyip yeniden dener. İnternet bağlantısı ve kayıtlı Google AI Studio anahtarı gerekir.

Kamera doğrultusu ile yürüyüş yönü ancak sensör verisi yeterliyse karşılaştırılır. Model geçiş alanını görüntüden tahmin eder. Uygulama değişen kadrajları ve geciken yanıtları elemek için görüntü tonlarını, yönü ve geçen süreyi karşılaştırır. Gecikme ve son gönderimler arasındaki süre yolculuk özetinde görünür.

**Ayarlar → Haritalar adımları** isteğe bağlıdır. Android bildirim erişimi verilirse uygulama etkin yolculuk sırasında güncel Haritalar bildiriminden bir adım türü çıkarabilir. Örneğin sağa dönüş bilgisi modelin o bölgeyi değerlendirmesine yardımcı olur. Ham bildirim, koordinatlar, hedef ve rota çizgisi model isteğine eklenmez. Görsel analiz planlanan rota üzerindeki engelleri kesin olarak ayıramaz.

**Ayarlar → Geliştirici seçenekleri → Deneme kayıtları** son 20 oturumun yorumlarını, zamanlarını, teknik olaylarını ve değerlendirmelerini saklar. İşaretlere görüntü ekleme başlangıçta kapalıdır. Açarsanız yolculukta işaretlenen anlar için yerel JPEG dosyaları da tutulur. JSON raporuna görüntü eklenmez. Görüntüleri içeren ZIP ayrıca seçilebilir. Kaydın silinmesi ilişkili görüntüleri de kaldırır.

Ana ekrandaki **Geçmiş** yolculukların tarihini, saatini ve ulaşım türünü gösterir. **Ayarlar** üzerinden başlangıç konumunu ve Haritalar adımlarını düzenleyebilirsiniz. API anahtarı, model, analiz aralığı, teknik özet ve deneme araçları **Geliştirici seçenekleri** bölümündedir. İlk kurulumda anahtarı bu bölümden kaydedip ardından yolculuğu başlatın.

## Yürüyüş ekranı

Rotalı yolculukta kamera ve Türkçe ses hazır olduğunda rota Google Haritalar’a bir kez iletilir.
Çevre Asistanı bildirimine dokunarak aktif yolculuğa dönün. Bildirimler kapalıysa son uygulamaları kullanın.
**Harita** düğmesi ilk aktarımın ardından rotayı yeniden göndermeden Google Haritalar’ı öne getirmeyi dener.
Haritalar kapatılmışsa navigasyonun sürdüğünü ayrıca kontrol edin.
Üstte hedef ve kameradan örneklenen görüntü, altta durum ve yolculuk düğmeleri vardır.
Kamera açıldıktan sonra güncel bir yorum gelene kadar **Analiz sonucu bekleniyor** gösterilir.
**Çevre analizi etkin** ifadesi yolun açık olduğunu garanti etmez.
**Duraklat** analiz için yeni kare göndermeyi ve devam eden betimlemeyi durdurur. Kamera açık kalır.
**Sürdür** yeni görüntüyle devam eder. Önceki uyarı geri yüklenmez.
**Harita** rotalı yolculukta haritayı açar. **Bitir** kamera ve betimlemeyi kapatıp ana ekrana döner.
Haritalar ayrıca kapatılır.

Android geçici ses odağı kaybı bildirdiğinde betimleme kesilir. Odak geri geldiğinde yalnızca
güncelliğini koruyan uyarılar değerlendirilir. Kesilen cümle baştan oynatılmaz.
Telefon ve navigasyon ayarlarına göre konuşmalar yine çakışabilir.

### Analiz kesilirse

- **Bağlantı kesildiğinde** internet bağlantısını kontrol edin. Uygulama otomatik olarak yeniden dener. **Kullanım sınırında** ilk deneme bir dakika sonra yapılır. Sınır sürerse bekleme süresi beş dakikaya kadar uzar.
- **Kamera görüntüsü kesilirse** uygulama eski görüntüye ait betimlemeyi durdurur. Görüntü 20 saniyeden uzun süre gelmezse yolculuk sonlandırılır. Kamera iznini ve kamerayı kullanan diğer uygulamaları kontrol edin.
- Kesintiden sonra yeni kareler değerlendirilir. Bir uyarının kesilmesi veya yeni bir uyarı gelmemesi yolun açık olduğunu göstermez.

- Yeşil kart analiz sürecini gösterir. Yolun açık olduğunu garanti etmez.
- Sarı kart olası doğrudan engeli bildirir. Görünen geçişin tamamını kapladığı
  bildirilen belirsiz olmayan bir engelde kırmızı kart gösterilir. Bu, uzaklık
  veya çarpışma tahmini değildir.
- İlk görüntü alındıktan sonra kameradan 3,5 saniyeyi aşan kesinti algılandığında
  kırmızı DUR uyarısı gösterilir. Duraklatılmış ekranda gri kart ve duraklatma simgesi vardır.

Kutu varsa **Analiz karesi** etiketiyle modelin değerlendirdiği kare gösterilir.
Kutu yeni görüntüye taşınmaz. Model iki panelli görselin sağ paneline göre koordinat
üretir. Hatalı ama geçerli aralıktaki koordinatlar yanlış bir bölgeyi işaretleyebilir.
Gerçek model ve cihaz doğrulaması bekliyor.

## Manuel çevre betimleme ve bulut araçları

[0.2 denetimi](AUDIT_0.2.md) · [Telefona kurulum](MANUAL_ACTIONS.md) · [Ücretsiz API kurulumu](API_SETUP.md)

Ayarlar ve API anahtarı → Model bölümünde 3.5 Flash-Lite, 3.8 Flash, Robotics ER 2 Preview ve deneysel ER 2 Live seçilebilir. Önizleme anahtarsız açılır. Analiz için telefonda internet ve faturalandırması kapalı bir Gemini projesi gerekir. Google'a yalnız açıkça başlatılan analizlerde kamera veya galeri görüntüsü ve varsa yazılı soru gönderilir. Çalışma sırasında bilgisayar ve ortak Wi-Fi gerekmez.

Geliştirici paneli → Deney ayarları ile kalite, hız, düşünme ve bütçe seçilir. Kamera karesini karşılaştır veya Galeriden karşılaştır tek JPEG'i seçilen modellere sırayla gönderir. [Demo akışı ve ilk cihaz denemesi](MANUAL_ACTIONS.md).

## Kullanım denemesi

Yerel kadraj ölçümü · 30 saniye ile önce sabit kadrajı, sonra sabit konumda yavaşça çevrilen telefonu ölçün. Her ölçümü ayrı kaydedin. Hiçbir görüntü gönderilmez. Denemeyi değerlendir bölümünde son yerel ölçüm ve en fazla 60 gerçek kamera yanıtı gösterilir. Oturumdan sonra kareleri değerlendirin. İsterseniz ölçümleri ve etiketleri JSON olarak kaydedin. Uygulamadan ayrılınca bildirim metinleri, süreç kapandığında bellekteki değerlendirmeler silinir.

## Live sorununu ayırma

Ayarlar ve API anahtarı → ER 2 Live · Deneysel → Uygula. Ardından Bağlantıyı örnek görselle dene → Dene. Kamera açılmaz. Google'a mavi kare ve kırmızı daire çizimi gönderilir. Geçerli yanıt geliştirici panelinde açılır. Aynı işlemi standart Robotics ile karşılaştırabilirsiniz. Her model denemesi ayrı kotaya tabidir.

Live, report_scene çağrısı veya kare kodlu JSON metni kabul eder. LIVE_REPORT ve LIVE_TEXT kullanılan yolu gösterir. İşlevin tek görevi sahne verisini almaktır. [Google Live örneği](https://ai.google.dev/gemini-api/docs/robotics-streaming)

Tanı kayıtları en yeni olaydan başlayarak son 60 olayı gösterir. CONNECT bağlantı başlangıcı, READY Live kurulum onayı, REQUEST gönderim girişimi, VALIDATED yanıtın yerel denetimden geçmesi, STALE bulgunun geç kalması, TTS_START ses motorunun başlamasıdır. END oturumun tamamlandığını gösterir. Hata nedeni güvenli kategorilere ayrılır. Örneğin QUOTA hız/kota, TURN kare kodu, JSON metin biçimi, SCENE alanlar, FILTER güvenlik denetimi. WS 1008 tek başına kota kanıtı değildir. Tanı kayıtları → Kayıtları sil ile geçmiş temizlenir.

## Kaynaktan derleme

JDK 17 veya 21, Android SDK Platform 36 ve Build Tools 36.0.0 kullanın. SDK yolunu ANDROID_HOME ile ya da local.properties içinde sdk.dir ile tanımlayın. SDK lisanslarını kendiniz inceleyin. Gradle Wrapper 8.14.1, AGP 8.11.1 ve Kotlin 2.2.21 sabittir. Windows'ta proje kökünden çalıştırın.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
adb devices -l
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

İlk derlemede bağımlılıkların indirilmesi gerekebilir. Release derlemesi kapalıdır. Derleme app/build/outputs/apk/debug/app-debug.apk üretir. dist klasörü teslim kopyalarını içerir. APK yerel derleme çıktısıdır, Git'e eklenmez.

[Mimari](ARCHITECTURE.md) · [Model kararı ve kaynaklar](MODEL_DECISIONS.md) · [Durum](PROJECT_STATUS.md) · [Kısıtlar](KNOWN_LIMITATIONS.md) · [Test planı](TEST_PLAN.md) · [Sonuçlar](TEST_RESULTS.md)

[Sürekli sahne, P1–P4 ve Video Replay deney rehberi](REPLAY.md)
