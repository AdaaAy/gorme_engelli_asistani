# 0017 — Uyarılar beklenmedik biçimde biterse duyurulur

Tarih: 26 Aralık 2026. Durum: kabul edildi (ekip kararı); telefonda arama denemesi bekliyor.

## Bağlam

Bağımsız inceleme (A1-01) oturum kendiliğinden kapandığında kullanıcıya hiçbir işaret gitmediğini gösterdi.
Sessizlik "yol temiz" sanılabilir.

## Karar (Adım Lab 0.9.18)

- Durdur düğmesi dışındaki her bitişte alçalan üç ton, uzun titreşim ve "Uyarılar durdu." cümlesi verilir. Buna uygulamadan
  çıkma, ekranın kapanması, kamera hatası ve kayıt yazma hatası dahildir.
- Son mesaj oturumdan bağımsız sürer; en çok 7 saniye sonra her şey bırakılır. Ekran kapanınca işlemci uyumasın diye
  bu süre için uyanık tutma kilidi (`WAKE_LOCK`) alınır. Yeni oturum başlarsa eski mesaj kesilir.
- Titreşim alarm türündedir, çünkü Android arka plandaki uygulamanın öteki titreşimlerini reddeder. Ekran kapanışı ilk
  titreşimi kesebildiği için 1,2 saniye sonra yinelenir.
- Türkçe çevrimdışı ses yoksa ton her durumda çalar. Ayarlarda bütün geri bildirimler kapalıysa işaret de verilmez.
- Bip ve "Dur" kuralları değişmedi.

## Sınırlar

- Android uygulamayı zorla kapatırsa, uygulama çökerse veya cihaz kapanırsa işaret verilemez.
- Ses kısıksa ton ve cümle duyulmaz. Titreşim motoru olmayan cihazda yalnız ses vardır.
- Üstte küçük pencereyle gelen arama uygulamayı durdurmayabilir; o durumda uyarılar sürer ve bu işaret gelmez.
