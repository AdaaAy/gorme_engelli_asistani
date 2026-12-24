# 619 durak takibi: yazılım doğrulaması

Tarih: 28 Kasım 2026. Gerçek cihaz veya yolculuk ölçümü değildir.

## Veri ve kullanım

İlk yön 619 Seyrek → Ulukent Aktarma Merkezi 2. Resmî ESHOT sayfasından
28 Kasım'da alınan kopya 16 durak ve 204 güzergâh noktası içerir; başlangıç
Bakırçay Üniversitesi (21593), son Ulukent Aktarma (21495).
Kaynak: https://www.eshot.gov.tr/tr/UlasimSaatleri/619/288

`android/` içinde `gradlew.bat installTubitakDebug` ile kur. Ana ekranda
“619 durak takibi”ni aç, biniş ve iniş durağını seç, seçili biniş durağında
otobüse bindikten sonra takibi başlat. Kesin konum izni ve telefon GPS'i
açık olmalıdır. Ekranı açık ve uygulamayı ön planda tut. Pencereyi kapatmak
takibi durdurur. Bitirme flavor'da bu giriş gösterilmez.

## Yazılım kontrolleri

- StopTrackerTest: sıralı ilerleme, bir önceki durakta hazırlık, hedef
  yakınlığı, tek örnekle karar vermeme, düşük doğruluk, eski/gelecek/sırasız
  konum, konum gelmemesi, konum sıçraması, atlanan durak, güzergâh dışı
  konum, çakışan duraklar ve izin/sağlayıcı kaybı sonrası kanıt sıfırlama.
- 16 transit JVM testi geçti; hata ve atlanan test yok.
- `assembleTubitakDebug` ve `assembleBitirmeDebug` başarılı.
- `transit:lintDebug` sorunsuz. `app:testTubitakDebugUnitTest` görevinde
  bu flavor için test kaynağı yok (NO-SOURCE); test başarısı olarak sayılmadı.
- Birleşmiş manifestlerde konum izinleri yalnız TÜBİTAK sürümünde bulundu.
  Paketlenen TÜBİTAK APK'sında 16 durak ve 204 geometri noktası doğrulandı.

## Bekleyen cihaz ve saha kontrolleri

Gerçek biniş durağı/yolculuk seçilerek her durak geçişi bağımsız kaydedilmeli;
geç, eksik ve toplam başarısız iniş bildirimi sayılmalıdır. GPS doğruluğu,
duraklarda iki örneğe yetecek süre, uygulamadan ayrılma/geri dönme, izin
iptali, internet kesilmesi, TTS ve kritik engel sesi önceliği ayrıca denenmeli.
Arka planda takip henüz yoktur. Statik veri güncellemesi otomatik değildir.
Eşikler cihazda kalibre edilmedi. Başarı oranı veya gecikme iddiası yoktur.
