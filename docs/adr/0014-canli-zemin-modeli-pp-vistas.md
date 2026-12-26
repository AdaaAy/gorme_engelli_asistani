# 0014 — Canlı zemin modeli PP Vistas

Tarih: 26 Aralık 2026. Durum: kabul edildi (ekip kararı); kuru hava ve başka semt denemesi bekliyor.
Model sürümü [ADR 0019](0019-yeni-zemin-modelleri.md) ile yenilendi.
ADR 0012'nin yalnız "Tek canlı model seçimi" bölümünün yerini alır.

## Karar

Adım Lab 0.9.14 ile canlı zemin modeli **PP-MobileSeg-Tiny, 50 tur Vistas + 7 tur SANPO** (`PPV`) olur.
YOLO26n-sem 7. tur ve diğer adaylar karşılaştırma ekranında kalır. Geri dönüş tek satırdır: `Model.LIVE`.

`PrototypeSafety` kapısı değişmedi. "Dur" uyarısı ve bipler derinlikle çalışır; sesli kaçınma yönü ve mesafe yoktur.

## Gerekçe

Ekibin kendi çektiği 45 fotoğraf ve 15 videodan 85 karede yol ve kaldırım noktaları, model çıktısına
bakılmadan elle işaretlendi. Girdi uygulamadaki gibi dikey 3:4 kadrajdır.

| Ölçüm | YOLO 7 | PP Vistas |
|---|---:|---:|
| Video: yola kaldırım dedi | 28 / 58 | 1 / 58 |
| Video: yolu doğru bildi | 21 / 58 | 49 / 58 |
| Video: taş veya beton kaldırımı bildi | 26 / 26 | 21 / 26 |
| Video: asfalt kaldırımı bildi | 25 / 27 | 13 / 27 |
| Fotoğraf: yola kaldırım dedi | 18 / 42 | 0 / 42 |
| Fotoğraf: kaldırımı bildi | 11 / 25 | 13 / 25 |

Videolarda yola kaldırım deme farkı -46,6 puandır (video yeniden örneklemesi %95: -61,3 ile -30,4).
Yolu kaldırım sanmak, kaldırımı kaçırmaktan daha tehlikelidir. SM-X210 üzerinde XNNPACK P95 iki modelde
de 72 ms'dir.

SANPO göğüs kamerası sınavında iki modelin yol hatası benzerdi ve PP Vistas kaldırımı 9,1 puan az
yakalamıştı ([0.9 notları](../ADIM-09.md)). Karar, uygulamanın kullanılacağı sokaklardaki sonuca dayanır.

## Sınırlar

- Tek semt, tek yağmurlu gün ve birbirine benzeyen kareler; noktaları tek değerlendirici işaretledi.
- Asfalt kaplı kaldırımların yarısı tanınmıyor ve bir kısmına yol deniyor. Buralarda gereksiz "taşıt yolu"
  uyarısı artabilir.
- Bu ölçüm engel algılama veya güvenli yürüyüş başarımı değildir.
- Fotoğraf ve video kareleri yalnız sınav içindir; eğitimde veya eşik seçiminde kullanılmaz, depoya konmaz.
- Vistas ağırlığının kullanım koşulları netleşmedi. Model dosyası ve bu APK dağıtılmaz.
