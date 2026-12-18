# Çevre Asistanı 0.11.0

## Yolculuk

Yürüyüşte bekleyen ve okunmakta olan betimlemeler için aynı 7 saniyelik sınır kullanılır. Süre, analiz edilen son karenin zamanından başlar. Ardışık kareler arasında 1.400 ms aşılırsa yeni bir görüntü dizisi başlar. Bağlantı veya kota hatasında önceki kare çifti ve zaman damgası temizlenir. Yeni istek için iki yeni kare gerekir. Ses odağı geçici olarak kaybedilmişse kuyruğun temizlenmesi bekleme durumunu kaldırmaz.

`JourneyActivity` gerçek rotayı Maps SDK haritasında önizler. `JourneyService` kamera servisini ve GPS/Routes API tabanlı rota takibini birlikte yürütür. Rota sesi mevcut JourneyAudio kuyruğundan verilir; kamera uyarıları önceliklidir. Rota geometrisi ve konum modelle paylaşılmaz. [ADR 0009](../docs/adr/0009-bulut-uygulama-ici-rota.md).

`JourneyCloud` son iki uygun kareyi tek JPEG içinde seçili REST veya WebSocket sağlayıcısına gönderir. Aynı anda tek istek çalışır. Yanıt geldiğinde son karenin yaşı, yönü, görüntü tonları ve kamera akışının sürekliliği karşılaştırılır. Kesinti öncesindeki veya 7 saniyeyi aşmış yanıt ses kuyruğuna girmez. Güncel bulguları `SceneMemory` önceliklendirir ve tekrarları bastırır. Servis, sesi başlatmadan hemen önce güncelliği tekrar denetler.

Yürüyüş ve örnek video aynı `JourneyCloud` ve `JourneyAudio` hattını kullanır. `WalkStamp` son görüntü, süreklilik ve yön değişimini kontrol eder. İstek kesintide ya da güncel karenin 7 saniyelik süresi dolunca iptal edilir. Kamera örnekleme hedefi 600 ms'dir. Live görüntü girişinde iki panel tek JPEG olarak iletilir, ardından kare kimliğini içeren görev gelir. İlk doğrulanmış araç çağrısı ses kuyruğuna girebilir. Sonraki gönderim önceki turun kapanmasını bekler. Protokol hatalarında aynı modelde önceki aktarım biçimine dönülebilir.

`SceneMemory.propose` bir bulguyu seslendirmeye ayırır. Ses motoru başarılı tamamlanmayı bildirirse tekrar bastırılır. Kesinti veya ses odağı reddinde bildirim serbest kalır ve sonraki güncel görüntüyle yeniden değerlendirilebilir. Bir sistem bildirimi çevre sesi sayacına girmez.

`FieldLog` uygulama içi olayları tek bir yazıcıyla zaman sıralı JSONL dosyalarına ekler. En fazla 20 oturum tutulur. Teknik kayıt oturum başına yaklaşık 2 MiB ile sınırlıdır. Kalan not alanı ayrıca ayrılır. Görüntülü işaretler açıkça etkinleştirilirse 12 işarete kadar ayrı JPEG kaydedilebilir. Model anahtarı, ham sunucu yanıtı, harita bildirim metni ve kesin konum alanları günlüğe yazılmaz. `FieldHistory` özet, zaman çizelgesi, etiket, dışa aktarım ve silme işlemlerini sağlar.

## Manuel betimleme ve deney araçları

```
MainActivity → Session → CameraFrames veya galleryFrame → JPEG
                      └─ VisionProvider → Gemini (HTTPS) veya RoboticsLive (WSS)
                         → SceneParser → ResultFrame
                                       ├─ NotificationPolicy → Voice
                                       └─ StateFlow → Snapshot ve ölçümler
```

## Görüntü ve oturum

CameraX arka kameranın en yeni karesini istek anında işleyip ImageProxy'yi kapatır. Galeri için Android dosya seçicisi kullanılır. JPEG, PNG veya WebP görüntüsünün yönü ve aynalaması EXIF üzerinden düzeltilir. Piksel verisi oranı korunarak yeniden kodlanır, kaynak dosyanın metadata'sı gönderilmez. Büyük görseller örneklenir. Varsayılan üst sınır 1280 piksel, kalite 85. Kameranın verdiği çözünürlük daha düşük olabilir.

Session önce cihaz bütçesini ve Live hız sınırını bekler. Otomatik modda bir yanıt bitmeden ikinci istek başlamaz. Aralık istek başlangıcından hesaplanır. Karşılaştırma tek Frame nesnesindeki aynı baytları kullanır. Her modelin çevre açıklaması, nesneleri, koordinatları ve nihai JSON'u ayrı gösterilir. Karşılaştırma hatada durur ve önceki sonuçları korur. Kamera bulgusu gibi seslendirmez.

Durdur veya onPause kamerayı, HTTP çağrısını ya da WebSocket'i ve sesi kapatır. Görüntüler ve sonuçlar RAM'dedir. ViewModel anahtarı, ayarları ve özet ölçümleri tutar. Varsayılan olarak diskte bütçe sayacı ve en fazla 60 teknik olay tutulur. Tanı kayıtları yalnız zaman, model, aşama, hata sınıfı, varsa sayısal kod ve süre içerir. Ham sunucu mesajı, anahtar, görüntü, soru ve yanıt kaydedilmez. Varsayılan cihaz sınırları 40/gün, 12/oturum, 2 dakika, 5/dk. Dakika kontrolü 60,5 saniyelik kayan pencere kullanır. Hatalı/iptal edilmiş gönderimlerin bütçesi iade edilmez. Cihaz tarihi, veri temizleme ve harici kullanımlar nedeniyle bu sayım Google kotasıyla örtüşmeyebilir.

## Çıktı ve ses

Gemini.kt içindeki Prompt v2 ortak sistem talimatı, 5 görev ve şema içerir. Model noktası [y,x] ve kutu [ymin,xmin,ymax,xmax] ayrı doğrulanır. Kutu dışındaki nokta kullanılmaz. Sol/orta/sağ geçerli noktadan, yoksa kutu merkezinden çıkarılır. İkisi de yoksa konum verilmez. Snapshot kendi JPEG'ini herhangi bir kırpma olmadan ölçekler.

Zemin/üst engel 5, geçiş engeli 4 puan alır. Merkez +2, belirsizlik −1. Olası engeller önceliklidir. Son bildirilen nesneler ad, ilişki, yerleşim ve en yakın koordinatla bire bir eşleştirilir. 1000 birimlik ölçekte yatay veya dikey fark en az 150 olduğunda ya da bölge değişip yatay fark en az 45 olduğunda yeniden bildirim mümkündür. Kaybolma, belirsizliğin azalması ve ilişkinin değişmesi de eşleşmeyi kırar. Bu eşikler deneysel, gerçek dünya hareketi ölçülmez.

TTS yalnız cihazdaki Türkçe sesi seçer. Yeni bildirim eskisini keser. Kareden itibaren otomatik 8 sn, hızlı tek kare 20 sn, diğer manuel modlar 45 sn geçerlidir. Süresi dolan bildirimin başlaması ve tekrarı engellenir. Zamanında başlayan cümleye otomatik modda 6,5 sn, manuelde 55 sn ses bütçesi ayrılır. Tamamlanma, hata ve kesilmeler ayrı izlenir. Geç sonuç panelde işaretlenir. İlk gecikmede uyarı verilir, otomatik döngü devam edebilir.

## Ölçüm tanımları

- Kamera başlangıcı analizciye teslim anıdır. Kamera → doğrulanmış yanıt süreleri monoton saatle hesaplanır. Model başına son 100 kamera yanıtından ortalama ve en yakın sıra yöntemiyle P50/P95 hesaplanır. Geç sonuçlar dahil, karşılaştırma ve hatalar hariçtir.
- İstek süresi gövde hazırlığı, ağ ve doğrulamayı kapsar. Live bağlantı kurulumu ayrıca ölçülür. Karşılaştırmada önceki modelin süresi diğer modele yazılmaz. Gerçek sıklık son iki otomatik istek başlangıcının farkından hesaplanır.
- Ses süresi kareden TTS motorunun ilk onStart geri çağrısına kadardır. Hoparlörden ölçüm yapılmaz. Her başarılı kare ses üretmeyebilir.
- JPEG boyutu toplam ağ trafiği değildir. Token sayısı yalnız API bildirirse gösterilir. Live toplamı bağlam içerebilir. İstek kimliği ve zaman yereldir. API modelVersion alanı varsa ayrıca gösterilir.
## Kadraj değişimi ve değerlendirme

CameraX yaklaşık 230 ms aralıkla parlaklık düzleminden 32×24 örnek alır. Bellekte en fazla 9 saniye ve 64 örnek tutulur. Otomatik analizde yanıt gelince kaynak kareyle aradaki örnekler karşılaştırılır. Dönüş değişirse veya parlaklık farkı en az 32 olan nokta sayısı tüm görüntüde 116'ya ya da 8×8 bölgede 26'ya ulaşırsa sonuç okunmaz. Örnekler arası boşluk 750 ms'yi aşarsa veya karşılaştırma örneği yoksa sonuç bilinmiyor sayılır. Bildirim ekranında ve raporda nedenler ayrı tutulur. Eşikler deneysel. Konuşma sırasında sahne yeniden doğrulanmaz.

Yerel ölçümde 8. saniyeden itibaren saniyede bir, önceki 4, 5 ve 7 saniyelik pencereler incelenir. Örtüşen ölçümler bağımsız deneme sayılmaz. Model çağrısı yoktur. Yerel özet ve son 60 kamera sonucu RAM'de saklanır. Kullanıcının isteğiyle kaydedilen JSON ölçüm ve etiketleri içerir. Fotoğraf, soru, yanıt metni ve anahtar dahil edilmez.

0.5 sürekli analizinde v3 şema, SceneMemory ve Video Replay kullanılır. Manuel görevler v2 kullanır. [Güncel sürekli analiz tasarımı ve ölçümler](REPLAY.md)
