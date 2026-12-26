# 0015 — Ana düğmede bip ve "Dur"

Tarih: 26 Aralık 2026. Durum: kabul edildi (ekip kararı). Zemin cümlesi maddesinin yerine geçti: 0016.
ADR 0012'nin güvenlik kapısı değişmedi.

## Bağlam

0.9.14'te "Yönlendirmeyi başlat" yalnız "Veri güvenilir değil. Durun ve çevreyi tarayın." dedi. Bu ekran,
derinlik ile güven görüntüsünün zaman damgalarının birebir eşit olmasını bekliyordu. SM-X210'da dolu karelerde
damgalar farklıdır. İki iç mekân kaydında karelerin %71'i ve %60'ı bu nedenle elendi. Deneme ekranındaki
bip ve "Dur" ise aynı kameradan ve 10 ms içinde gelen çiftleri kullanır.

## Karar

Adım Lab 0.9.15 ile "Yönlendirmeyi başlat" ve "Hedefe git", deneme ekranının bip ve "Dur" sistemini (`NearGuard`) kullanır.

- Bip yaklaşık 1,5 metrede başlar, yaklaştıkça sıklaşır; yaklaşık 1 metrede bir kez "Dur" denir. Eşikler değişmedi.
- Derinlik yoksa veya kesilirse "Veri güvenilir değil. Durun ve çevreyi tarayın." yinelenir. Başta bir kez
  "Bekle. Tableti yavaşça yana kaydır" denir.
- Sesin tek kaynağı `NearMonitor`'dür. Eski karar zinciri çalışır ve kaydedilir, kendisi ses vermez.
- PP Vistas birlikte çalışır. Yol, merdiven, geçit ve bordür cümleleri en düşük öncelikle söylenir; bip ve "Dur" onları keser.
  Bu cümleler hâlâ birebir eşleşen derinlik ister, bu yüzden SM-X210'da nadiren duyulur.
- Sesli kaçınma yönü ve mesafe yoktur (`depthValidated=false`). Tarama sonucu yalnız deneme ekranındadır.
- Ayarlardaki konuşma ve titreşim seçimi bu ekranda geçerlidir.

Tek kameradan derinlik deneyi eski yolda kalır ve uyarı vermez.

## Sınırlar

- Bip olmaması yolun boş olduğunu göstermez. Parlak veya düz yüzeylerde uygulama sık sık göremediğini söyler.
- Ek işlenmiş derinlik okuması ve model aynı anda çalışır; uzun oturumda hız ve ısı ölçülmedi.
- 128/255 güven ve 250 ms yaş sınırları korunur. Bu değişiklik engel yakalama oranı ölçümü değildir.
