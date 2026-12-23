# Android Robotics Live deneyi

Deneyin kaynak dalı: `codex/robotics-live-deneme`.
Model: `gemini-robotics-er-2-streaming-preview`.

Bu ekran ana Android projesinin debug sürümündedir; `ml/vision-prototype`
APK'sına eklenmemiştir. Ana engel uyarısı veya yürüyüş yönlendirmesi değildir.
Denemeyi sabit durarak yapın. Model çıktısı yanlış olabilir.

## Kurulum

`android/` klasöründe mevcut JDK/Android SDK kurulumu ile:

```powershell
.\gradlew.bat :app:assembleBitirmeDebug
.\gradlew.bat :app:installBitirmeDebug
```

APK: `android/app/build/outputs/apk/bitirme/debug/app-bitirme-debug.apk`.
Deneyin ayrı uygulama simgesi kaldırıldı; ana menüden de açılmaz.
Debug deney ekranını ADB ile doğrudan açın. TÜBİTAK debug sürümünde de
bulunur; release sürümlerinde bulunmaz.

Bitirme debug sürümü için:

```powershell
adb shell am start -n com.gormeasistani/com.gormeasistani.robotics.RoboticsLiveActivity
```

TÜBİTAK debug sürümünde komuttaki paket adını `com.gormeasistani.tubitak`
olarak değiştirin; activity sınıfı aynı kalır.

## İlk deneme

1. [Google AI Studio](https://aistudio.google.com/) üzerinden modelin hesabınızda
   erişilebilir olduğunu kontrol edin ve Gemini API anahtarı oluşturun.
   Model erişimi kota, bölge ve hesaba bağlı olabilir; API kullanımı ücret doğurabilir.
2. Anahtarı telefon ekranındaki alana girin. Anahtarı sohbet, kaynak kod veya
   ekran görüntüsüyle paylaşmayın. Uygulama anahtarı kaydetmez, yedeklemez;
   başlatınca giriş alanını temizler. Bağlantı ömrünce anahtar bellekte bulunur.
3. Görüntülerin Google'a gönderilmesi onayını işaretleyin. **Kamerayı ve bulut
   denemesini başlat** düğmesine dokunup kamera izni verin.
4. Önce bir sabit sahne gösterin; sonra okunabilir otobüs hat numarası, engel,
   düşük ışık ve okunamayan tabela gibi sahneleri ayrı ayrı deneyin.
   Kamera JPEG'leri Google'a gönderilir; mikrofon kaydı yapılmaz.
5. **Gönderimi ve kamerayı durdur** ile deneyi bitirin. Arka plana geçmek de
   gönderimi durdurur. Yeni bağlantıda API anahtarı yeniden girilir.
6. **Süre ve hata raporunu kaydet** ile JSON'u seçtiğiniz yere kaydedin.
   Rapor görüntü, model metni veya API anahtarı içermez.

Ekrandaki model yorumunu TalkBack ile okuyabilirsiniz. Otomatik TTS yoktur.
TalkBack ve fiziksel cihaz kullanılabilirlik doğrulaması bekliyor.

## Bağlantı sorunları

- `401/403`: anahtar, hesap ve model erişim yetkisini kontrol edin.
- `404` veya model reddi: modelin tam kimliğini ve hesabınızdaki kullanılabilirliğini kontrol edin.
- `429`: kota/istek sınırını kontrol edin.
- `503`: hizmet geçici olarak kullanılamıyor olabilir; bekleyip elle yeniden deneyin.
- WebSocket kapanış kodları HTTP durum kodlarından farklıdır. Ekrandaki kod
  bağlantı aşamasına göre ikisinden biri olabilir; ham hata metni anahtar
  sızmasını önlemek için gösterilmez veya günlüğe yazılmaz.
- Kurulum ya da yanıt 20 saniyeyi aşarsa veya beş saniye kamera karesi gelmezse
  oturum kapanır. Otomatik yeniden deneme veya başka modele geçiş yoktur.
- Art arda üç boş metinli turda gönderim otomatik durur. Raporu kaydedin;
  tekrar tekrar bağlantı açmak yerine mesaj türü sayaçlarını inceleyin.

## Ölçümlerin anlamı

İlk metin ve tam yanıt süreleri CameraX analiz callback'inden itibaren ölçülür;
JPEG hazırlama, ağ ve model beklemesi dahildir. Sensör pozlama zamanı veya
ses isteğine kadar gecikme değildir. Her turda tek görüntü ve aynı istem
gönderilir. En fazla saniyede bir gönderim yapılır; yavaş modelde daha seyrektir.

Ekrandaki tam yanıt P95'i son 200 **tamamlanan** tur içindir. Zaman aşan veya
hatalı turlar P95'e katılmaz; rapordaki hata sayısıyla birlikte değerlendirin.
Boş yanıtlar ayrıca sayılır. Rapor kayıtlarında doğruluk etiketi yoktur;
false-safe rate veya sahada güvenlik başarısı çıkarılamaz. Model metni
kaydedilmediğinden içerik doğruluğunu ayrıca insan değerlendirmesiyle kaydedin.

Rapor v2'de `inputMode=client_content_image_and_prompt` görüntü ve istemin
aynı tamamlanmış kullanıcı turunda gönderildiğini gösterir. Her örneğin
`diagnostics` alanı yalnızca mesaj türlerini sayar: `visibleTextParts`,
`thoughtParts`, `inlineDataParts`, `outputTranscriptionMessages` ve üretim/girdi
bekleme bayrakları. İçerikleri kaydedilmez; düşünce parçaları yanıt olarak gösterilmez.
Normal metin parçaları yoksa `outputTranscription.text` görüntülenir; iki
kanal birlikte gelirse normal metin seçilir ve yanıt çoğaltılmaz.
`answerSource` seçilen kanalı, `outputTranscriptionCharacters` ise alınan
transkripsiyonun karakter sayısını gösterir. Metnin kendisi rapora yazılmaz.
Boş turda bu sayaçlar içerik gelmemesiyle farklı türde içerik gelmesini
ayırt etmeye yardımcı olur. Otomatik üç boş yanıt durdurması hata sayısını
artırır; bu tek başına HTTP/bağlantı hatası anlamına gelmez.

Uygulama ham kamera karelerini diske kaydetmez. Gönderilen verinin sağlayıcı
tarafındaki işlenmesi için hesabınıza geçerli Google API veri koşullarını inceleyin.

## Doğrulama

Bağlantı nesli, kurulum bekleme, tek sorgu, saniyelik sınır, boş yanıt,
gecikme başlangıcı ve zaman aşımı için JVM testleri vardır. Gerçek cihazda
kamera yönü, önizleme, arka plana geçiş, bağlantı kesilmesi, yanlış anahtar,
503 ve model yanıtı ayrıca denenmelidir. Canlı servis erişimi veya ölçülmüş
doğruluk iddiası yoktur. [ADR 0009](adr/0009-robotics-live-debug-deneyi.md).

4 Aralık yerel kontrolünde debug APK derlemesi ve altı JVM testi geçti.
Lint sıfır hata, 20 uyarı ile tamamlandı. İki Compose ekran testi derlendi.
Birleştirilmiş release manifestinde deney Activity'sinin bulunmadığı doğrulandı. Fiziksel cihaz
bağlı değildi; mevcut emülatör kullanılabilir duruma gelmediği için iki
Compose ekran testi çalıştırılmadı. Canlı API anahtarı kullanılmadı.

5 Aralık'ta kullanıcı Samsung SM-X210 tabletinden üç tamamlanmış fakat
metinsiz tur bildirdi. [İlk cihaz gözlemi ve sınırlar](../benchmark/results/robotics-live-2026-12-05.md).
Görüntü/istem gönderimi tek tamamlanmış kullanıcı turuna alındı; bunun
sorunu çözdüğü henüz canlı servisle doğrulanmadı.
Güncel APK tablete kuruldu; altı JVM testi ve dört Android protokol testi
geçti. Dört protokol testi Samsung SM-X210 üzerinde ağ/kamera kullanmadan
çalıştırıldı. Lint sıfır hata, 20 uyarı ile tamamlandı.

İkinci tablet raporunda normal metin parçaları yokken her turda bir
`outputTranscription` mesajı geldiği görüldü. İstemcinin bu metin alanını
okumama eksikliği düzeltildi. Güncel sürümde gerçek model yorumunun gelmesi
ve içeriğin doğruluğu canlı denemede doğrulanmalıdır.
Bu düzeltmede APK derlemesi, altı JVM testi ve emülatörde yedi protokol
testi geçti. Lint sıfır hata, 20 uyarı. Gerçek servis yanıtı henüz doğrulanmadı.
