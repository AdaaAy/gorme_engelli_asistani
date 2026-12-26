# 0016 — Zemin uyarısı bip ile aynı derinliği kullanır

Tarih: 26 Aralık 2026. Durum: kabul edildi (ekip kararı); gündüz saha denemesi bekliyor.
ADR 0015'in zemin cümlesi maddesinin yerini alır.

## Bağlam

0.9.15'te "Taşıt yolu olasılığı" gibi cümleler pratikte duyulamıyordu. Derinlik ile güven damgasının birebir
eşit olmasını ve 300 ms'den genç bir maske istiyorlardı. SM-X210'da eşit damgalı 69 karenin hiçbirinde nokta
yoktu, maske yaşı ortancası ise yaklaşık 515 ms'ydi.

## Karar (Adım Lab 0.9.16)

- `SurfaceWatch`, biplerin kullandığı ham derinlik çiftleriyle çalışır. Son 1 saniyede ölçülen zemin kareleri,
  maskeyi üreten kameranın konumundan etiketlenir. Bu yüzden 1 saniyeye kadar eski maske kabul edilir.
- Sınıf sayıları `Navigator` ile aynıdır: en az 5 zemin karesi, yol için en az 4 kare ve %35 pay. Uyarı art arda iki
  ayrı maske ister. Aynı cümle en erken 8 saniyede yinelenir. Bip ve "Dur" cümleyi keser.
- Ana düğme ve "Hedefe git", modeli XNNPACK ile çalıştırır. Kamera görüntüsü dönüşümü hızlandırıldı, renkler aynıdır.
- Bip ve "Dur" kuralları ve `PrototypeSafety` kapısı değişmedi. Sesli yön ve mesafe yoktur.
- `ground.csv` zemin karesi sayısını, sınıfı ve maske yaşını yazar.

## Sınırlar

- Cümle gelmemesi zeminin güvenli olduğunu göstermez. Zemin ölçülemediğinde bu uyarı çalışmaz. On iç mekân
  kaydının ikisinde zemin hiç bulunmadı, diğerlerinde ham karelerin %9 ile %78'inde bulundu.
- PP Vistas asfalt kaldırımların yaklaşık yarısını tanımıyor (ADR 0014). Buralarda yanlış "taşıt yolu" uyarısı artar.
- Merdiven yalnız zemin düzleminde görünen kısmıyla aranır; gerçek merdivende kanıtlanmadı.

## Ek: 0.9.17, kaldırımdan alçak yol

0.9.16 ile kaldırım kenarından yola bakılan kayıtta uyarı gelmedi. Yol yaklaşık 10–30 cm aşağıda ve 3 metre
ilerideydi. Kural yalnız yürünen düzlemin ±5,5 cm'sine ve 2,9 metreye bakıyordu.

- Yalnız yol uyarısı için 30 cm'ye kadar alçak zemin ve 4 metreye kadar mesafe de sayılır. Alçak kareler maskede kendi
  yükseklikleriyle aranır. Eşikler aynıdır (en az 4 yol karesi, %35 pay, iki ayrı maske). Pay, yakın zeminde,
  bütün zeminde ve yalnız alçak zeminde ayrı ayrı hesaplanır; biri yeterse uyarı verilir.
- Öteki zemin cümleleri, bip ve "Dur" kuralları değişmedi. Bu, kullanıcının seçimidir: yalnız işlenmiş derinliğin
  uydurduğu çukurda yanlış "Dur" sürebilir.
- Maskeler kaydedilmediği için eski kayıtlarda yalnız ölçüm kısmı denenebilir, cümlenin doğruluğu denenemez.
- Bu uyarının kendi zemin bulucusu, 35 cm'den az alçak noktaları gerçek zeminin kanıtı saymaz. Yoksa görünen yol kaldırımı
  "masa" gibi elerdi. Biplerin zemin bulucusunda bu sınır 15 cm olarak kaldı.
- `ground.csv` alçak zemin ve alçak yol karesi sayılarını da yazar.
