# Canlı Google Haritalar denemesi • 18 Aralık 2026

- Routes API, doğru uygulama kimliği ve sertifika başlıklarıyla HTTP 200 döndürdü. Hatalı kimlik ve sertifika başlıklarıyla istek HTTP 403 olarak reddedildi.
- Emülatörde Konak Meydanı → Konak İskelesi yaya rotası uygulama içinde gerçek harita ve yeşil güzergâh çizgisiyle görüntülendi (426 m, yaklaşık 6 dakika). Harita atfını örten panel boşluğu düzeltildi ve yeniden görsel olarak doğrulandı.
- Anahtarlı debug APK derlendi, 59 birim testi geçti ve lint 0 hata bildirdi. Galaxy Tab A9+ (SM-X210) üzerinde kurulum, Wi-Fi ve konum izni sonrası canlı toplu taşıma güzergâhı ile hat ve biniş/iniş durağı bilgilerinin önizlemesi doğrulandı. Yolculuk başlatıldığında kamera kareleri alındı ve Gemini isteği gönderildi; servis KEY hatasıyla sonlandı. Kullanıcı Gemini anahtarı kurulumunu atladığı için bağımsız canlı rota/ses testi çalıştırıldı: Routes API'den alınan yaya adımı iki simüle GPS ölçümüyle etkinleşti ve Galaxy Tab A9+ üzerinde mevcut JourneyAudio Türkçe TTS anonsunun tamamlanma geri çağrısı doğrulandı (1 test geçti). Gerçek hareketle GPS adım geçişi ve eş zamanlı canlı Gemini analizi bekliyor.

Anahtarları yerel dosyaya ekleyerek isteğe bağlı rota/ses testini çalıştırma: `adb shell am instrument -w -e liveRoute true -e class tr.cevre.LiveRouteSpeechTest#realRouteStepIsSpokenWithSimulatedPosition tr.cevre.asistan.test/androidx.test.runner.AndroidJUnitRunner`. Bu test gerçek rota isteği yapar ve örnek konum ölçümleri kullanır.

# Uygulama içi rota geliştirme adayı • 18 Aralık 2026

- Debug APK ve Android test APK derlendi. Maps'in geçişli Fragment sürümü 1.8.9 ile güncellendi; lint 0 hata, 84 uyarı ve 1 ipucu bildirdi.
- 59 JVM testi geçti. Yeni rota testleri kodlanmış polyline çözümünü, ardışık GPS doğrulamasını ve rota dışı konumda ilerleme durdurmayı kontrol etti.
- API 37 emülatöründe 15 standart Android testi geçti. Son bağımlılık güncellemesiyle tam koşuda bir ayarlar/geçmiş testi aralıklı olarak başarısız oldu; aynı APK ve testin ayrı koşusu geçti. Bir çevrimdışı test standart koşuda atlandı, daha sonra ağ kapalıyken ayrı çalıştırıldı ve geçti. Kamera hizmeti başlatma, çevrimdışı uyarı, duraklatma/sürdürme, bitirme ve başka harita uygulaması açılmaması doğrulandı.
- 320 dp ve %200 yazı ölçeğinde ekran yerleşimi/dokunma alanı testi ayrıca geçti.
- Örnek Routes API toplu taşıma yanıtı hat adı ve iki durak bilgisiyle ayrıştırıldı. Google Cloud anahtarları etkinleştirilmedi; gerçek harita döşemeleri, canlı rota, Türkçe navigasyon sesi ve fiziksel cihazda eş zamanlı kamera performansı henüz doğrulanmadı.

# 0.11.1-rc1

Paket `tr.cevre.asistan`, sürüm kodu 16. Yerel debug imzalı kurulum adayı `dist/cevre-asistani-0.11.1-rc1.apk`. APK v2 imzası doğrulandı. APK Git'e eklenmez.

SHA-256 `ff0e972f18841d46a6a5aa204d19350fdced84dd3de6a34fc96f4fea7448b425`

| Kontrol | Sonuç |
| --- | --- |
| Birim testleri ve lint | 61 test geçti. Lint 0 hata ve 83 uyarı bildirdi. |
| API 37 emülatörü | 15 standart Android testi normal ölçekte ve 320 dp genişlikte %200 yazıyla geçti. Çevrimdışı senaryo bu koşularda atlandı ve ayrı çalıştırıldı. |
| Rotalı yolculuk ve serbest yürüyüş | Uçak modunda gerçek uygulama ekranlarından kamera hizmeti başlatıldı. Haritalar isteği rotalı akışta yakalandı. İki modda da çevrimdışı uyarı, duraklatma, sürdürme ve bitirme doğrulandı. |
| Hata senaryoları | Bağlantı kesintisi çevrimdışı akışta görüldü. HTTP 429 yerel protokol testinde, kota ve kamera kaybı kartları örnek durumlarla sınandı. Eski analiz sonuçlarının reddi otomatik testlerde kontrol edildi. |
| TalkBack ve büyük yazı | TalkBack açıkken 320 dp ve %200 yazıyla çevrimdışı senaryo ile dört ekran testi geçti. Hedef onayı, yolculuk kontrolleri, hata mesajları ve ayarlar erişilebilirlik ağacında denetlendi. |

POCO bağlı değildi. Google Haritalar navigasyonu, canlı Gemini başarısı, gerçek kamera kesintisi, Türkçe ses çıktısı ve saha ölçümleri bu adayla fiziksel cihazda bekliyor.

Çevrimdışı senaryoyu anahtar kaydedilmemiş bir test emülatöründe çalıştırın. Kamera ile rotalı kullanımın isteğe bağlı konum ve bildirim izinlerini önceden verin, emülatörün ağını kapatın. Test geçici deneme anahtarını temizler.

```powershell
adb shell am instrument -w -e offlineCandidate true -e class tr.cevre.JourneyScreenTest#offlineCandidateRunsRoutedAndFreeWalkThroughCameraService tr.cevre.asistan.test/androidx.test.runner.AndroidJUnitRunner
```

# 0.11.0 · 13 Aralık 2026

Uygulama ve cihaz testi APK’ları yeniden derlendi. 59 JVM testi geçti. Atlanan veya başarısız test yok. Lint 0 hata, 68 uyarı bildirdi. APK v2 imzası doğrulandı. Sertifika, masaüstündeki 0.10 APK'sının sertifikasıyla eşleşti. Paket `tr.cevre.asistan`, sürüm kodu 15.

Yeni kontroller kesilen bildirimin tekrar değerlendirilmesini, öncelikli bulgunun ses sırasını, geçişin kısmen kapanmasından tamamen kapanmasına geçişi, 7 saniyelik sürenin ve kamera kesintisinin bekleyen işi iptal etmesini, düşük hızda yön tutarlılığını ve Haritalar adımlarının ayıklanmasını kapsar. Yerel WebSocket sunucusu ile Live video girişi, kare kodu doğrulaması, tur bitmeden raporun kullanılabilmesi ve aynı oturumdaki sonraki isteğin doğru sırada ilerlemesi sınandı.

Günlük testleri dosya kesintisi, notların kalıcılığı, görüntüsüz JSON, isteğe bağlı görüntülü ZIP, kayıt silme, örnek videoya ait zaman eşleştirmesi ve gecikme istatistiklerini kapsar. Örnek video ölçümü sözcük eşleşmesi üzerinden yapılır.

POCO X6 Pro üzerinde 0.10'dan 0.11.0'a güncelleme yapıldı. Açılış, Ayarlar ve geçmiş ekranı, kayıtlı anahtar durumu ve Deneme kayıtları ekranı kontrol edildi. Cihazda çalışan `JourneyInputDeviceTest` iki sentetik karenin JPEG içindeki sırasını, eski kare çiftinin reddini ve tamponun temizlenmesini doğruladı. Bir cihaz testi geçti.

Bu kurulum kontrolünde gerçek Google yanıt süresi, Live bağlantısı, navigasyonla eşzamanlı ses, Haritalar bildirimleri, dosya seçici ve saha performansı ölçülmedi. Aşağıdaki 16,3 saniyelik POCO ölçümü 0.10 sürümüne aittir.

# 0.10.1 · 9 Aralık 2026

Yolculuk sırasında kaybolan kamera görüntüsünün geri gelmesi, telefonun dönüp eski yönüne gelmesi ve kare akışının uzun süre durması için bir regresyon testi eklendi. Test, önceki isteğe ait yanıtın üç durumda da elendiğini ve yeni akışta yorumların tekrar kabul edildiğini doğrular.

35 yerel JVM testi geçti. Bunlar istek ve yanıt biçimini, yerel test sunucusuyla REST ve WebSocket iletişimini, sahne önceliklerini, tekrarları, en güncel karenin seçimini ve seslendirmeden önceki güncellik kararını kapsar. Debug APK ve Android cihaz test APK’sı derlendi. Debug APK'nın v2 imzası doğrulandı. GitHub'a hazırlanan kopyada Android Lint 0 hata ve 56 uyarı bildirdi. Bunların 33'ü arayüz metinleri, 21'i Kotlin yardımcıları, 2'si bağımlılık sürümleriyle ilgili. Bu denetimde bağlı telefon yoktu. 0.10.1 için cihaz testi, Haritalar sesiyle birlikte kullanım ve sokakta engel tespit başarısı ölçülmedi.

## 0.10 cihaz gözlemi

POCO X6 Pro üzerinde Google Haritalar öndeyken ER 2 Preview tek bir isteğe cevap verdi. Son karenin alınmasından yanıtın işlenmesine kadar 16.335 ms geçti. Uygulama 7 saniyelik eşiği geçen yanıtı seslendirmedi. En hızlı ayarda sonraki isteğin gönderimi yanıt kaydından yaklaşık 6 ms sonraydı. Tek örnek, ortalama yanıt süresini hesaplamak için yeterli değildir.

# 0.5 · 5 Aralık 2026

31 yerel JVM/protokol testi geçti. İmzalı APK, 0 hata ve 47 lint uyarısı. Gömülü 640×360 test videosu masaüstünde çözüldü. 240 kare, 10 FPS ve beş zaman noktasında minder/terlik başlangıç ve bitiş pikselleri doğrulandı. Örnek video sentetiktir. Model başarısı ölçümü içermez.

Sahne testlerinde koltuklar, minder ve terlikler ilk cümlede birlikte temsil edildi. Dekorun bastırılması, geçici algılama kaybı, tekrar görünme, rol yükseltme, dördüncü önemli bulgu, Türkçe hareket komutu filtresi ve olaydan sese zaman hesabı sınandı. REST tekrarlı JPEG isteği ve Live 503 yerel test sunucusunda denendi.

POCO önceki 0.4 açılışından sonra bu derlemede ADB'de görünmedi. 0.5 üzerinde gerçek kamera, Replay, TTS, Google model kıyası ve bildirilen gerçek 503 aşaması bekliyor. Önceki 0.3.3 Live ölçümleri 0.5 performans sonucu olarak kullanılmamalıdır.

SHA-256 `55DAC783DC27348A2FA7686FD6E330321AA25E44782CF7F8103D0BE47E158F1A`

# 0.4 · 5 Aralık 2026

Önceki sürümde POCO üzerinde aynı Live oturumunda üç geçerli sonuç alındı. Kamera → ses başlangıcı 6994, 5184 ve 4032 ms. Kullanıcı zaman zaman sesin kesildiğini bildirdi.

0.4 APK derlendi, imza doğrulandı. 24 yerel test geçti, lint 0 hata ve 10 uyarı. Altı yeni test sentetik örneklerle parlaklık örnekleme, geçici değişim, eksik kare, yerel ölçüm, ses zaman bütçesi ve dışa aktarma verilerini kapsıyor. POCO yeniden bağlandı. 0.4 güncellemesi ve uygulama açılışı doğrulandı. 0.4'te gerçek ses davranışı, TalkBack, kadraj eşikleri ve dosya kaydetme cihazda denenmedi.

# 0.3.3 · 5 Aralık 2026

0.3.2 cihaz kaydı READY 520 ms, REQUEST ve yaklaşık 40 sn sonra STOP PAUSE gösterdi. Raporun gelip gelmediği bilinmiyor. 0.3.3 tek karede doğrulanmış işlev çağrısını onay kuyruğuna aldıktan sonra sonucu verir. Otomatik analizde tur sonu beklenir. WS_SENT ve WS_ACK yerel gönderim kuyruğunu gösterir, sunucu teslim garantisi vermez.

18 test geçti. Yerel WebSocket testinde tur sonu gelmeden tek kare sonucunun gösterilebildiği ve onayın sunucuya ulaştığı kontrol edildi. POCO kurulumu ve açılış doğrulandı. Google üzerinde yeni deneme bekliyor.

# 0.3.2 · 5 Aralık 2026

POCO üzerinde 0.3.1 ile iki gerçek Live kurulum onayı (400 ve 398 ms) görüldü. İki tur oturum başlangıcından 10196 ve 11326 ms sonra EMPTY ile bitti. Bu kayıtlar geçerli sahne yanıtı veya boşluğun sebebini göstermiyor.

0.3.2 ile report_scene ve aynı kimlikle onay, boş son metin ve düşünme ayrımı yerel testlere eklendi. 18 test geçti. APK imzası, POCO güncellemesi ve açılış doğrulandı. Yeni yanıt yolunun Google üzerinde doğrulaması bekliyor.

# 0.3.1 · 5 Aralık 2026

POCO X6 Pro'da 0.3 için mevcut logcat ve çıkış geçmişinde uygulama çökmesi bulunmadı. 4 Aralık yerel bütçe sayacı 18 idi. Model ve sonuç geçmişi saklanmadığından bu sayı Live başarısını veya hatasını göstermez.

0.3.1 imzası doğrulandı, güncelleme kuruldu ve açıldı. İnternet bağlı, kamera izni verilmiş ve Türkçe ses motoru hazır göründü. Google API sunucusunun 443 portuna TCP erişimi vardı. Anahtar girilmedi, gerçek API veya duyulabilir ses doğrulanmadı.

Yerel testler 16/16 başarılı. lintDebug 0 hata, 10 uyarı. Tanı kodları ve Live JSON biçimlerinin denetimi eklendi.

# Gerçek kontroller • 0.3 • 3 Aralık 2026

- Windows, JDK 21, Android SDK 36. Gradle assembleDebug başarılı.
- testDebugUnitTest başarılı. SceneTest 9, ProtocolTest 5. Toplam 14, hata ve atlanan test yok.
- Yerel MockWebServer üzerinde HTTP başarı ve 400, 401, 403, 404, 429, 503. Yalnız test verisiyle tek WebSocket bağlantısında iki tur, hız aralığı, parçalı metin ve düşünme ayrımı kontrol edildi. Test sunucusu cihaz APK'sına dahil değildir.
- Gövde, desteklenen düzeyler, aynı test baytları, JSON şeması, koordinatlar, gecikme eşikleri, bildirim değişimleri ve dakika bütçesi sınandı. Yanlış tur kodu, kesinti, içerik engeli ve eksik yanıtlar için olumsuz testler var.
- lintDebug tamamlandı. Yerel SDK yolu düzeltildi. Son sonuç 0 hata ve 11 araç/bağımlılık güncelleme uyarısı. Derleyicinin ayrıca Gradle 9 uyumluluğu hakkında uyarısı var.
- apksigner ile v2 imzası doğrulandı. aapt paket kimliği tr.cevre.asistan, sürüm 0.3 (3), alt sınır API 26, hedef 36 ve arm64-v8a desteğini gösterdi.
- adb devices -l boş döndü. POCO kurulumu, kamera ve galeri dönüşümleri, gerçek API/WSS, kullanıcı kotası, ses, TalkBack, hız, doğruluk ve karşılaştırma cihazda doğrulanmadı. Yerel testlerde gerçek resim veya Google anahtarı kullanılmadı.

0.3 APK · 5.402.314 bayt · SHA-256

`64C2DED30BFB2C6F39F2BE2BA9532D2CC0D0B0B66FDD17DE6888CE0D11858014`

0.2 APK ayrı tutuldu. 0.3 yüklüyken Android daha eski sürümü doğrudan yüklemeyi reddedebilir.
