# 0031: Haritadan yol geçişi uyarısı ve her ekranda sesli komut

Tarih: 2026-12-28. Durum: kabul (Can'ın isteği), tablette ve dışarıda doğrulanacak.

## Karar
- Rota çizgisinin OpenStreetMap'teki bir araç yolunu kestiği yerler ve rotanın yanındaki işaretli geçitler 20 m
  kala ve geçişte söylenir: "Dur, dinle ve kontrol et". "Geç" veya "yol boş" hiçbir zaman söylenmez.
- Harita verisi alınamazsa bu bir kez söylenir. Uyarı gelmemesi yol olmadığını göstermez; harita eksiktir.
- Ses kısma tuşu her ekranda (yürürken de) tek bir komut dinler. Ekrandaki her büyük düğme adıyla söylenebilir.
- Yazı oku ve ana ekran sorularını kendiliğinden sorar.

## Sınırlar
Yol kesişimi geometriden bulunur: rota yolun ortasından çizilmişse yan sokak geçişleri kaçabilir. Rota çizgisi
Overpass sunucusuna gider. Ses kısma tuşu uygulama açıkken sesi kısmaz.
