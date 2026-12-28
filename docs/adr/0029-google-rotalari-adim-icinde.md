# ADR 0029: Google rotaları Adım içinde

- **Durum:** Denemede; gerçek cihaz ve GPS denemesi bekliyor
- **Tarih:** 2026-12-28
- **Karar veren:** Can (proje ekibi)
- **Dayandığı deneyler:** [0027](0027-eshot-deneyi.md), [0028](0028-google-transit.md) (Görkem)

## Karar

- Görkem'in rota deneyi ayrı "Adım Rota" uygulaması olarak kalmaz, Adım'a eklenir (0.16.0).
  Uygulama kimliği `dev.adim.lab` kalır; tabletteki uygulama güncellenir, kayıtlar korunur.
- Google anahtarı uygulamaya derleme sırasında gömülür. Anahtar yalnız bilgisayardaki
  `local.properties` dosyasında durur: `google.routes.key=...`. **Depo herkese açıktır, anahtar commit'lenmez.**
- Anahtar varsa başlangıç seçeneği **Otomatik**tir: önce Google, yürüyüş rotası alınamazsa FOSSGIS.
  Anahtar yoksa toplu taşıma kapalı başlar ve yürüyüş eskisi gibi çalışır.
- ESHOT kapsam dışı kalır ([0013](0013-eshot-kapsam-disi.md)). `eshot.gtfs` yoksa yerel tarife seçeneği,
  durak araması ve örnek yolculuk ekranda görünmez.

## Sınırlar

- Uygulamaya gömülen anahtar APK'dan çıkarılabilir. APK yalnız özelden paylaşılır.
  [Maps Demo Key](https://developers.google.com/maps/demo-key) kart istemez, her servis için günde 100 istekle sınırlıdır
  ve yalnız deneme içindir. Yayın için kısıtlı bir anahtar ya da aracı sunucu gerekir.
- Google'a konum ve hedef gider. Hedef seçilmeden önce ekranda yazılır.
- Google "düz git" derken yol belirgin kıvrılıyorsa dönüş söylenmez. Bilinen açık, şimdilik böyle kalır.
