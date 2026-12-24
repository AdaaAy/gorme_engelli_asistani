# Adım Lab 0.7 — ilk tablet karşılaştırması

Tarih: 24 Aralık 2026. Cihaz: Samsung SM-X210, Android API 36.
Uygulama: `dev.adim.lab`, 0.7.0 (7), Release kaynağı `f7116c0`.
APK SHA-256: `647ee3f34174a2f74848dbecf1ba6b1eddaa11aba526ec8b37ac7f4f82298b69`.
APK imzası ve sekiz SANPO grafiğinin beklenen SHA-256 değerleri kontrol edildi.
ADB kurulumu `Success`, Activity açılışı `Status: ok`; açılış kontrolünde
AndroidRuntime hata kaydı görülmedi. Sonraki birim test düzeltmeleri bu hazır
APK'ya dahil değildir; bunlar test bağımlılıklarını ayıran değişikliklerdir.

## Kayıtların alınması

Kullanıcının tamamladığı kayıtlar, yetkili ADB `run-as` erişimiyle alındı.
`tools/review.py --pull --serial R92X51ET3SN` çalıştırıldı.
Kaynak JPEG ve nokta bulutu dosyaları aktarılmadı; sayısal tablolar ve üretilmiş
maskeler alındı. Yerel özet `reports/device/rapor.md`; ham kayıtlar Git dışında.

| Oturum | İçerik | Sonuç |
|---|---|---|
| `1798113179021-d3c2af` | SwiftNet canlı RGB denemesi | SAVED |
| `1798113360904-b5a32c` | 30 saniyelik ARCore kamera kaydı, 70 kare | NO_DEPTH |
| `1798113392390-aa99a1` | Aynı kaydın dört modelle yeniden oynatımı | NO_MATCH |

## Aynı 70 karede CPU karşılaştırması

Motor: ONNX Runtime CPU, dört iş parçacığı. Her modelin ilk üç ısınma örneği
dağılımdan çıkarıldı. Model sırası SwiftNet → PIDNet → YOLO → PP.
Oturumun `models.json` değerleri beklenen dört model hash'iyle eşleşiyor.

| Model | Tur | Ölçüm | Toplam P50 (ms) | Toplam P95 (ms) |
|---|---:|---:|---:|---:|
| YOLO26n-sem | 7 | 70 | 69,41 | 78,02 |
| PP-MobileSeg-Tiny | 3 | 70 | 77,01 | 82,78 |
| PIDNet-S | 5 | 70 | 198,01 | 219,67 |
| SwiftNet-R18 | 10 | 70 | 915,22 | 1027,05 |

Süreler ön işleme + çıkarım + son işlemdir. Kamera, diskten JPEG okuma,
arayüz ve ses çıkışını içermez; canlı FPS veya fiziksel uyarı gecikmesi değildir.
Karşılaştırma ölçüm aralığı 94,7 sn, en yüksek PSS 796 MiB, termal düzey 0.

## SwiftNet canlı RGB

33 ısınma dışı örnekte toplam P50 1009,00 ms, P95 1050,53 ms;
sensörden maskeye yaş P95 1193,97 ms. Sağlık ölçüm aralığı 38,4 sn,
maske üretimi 0,91/sn, kamera teslimi 17,77/sn. İşçi meşgulken
gönderilmeyen kare sayısı 123. En yüksek PSS 440 MiB, termal düzey 0.
5 maske/sn ve P95 yaş ≤300 ms araştırma hedefleri bu koşuda karşılanmadı.

SwiftNet'in eğitim doğrulamasındaki yüksek mIoU değeri, bu tablette canlı
kullanım için yeterli gerekçe değildir. Mevcut CPU koşulunda YOLO ve PP
öncelikli canlı hız adaylarıdır. Doğruluk sıralaması bu kayıttan çıkarılamaz.

## Derinlik ve doğruluk sınırları

- ARCore oturumundaki 244 derinlik ölçümünde geçerli nokta sayısı ve merkez
  kapsaması sıfırdı. Zemin tahmini yoktu. İzleme/belirsizlik/eski veri
  durumları kaydedildi. Bu veri, cihazın hiçbir koşulda derinlik sağlayamadığı
  sonucunu vermez; bu oturumda kullanılabilir derinlik elde edilmedi.
- Yeniden oynatmada maske zaman eşleşmesi PIDNet %24,18, YOLO %51,64,
  PP %50,41, SwiftNet %0. Bu oranlar geçerli derinlik veya engel başarısı
  değildir. Dört modelde de geometriyle güvenilir engel değerlendirmesi yoktur.
- Referans etiketli kare sayısı sıfır. Alt orta bölgedeki sekiz sınıf
  uyuşmazlığı %26,26; çoğunluk doğru etiket kabul edilmedi. Model doğruluğu,
  yolun kaldırım sanılma oranı ve false-safe rate hesaplanmadı.
- Tüm sağlık kayıtlarında pil %1. Güç modu veya düşük pilin performansa etkisi
  kontrol edilmedi. Yeni kıyas şarj edilmiş cihazda tekrarlanmalı.
- Tek kısa kayıt ve tek sıra kullanıldı; 15–30 dakikalık ısınma, farklı
  sahneler ve tekrarlı başlangıç sıcaklığı karşılaştırması yapılmadı.
- Fiziksel ses/titreşim başlangıcı ve P95 uyarı gecikmesi ölçülmedi.

## Sonraki kontrollü deneme

Şarj edilmiş tablette YOLO ve PP'yi ayrı ayrı aynı sahnede canlı çalıştırıp
maske hızı ve yaşını ölç. Etiketli dış mekân kareleriyle doğruluğu ayrıca
değerlendir. ARCore için destek/izleme/derinlik veri akışını ayrı tanıla.
V3 nesne tespitinin katkısı için aynı karelerde yüzey modeli tek başına ve
yüzey + V3 koşullarında engel kaçırma, yanlış uyarı ve P95 gecikmeyi karşılaştır.
Bu kayıtta V3 çalıştırılmadı; katkısı ölçülmüş değildir.
