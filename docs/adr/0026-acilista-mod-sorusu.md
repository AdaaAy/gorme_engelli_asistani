# 0026 — Açılışta mod sorusu

Tarih: 28 Aralık 2026
Durum: Denemede (Can istedi). 0024'teki "Yürüyüş başlasın mı?" sorusunun yerine geçer.

## Karar

- Ana ekran bir kez "Hangi modu kullanmak istersiniz? Yürü, hedefe git veya yazı oku." diye sorar ve söylenen modu açar.
- Yalnız bir modun adı açıkça söylenirse açılır. "Evet", "yürüme" veya iki mod birden anlaşılmamış sayılır; bir kez daha
  sorulur, sonra susulur. "Hayır" deyince hiçbir şey açılmaz.
- 0024'ün diğer kuralları aynıdır: mikrofon yürüyüşte açılmaz, dokunma hep çalışır, Ayarlar'dan kapatılabilir.
- ARCore olmayan cihazda sorulmaz; orada yalnız yazı okuma vardır.

## Sınırlar

- Gürültüde tanıma ve TalkBack açıkken soru denenmedi.
