# Çevre Asistanı • Android 0.12.1

[AI Studio anahtar kurulumu](API_SETUP.md) · [İlk deneme ve sonuçları okuma](TEST_PLAN.md) · [Doğrulama durumu](TEST_RESULTS.md)

Hedefi yazın veya söyleyin. Yürüyerek ya da Toplu taşıma seçin, bulut modelinizi belirleyip **Yolculuğu başlat** düğmesine basın. Google Haritalar yol tarifini verir. Gerekirse Haritalar'da rotayı seçip navigasyonu başlatın. Kamera ve sesli betimleme aynı telefonda çalışır. Otobüsteyken bildirimden betimlemeyi duraklatıp inerken sürdürebilirsiniz. Yolculuk sonunda bildirimden **Bitir** seçin.

Gemini 3.5 Flash-Lite, Gemini 3.8 Flash, Robotics ER 2 ve Robotics ER 2 Live seçilebilir. Kamera yaklaşık 600 ms arayla örneklenir. Uygulama en güncel iki kareyi tek görüntüde Google'a iletir. En hızlı ayarında önceki istek tamamlanınca ve model kotası izin verince yeni görüntü seçilir. Live için iki gönderim arasında en az bir saniye vardır. Yedi saniyelik güncellik süresi dolan analiz iptal edilir. İnternet bağlantısı ve kayıtlı Google AI Studio anahtarı gerekir.

Son model yanıtı ve seslendirme durumu yolculuk ekranında ve video denemesinde ayrı gösterilir. Yön veya kadraj değişince elenen metin, geçmiş gözlem olarak okunabilir. Sesin kesilmesi veya uygulamanın sessiz kalması yolun açık olduğunu göstermez.

Google bir dakika için istek sınırı bildirirse uygulama bu sayıyı modele göre telefonda saklar. Örneğin 5 istek/dk için iki gönderim arasında en az 12,1 saniye olur. Geçici kota beklemesinde video duraklar, yürüyüşte kamera yeni kare toplamaya devam eder. Bekleme bitince en son kareler kullanılır. Günlük kota dolduğunda veya ilgili kota sıfırsa analiz durur. Projenizin sınırı değiştiğinde **Ayarlar ve geçmiş → Analiz aralığı → Google kotası** bölümünden yeni değeri girin veya **Yeniden öğren** seçin. Bu ayar Google'daki kotayı değiştirmez.

Kamera doğrultusu ile yürüyüş yönü ancak sensör verisi yeterliyse karşılaştırılır. Model geçiş alanını görüntüden tahmin eder. Uygulama değişen kadrajları ve geciken yanıtları elemek için görüntü tonlarını, yönü ve geçen süreyi karşılaştırır. Gecikme ve son gönderimler arasındaki süre yolculuk özetinde görünür.

**Ayarlar ve geçmiş → Haritalar adımları** isteğe bağlıdır. Android bildirim erişimi verilirse uygulama etkin yolculuk sırasında güncel Haritalar bildiriminden bir adım türü çıkarabilir. Örneğin sağa dönüş bilgisi modelin o bölgeyi değerlendirmesine yardımcı olur. Ham bildirim, koordinatlar, hedef ve rota çizgisi model isteğine eklenmez. Görsel analiz planlanan rota üzerindeki engelleri kesin olarak ayıramaz.

**Deneme kayıtları** son 20 oturumun yorumlarını, zamanlarını, teknik olaylarını ve değerlendirmelerini saklar. İşaretlere görüntü ekleme başlangıçta kapalıdır. Açarsanız yolculukta işaretlenen anlar için yerel JPEG dosyaları da tutulur. JSON raporuna görüntü eklenmez. Görüntüleri içeren ZIP ayrıca seçilebilir. Kaydın silinmesi ilişkili görüntüleri de kaldırır.

**Ayarlar ve geçmiş** bölümünden başlangıç konumunu ve analiz aralığını değiştirebilir, son yolculuğun ölçümlerini ve uygulama belleğindeki son sekiz yorumu inceleyebilirsiniz. Manuel betimlemeye ve anahtar ayarlarına da buradan erişilir.

## Manuel çevre betimleme ve bulut araçları

[0.2 denetimi](AUDIT_0.2.md) · [Telefona kurulum](MANUAL_ACTIONS.md) · [Ücretsiz API kurulumu](API_SETUP.md)

Ayarlar ve API anahtarı → Model bölümünde 3.5 Flash-Lite, 3.8 Flash, Robotics ER 2 Preview ve deneysel ER 2 Live seçilebilir. Önizleme anahtarsız açılır. Analiz için telefonda internet ve erişimi olan bir Gemini projesi gerekir. Ücretli bir projenin anahtarıyla yapılan analizler masraf doğurabilir. Google'a yalnız açıkça başlatılan analizlerde kamera veya galeri görüntüsü ve varsa yazılı soru gönderilir. Çalışma sırasında bilgisayar ve ortak Wi-Fi gerekmez.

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
