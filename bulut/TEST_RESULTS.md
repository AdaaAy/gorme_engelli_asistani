# 0.12.1 · 18 Aralık 2026

81 JVM testi geçti. Atlanan ve başarısız test yok. Debug APK ve Android cihaz test APK’sı derlendi. Android Lint 0 hata, 82 uyarı bildirdi. 46 uyarı arayüz metinlerinin çeviriye hazırlanması, 29 uyarı Kotlin yardımcıları, 7 uyarı araç ve bağımlılık sürümleri ile ilgili.

APK imzası v2 ile doğrulandı, imza sertifikası 0.11.1 ile eşleşiyor. Paket içindeki dört AI Studio modeli ve bağlantı adresi doğrulandı. Yeni sürümde fiziksel kurulum, gerçek API çağrısı ve yürüyüş yapılmadı.

# 18 Aralık 2026 · POCO X6 Pro kayıt incelemesi

Telefondaki 10 oturumun dördü yürüyüş, dördü örnek video, ikisi galeri videosu. 16 Aralık saat 16.43 ve 16.45 yürüyüşleri 0.11.1 ile standart Robotics ER 2 üzerinden, mobil veriyle yapılmış. Aşağıdaki ölçümler bu iki oturumla sınırlıdır.

| Başlangıç | Süre | İstek | Yanıt | Kamera açısı / kadraj nedeniyle elenen | Zaman aşımı | İptal | Tamamlanan çevre sesi |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 16.43 | 98,5 sn | 9 | 6 | 2 / 2 | 2 | 1 | 2 |
| 16.45 | 85,3 sn | 7 | 5 | 2 / 1 | 2 | 0 | 2 |

Ortalama gönderim aralığı 12,12 sn (14 aralık). Cihazda ER 2 için dakikada 5 istek kayıtlı. İki yürüyüşte yeni kota hatası yok. Son kareden yanıt alınmasına ortalama 5,79 sn (11 yanıt), sesin başlamasına 6,16 sn (4 yorum), tamamlanmasına 9,89 sn (4 yorum) geçmiş. Bunlar farklı örnek kümeleridir. Ses sırasındaki ortalama bekleme 201 ms. Sistem anonsları çevre sesi sayılmadı.

16 isteğin tamamında yürüyüş yönü tahmini eksik. Bu nedenle eski ortak yön koduyla elenen dört yanıtta, 0.11.1 koduna göre değişen kamera açısıydı. Haritalar adımı aktarımı kapalıydı. Dört kullanıcı işaretinin görüntüsü ve değerlendirme notu yok. Bu verilerden engel tespit başarısı, duyulan ses düzeyi veya kullanıcının yön değiştirip değiştirmediği çıkarılamaz.

### İşaretlerin zaman çizelgesi

| Oturum | İşaret zamanı | Yakın teknik olay |
| --- | --- | --- |
| 16.43 | 63,47 ve 66,06 sn | Altıncı istek 61,72 sn anında gönderilmiş, 68,59 sn anında zaman aşımına uğramış. |
| 16.45 | 11,37 sn | İlk istek zaman aşımına uğramış. İkinci istek 13,73 sn anında gönderilmiş ve sesi 19,06 sn anında başlamış. |
| 16.45 | 41,68 sn | Dördüncü istek için yanıt bekleniyormuş. Genel çevre betimlemesinin sesi 44,34 sn anında başlamış. |

İşaretler bir görüntü çekme veya anında analiz komutu değildir. Yakın zamanda alınan model yanıtı, işaretlenen olayı anlatıyor olmayabilir.

### Diğer denemeler

13 Aralık galeri denemelerinde 0.11.0 ile başlayan üç yorumun tamamı görüntü değişince kesilmiş. 14 Aralık yürüyüşleri ile 16 Aralık örnek klip ölçümleri aşağıda yer alıyor. 16 Aralık örnek videosunda Flash-Lite için yedi yanıtın ortalaması 2,75 sn. Bu örnek, hareketli sokak koşullarında bir model üstünlüğü göstermiyor. On oturumun hiçbirinde Live kullanılmamış.

# 0.11.1 · 16 Aralık 2026

POCO X6 Pro üzerindeki 0.11.0 yürüyüş kayıtlarında 11 yanıtın beşi görüntü değişimi, beşi yön değişimi nedeniyle elenmiş. Kalan yanıt başka bir medya sesi yüzünden beklerken görüntü değişmiş. Her iki oturumda da kota hatası kaydedilmiş. Eski sürüm kota türünü kaydetmediğinden eski hataların türü kesin olarak bilinmiyor.

0.11.1 geliştirmesi sırasında cihazla birlikte gelen 24 saniyelik örnek klip Google modelleriyle denendi. İlk ER 2 denemesinde 5 yanıt alındı. Üç seslendirme tamamlandı ve iki tekrar sessiz kaldı. Sonraki denemede Google 429, dakikada 5 istek sınırı ve bir yanıtta 47 saniye bekleme süresi bildirdi. Video durakladı ve otomatik devam etti. Yeniden alınan yanıtın seslendirmesi tamamlandı. Ayrı bir Flash-Lite denemesinde 7 yanıt alındı, 5 ses başladı, 4 ses tamamlandı. Bir konuşmanın yerini daha güncel yorum aldı. Bir 503 sunucu hatası sonrası bağlantı yeniden kuruldu.

ER 2 için bildirilen 5 istek/dk değeri uygulama ayarına girildi. Uygulama kapatılıp yeniden açılınca değer korundu. Son denemede iki gönderim arası 12.119 ms, görüntüden yanıta süreler 3.213 ve 3.282 ms ölçüldü. İki yanıtın metni arayüze iletildi ve iki seslendirme de Android tarafından tamamlandı. Kota hatası kaydedilmedi. Bu değerler tek bir kısa videoya aittir. İşitilebilir ses düzeyi, hareketli sokak sahnesi ve Haritalar ile eşzamanlı kullanım doğrulanmadı.

74 JVM testi geçti. Ayrı Android test APK’sının kurulumu telefon tarafından reddedildiği için bu sürümde cihaz enstrümantasyon testi koşulamadı. Örnek klip denemeleri ana uygulama üzerinden yapıldı.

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
