# Robotics Live: ilk tablet denemesinde boş metin

İnceleme tarihi: 5 Aralık 2026. Kaynak: kullanıcının paylaştığı
`robotics-live-1796418935310.json` oturum raporu.

İki ham oturum raporu yerelde `benchmark/results/raw/` altında tutulur ve
Git tarafından yok sayılır. Paylaşılan ölçüm özeti bu belgededir; aşağıdaki
dosya adları kaynak kimliğidir, depoda bulunan dosyalara bağlantı değildir.

- Cihaz: Samsung SM-X210 (Galaxy Tab A9+).
- Model: `gemini-robotics-er-2-streaming-preview`.
- APK kaynak kaydı: `5be835ce92763e6e1367ea0e2e97ce879c2452de`, `sourceDirty=true`.
- Tamamlanan tur: 3; boş metinli tur: 3; kaydedilen hata: 0.
- Tamamlanma süreleri: 3320, 3006 ve 2099 ms.
- İlk metin süreleri: üçünde de null.

Bu kayıt, istemcinin tur tamamlanma mesajı işlediğini gösterir. Kullanılabilir
model yorumu alınmadığı için başarılı yanıt gecikmesi veya doğruluk sonucu değildir.
Üç örnek saha performansı hakkında çıkarım için yeterli değildir. Ham sunucu
mesajları kaydedilmediğinden, boş model üretimi ile ayrıştırma/girdi protokolü
sorunu ayırt edilemiyor. Görüntü kalitesi, sahne ve sağlayıcı tarafındaki
üretim nedeni raporda yoktur. False-safe rate ve ses gecikmesi ölçülmedi.

## Sonraki denemenin farkı

Önceki sürüm görüntü ve istemi ayrı `realtimeInput` mesajlarıyla gönderiyordu.
Güncellemede bunlar tek `clientContent` kullanıcı turuna alındı ve
`turnComplete=true` ile sonlandırıldı; bu, resmî Robotics görüntü örneğindeki
`send_client_content` biçimiyle uyumludur. Bunun boş yanıtın kesin nedeni
olduğu veya giderildiği henüz doğrulanmadı.

Rapor v2 her tamamlanan tur için yalnızca mesaj/parça türü sayaçları ekler:
görünür metin, düşünce, medya, transkripsiyon, üretim bitişi, girdi bekleme ve
izin verilen etkileşim durumları. Metin, düşünce içeriği, görüntü ve anahtar
rapora yazılmaz. Üç ardışık boş yanıttan sonra oturum otomatik durur ve hata
sayısı bir artar. Bu durdurma, sağlayıcının HTTP hatası değildir.

Bekleyen doğrulama: güncel APK ile aynı tablette en az üç tur deneme;
görünür yanıt alınması, boş yanıtta yeni sayaçların incelenmesi ve aynı
sahnelerde insan doğruluk değerlendirmesi.

Yerel doğrulama: güncel debug APK derlemesi ve altı JVM testi geçti.
Lint: sıfır hata, 20 uyarı. Güncel APK Samsung SM-X210'a USB üzerinden
kuruldu. Gerçek ağa veya kameraya erişmeyen dört Android protokol testi
aynı tablette `AndroidJUnitRunner` ile geçti (`OK (4 tests)`). Testler tek
kullanıcı turu, parçalı metin/beyaz boşluk birleştirme, düşünce/medya içeriğinin
rapora sızmaması ve çıktı boyutu sınırını kontrol eder. Emülatör Gradle
görevi sıfır test bildirdi; bu bir başarılı test koşusu sayılmadı. İki Compose
ekran testi bu güncellemede çalıştırılmadı. Canlı servis için anahtar kullanılmadı.

Kaynak: [Google Robotics streaming görüntü örneği](https://ai.google.dev/gemini-api/docs/robotics-streaming).

## İkinci tablet raporu: farklı çıktı kanalı

Kaynak: `robotics-live-1796420211653.json`, şema v2, aynı Samsung SM-X210.
Tek kullanıcı turu gönderimi etkin. Üç tur yine boş sayılmıştır; süreler
2236, 3457 ve 3476 ms, ilk metin süreleri null. Her turda dört
`serverContent` mesajı, sıfır `modelParts` ve bir `outputTranscription`
mesajı vardır. Üçünde de `generationCompleteSeen=true`.

`errors=1`, üç ardışık boş yanıttan sonra istemcinin kendi durdurma
sayacıdır; `lastErrorCode=null`, bu kayıttan HTTP hatası çıkarılamaz.

Sayaçlar transkripsiyon alanının geldiğini gösteriyor, fakat alan içeriği
kaydedilmediği için metnin boş olup olmadığı bilinmiyor. İstemci yalnızca
`modelTurn.parts.text` alanını gösteriyordu; `outputTranscription.text`
okunmuyordu. Güncellemede normal metin yoksa transkripsiyon metni gösterilir.
Her iki kanal gelirse normal metin seçilir, aynı yanıt iki kez birleştirilmez.
İlk metin süresi iki kanaldan gelen ilk görünür metni kapsar. Rapora yalnızca
`answerSource` ve `outputTranscriptionCharacters` eklenir; içerik yazılmaz.
Bu ayrıştırma eksikliği giderildi; gerçek metin ve görüntü doğruluğu yeni
canlı denemede ayrıca doğrulanmalıdır.

Transkripsiyon düzeltmesinin yerel kontrolü: APK ve test APK'sı derlendi;
altı JVM testi geçti; lint sıfır hata, 20 uyarı. Yedi protokol testi
`emulator-5554` üzerinde doğrudan `AndroidJUnitRunner` ile geçti (`OK (7 tests)`).
Testler transkripsiyonun yedek yanıt olarak seçilmesini, parçalı metindeki
boşlukları, iki kanalın çoğaltılmamasını ve boş transkripsiyonun yanıt
sayılmamasını da kapsar. Bu testlerde canlı servis kullanılmadı.
