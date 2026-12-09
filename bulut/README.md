# Çevre Asistanı • Android 0.10.1

Hedefi yazın veya söyleyin. Yürüyerek ya da Toplu taşıma seçin, bulut modelinizi belirleyip **Yolculuğu başlat** düğmesine basın. Google Haritalar yol tarifini verir. Gerekirse Haritalar'da rotayı seçip navigasyonu başlatın. Kamera ve sesli betimleme aynı telefonda çalışır. Otobüsteyken bildirimden betimlemeyi duraklatıp inerken sürdürebilirsiniz. Yolculuk sonunda bildirimden **Bitir** seçin.

Gemini 3.5 Flash-Lite, Gemini 3.8 Flash, Robotics ER 2 ve Robotics ER 2 Live seçilebilir. Kamera görüntüleri Google'a gönderilir. Her istekte yaklaşık bir saniye arayla alınan iki kare bulunur. Hedef, konum koordinatları ve rota çizgisi modele verilmez. Varsayılan En hızlı ayarı, önceki yanıt tamamlanınca en güncel kare çiftini gönderir. Yeni bir kare henüz gelmediyse kamerayı bekler. 5 saniyelik ayar da seçilebilir. Yolculukta cihazın günlük veya oturum kotası yoktur. Google kota hatasında uygulama bekleyip yeniden dener. İnternet bağlantısı ve kayıtlı Google AI Studio anahtarı gerekir. Ücretsiz hizmette kişisel veri içermeyen sahneler kullanın.

Kamera doğrultusu ile yürüyüş yönü ancak sensör verisi yeterliyse karşılaştırılır. Model geçiş alanını görüntüden tahmin eder. Uygulama değişen kadrajları ve geciken yanıtları elemek için görüntü tonlarını, yönü ve geçen süreyi karşılaştırır. Gecikme ve son gönderimler arasındaki süre yolculuk özetinde görünür.

Telefon karardıktan, döndükten veya kamera akışı kesildikten sonra uygulama yeniden iki kare toplar. Kesintiden önce gönderilmiş bir yorum sonradan ulaşırsa seslendirilmez. POCO üzerindeki bir ER 2 Preview denemesinde yanıt yaklaşık 16,3 saniye sonra geldi ve 7 saniyelik güncellik eşiğini geçtiği için sessiz kaldı. [Sürüm ve test sonuçları](TEST_RESULTS.md)

**Ayarlar ve geçmiş** bölümünden başlangıç konumunu ve analiz aralığını değiştirebilir, son yolculuğun ölçümlerini ve uygulama belleğindeki son sekiz yorumu inceleyebilirsiniz. Manuel betimlemeye ve anahtar ayarlarına da buradan erişilir.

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
