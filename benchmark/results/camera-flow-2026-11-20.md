# Kamera akışı cihaz denemesi · 20 Kasım 2026

Samsung Galaxy Tab A9+ (SM-X210) üzerinde kullanıcı art arda “Emin değilim”
ve “Algılama yavaşladı” uyarıları duyduğunu bildirdi. Bazı oturumlarda ses
istekleri arasında 0,2–0,8 saniye vardı. Model seçimi ve sahne ayrıntıları
bu denemeyle belgelenmedi.

İlk özet alınırken `f50755bd-91dd-499f-a097-5f18d7c0beea` oturumunda
122 analiz karesi ve üç eşleşen ses örneği vardı. Analizden ses isteğine
P95 343,3 ms idi. Kare bekleme P95'i 44,3 ms, model çıkarımı P95'i 146,1 ms
ölçüldü. Tespit başlarken 11 kare için daha yeni hazır kare kaydı vardı.
Bu sonuçta oturum geçişlerinde kamera kayıtçısının kapanabilmesi nedeniyle
kamera olaylarının kapsamı ayrıca doğrulanmalıdır.

Tekrar filtresi süren kesintide neden değişiminin kısa aralıklı anons
üretmesini önleyecek şekilde düzeltildi. Kamera kayıtçısının kapanışında
yalnızca kapanan oturumun bağlantısının kaldırılması sağlandı.
Audio ve perception birim testleri ile debug APK derlemesi geçti.

Yeni APK'da ses tekrarlarının ve kamera kaydının cihaz doğrulaması bekliyor.
Gecikme iyileşmesi ve false-safe rate için yeni ölçüm gerekiyor.
