# ADR 0009: Robotics Live için bağımsız debug ekranı

Tarih: 4 Aralık 2026. Durum: araştırma deneyi; cihaz ve servis doğrulaması bekliyor.

## Bağlam

Ekip, buluttaki Gemini Robotics modelini Android kamerasıyla denemek istiyor.
Ana engel algılama yolunun cihaz üzerinde ve ağdan bağımsız kalması gerekiyor.
Mevcut Python/Android model prototipi yerine ana Gradle projesinin Compose,
AGP 9 ve sürüm kataloğu düzeni yeniden kullanılır.

## Karar

`android/app/src/debug/` içinde ayrı launcher Activity sağlanır. Release sürümü
bu Activity'yi veya OkHttp deney bağımlılığını içermez. Ağ izni debug manifestinde
açıkça tanımlanır; release'in mevcut Google bağımlılıklarından gelen ağ izni
bu deneyden bağımsızdır. Uygulama
modülündeki deney, `:perception`, `Guidance`, navigasyon veya ses akışına bağlanmaz.
Bu araştırma izni, ana algılama yolunun cihaz üzerinde kalması kuralını değiştirmez.

Model kimliği `gemini-robotics-er-2-streaming-preview`; bağlantı ham WebSocket
Live API üzerinden kurulur. API anahtarı ekran açıldıktan sonra girilir;
APK'ya, kaynaklara, diske, rapora veya günlüğe yazılmaz. Bu yalnızca kişisel
debug denemesidir; dağıtılan bir üründe kalıcı anahtar yerine sunucudan
üretilen kısa ömürlü token gerekir.

Kullanıcı görüntü paylaşımını onaylayıp başlatınca arka kamera açılır.
En fazla saniyede bir JPEG (uzun kenar en fazla 640 piksel, kalite 75) gönderilir.
Yeni görüntü ve istem, önceki `turnComplete` alınmadan gönderilmez. Kurulum
ve yanıt beklemesi 20 saniyede kesilir; kamera karesi beş saniye gelmezse
deney durur. Otomatik yeniden bağlanma yoktur. Arka plana geçiş ve hata
bağlantıyı, kamerayı ve gösterilen model yorumunu kapatır. Yeniden bağlanmada
eski oturum callback'leri reddedilir.

## Sonuçlar ve sınırlar

Model metni Türkçe betimleme içindir. İstemde hareket komutu, güvenli geçiş
iddiası ve metre tahmini istenmez; bu istem modelin hatasız davranacağını
garanti etmez. Mikrofon, TTS ve fiziksel eylem araçları eklenmez.

Kamera analiz callback'inden ilk metin ve tur tamamlanmasına kadar süreler,
boş tur ve hata sayıları ölçülür. Son 200 tamamlanan tur için P95 gösterilir;
hatalı/zaman aşan turlar bu P95'e girmez ve ayrıca hata sayısında belirtilir.
Kullanıcı durdurduktan sonra görüntü, anahtar ve model metni içermeyen JSON
raporunu dosyaya kaydedebilir. Uyarı/ses P95'i ve false-safe rate ölçülmez.

Telefon, model erişim yetkisi, gerçek 503 davranışı, TalkBack ve görüntü
doğruluğu ayrıca doğrulanmalıdır. Deneme sabit konumda yapılır.

## Kaynaklar

- [Robotics streaming](https://ai.google.dev/gemini-api/docs/robotics-streaming)
- [Ham WebSocket bağlantısı](https://ai.google.dev/gemini-api/docs/live-api/get-started-websocket)
- [Kısa ömürlü token](https://ai.google.dev/gemini-api/docs/live-api/ephemeral-tokens)
- [OkHttp 4.12.0 sürüm kaynağı](https://github.com/square/okhttp/tree/parent-4.12.0)

## 5 Aralık 2026 deney güncellemesi

İlk tablet raporunda üç tur tamamlanmış fakat görünür metin alınmamıştır.
Görüntü ve istem tek `clientContent` kullanıcı turunda, `turnComplete=true`
ile gönderilir. İçerik içermeyen sınırlı mesaj türü sayaçları rapor v2'ye eklenir.
Üç ardışık boş yanıtta deney durur. Bu değişikliklerin canlı servisle
doğrulanması bekler; boş yanıtın kök nedeni kesinleştirilmiş değildir.
