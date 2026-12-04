# Çevre Asistanı 0.3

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

Durdur veya onPause kamerayı, HTTP çağrısını ya da WebSocket'i ve sesi kapatır. Görüntüler ve sonuçlar RAM'dedir. ViewModel anahtarı, ayarları ve özet ölçümleri tutar. Diskte yalnız bütçe kayıtları vardır. Varsayılan cihaz sınırları 40/gün, 12/oturum, 2 dakika, 5/dk. Dakika kontrolü 60,5 saniyelik kayan pencere kullanır. Hatalı/iptal edilmiş gönderimlerin bütçesi iade edilmez. Cihaz tarihi, veri temizleme ve harici kullanımlar nedeniyle bu sayım Google kotasıyla örtüşmeyebilir.

## Çıktı ve ses

Gemini.kt içindeki Prompt v2 ortak sistem talimatı, 5 görev ve şema içerir. Model noktası [y,x] ve kutu [ymin,xmin,ymax,xmax] ayrı doğrulanır. Kutu dışındaki nokta kullanılmaz. Sol/orta/sağ geçerli noktadan, yoksa kutu merkezinden çıkarılır. İkisi de yoksa konum verilmez. Snapshot kendi JPEG'ini herhangi bir kırpma olmadan ölçekler.

Zemin/üst engel 5, geçiş engeli 4 puan alır. Merkez +2, belirsizlik −1. Olası engeller önceliklidir. Son bildirilen nesneler ad, ilişki, yerleşim ve en yakın koordinatla bire bir eşleştirilir. 1000 birimlik ölçekte yatay veya dikey fark en az 150 olduğunda ya da bölge değişip yatay fark en az 45 olduğunda yeniden bildirim mümkündür. Kaybolma, belirsizliğin azalması ve ilişkinin değişmesi de eşleşmeyi kırar. Bu eşikler deneysel, gerçek dünya hareketi ölçülmez.

TTS yalnız cihazdaki Türkçe sesi seçer. Yeni bildirim eskisini keser. Kareden itibaren otomatik 8 sn, hızlı tek kare 20 sn, diğer manuel modlar 45 sn geçerlidir. Süresi dolan ses kesilir ve tekrar engellenir. Geç sonuç panelde işaretlenir. İlk gecikmede uyarı verilir, otomatik döngü devam edebilir.

## Ölçüm tanımları

- Kamera başlangıcı analizciye teslim anıdır. Kamera → doğrulanmış yanıt süreleri monoton saatle hesaplanır. Model başına son 100 kamera yanıtından ortalama ve en yakın sıra yöntemiyle P50/P95 hesaplanır. Geç sonuçlar dahil, karşılaştırma ve hatalar hariçtir.
- İstek süresi gövde hazırlığı, ağ ve doğrulamayı kapsar. Live bağlantı kurulumu ayrıca ölçülür. Karşılaştırmada önceki modelin süresi diğer modele yazılmaz. Gerçek sıklık son iki otomatik istek başlangıcının farkından hesaplanır.
- Ses süresi kareden TTS motorunun ilk onStart geri çağrısına kadardır. Hoparlörden ölçüm yapılmaz. Her başarılı kare ses üretmeyebilir.
- JPEG boyutu toplam ağ trafiği değildir. Token sayısı yalnız API bildirirse gösterilir. Live toplamı bağlam içerebilir. İstek kimliği ve zaman yereldir. API modelVersion alanı varsa ayrıca gösterilir.
