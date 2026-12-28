# 0031: Haritadan yol geçişi uyarısı ve her ekranda sesli komut

Tarih: 2026-12-28. Durum: kabul (Can'ın isteği), tablette ve dışarıda doğrulanacak.

## Karar
- Rota çizgisinin OpenStreetMap'teki bir araç yolunu kestiği yerler ve rotanın yanındaki işaretli geçitler 20 m
  kala ve geçişte söylenir: "Dur, dinle ve kontrol et". "Geç" veya "yol boş" hiçbir zaman söylenmez.
- Harita verisi alınamazsa bu bir kez söylenir. Uyarı gelmemesi yol olmadığını göstermez; harita eksiktir.
- Ses tuşları yalnız sesi ayarlar (Can, 0.18.1). Yürüyüş dışındaki ekranlarda mikrofon dokunmadan dinler;
  yalnız tam komut ya da "Adım" ile başlayan söz sayılır. Ekrandaki her büyük düğme adıyla söylenebilir.
- Yürürken mikrofon kapalıdır, çünkü dinleme uyarı seslerini kısabilir. Ekrana uzun basınca tek komut dinlenir.
- Yazı oku ve ana ekran sorularını kendiliğinden sorar.

## Sınırlar
Yol kesişimi geometriden bulunur: rota yolun ortasından çizilmişse yan sokak geçişleri kaçabilir. Rota çizgisi
Overpass sunucusuna gider. Sürekli dinlemede tanıyıcının kendi sesi ve pil tüketimi tablette ölçülmeli.

**0.18.2:** Yazı oku metni okurken mikrofon açık kalır ve yalnız durdurma sözlerini ("dur", "sus", "yeter",
"kapat" gibi) kabul eder. Okunan metinde geçen söz komut sayılmaz. Ekrandaki görüntüye dokunmak da keser.
Cihazda kendi sesinin üstünden duyup duymadığı henüz ölçülmedi.
