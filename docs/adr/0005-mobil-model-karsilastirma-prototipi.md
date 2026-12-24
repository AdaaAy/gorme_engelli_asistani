# ADR 0005: Mobil model karşılaştırmasını bağımsız prototipte yürütme

Tarih: 13 Kasım 2026. Durum: araştırma deneyi için kabul edildi.

Kullanıcı alternatif modelleri web veya bilgisayar yerine gerçek telefonda denemek istiyor.
Ada'nın mevcut modülleri korunurken ilk alternatif olarak YOLOE-26n, 97 sabit sınıf istemiyle
`ml/vision-prototype/android` uygulamasına eklenir. Mevcut YOLO26n aynı 320×320 çözünürlükte
referanstır. Depth Anything V2 Metric Outdoor Small isteğe bağlı olarak çalışır.

YOLOE aktarımı bilgisayarda sayısal eşleşme ve zaman ölçümünden geçer. Cihaz ölçümü için
uygulama içi test sağlanır; cihaz ölçülmeden telefon hızı veya saha başarısı iddia edilmez.
Bu APK deney aracıdır; kök uygulamadaki algılama/ses/navigasyon akışına henüz bağlanmaz.
Model değişimi kamera oturumunu kapatıp yeni Activity ve model oturumu açar; eski kutu ve
mesafe önbelleği paylaşılmaz. İstemler ağırlığa gömülüdür, telefonda metin kodlayıcı çalışmaz.

Sonraki adım, gerçek telefon sonuçlarıyla model seçimi ve uygun Detector/DepthProvider
uyarlayıcılarının ortak mimariye taşınmasıdır. Kaynak: prototip docs/mobil-0.4.md.
