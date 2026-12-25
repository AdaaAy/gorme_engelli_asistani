# Dikey görüntüde dört modelin karşılaştırması

**Yolu kaldırım sanma oranına göre ilk aday PIDNet-S 5.** Aynı 5.828.408 yol pikselinde YOLO 7, 615.405 pikseli kaldırım saydı. PIDNet 5 için sayı 364.112 oldu. Aradaki fark 4,31 yüzde puanı. Kaldırım kesinliğinde ve sekiz sınıfın ortalama IoU değerinde SwiftNet 10 önde.

| Model ve tur | Yol → kaldırım ↓ | Kaldırım kesinliği ↑ | mIoU ↑ | Kaldırım yakalama ↑ |
|---|---:|---:|---:|---:|
| YOLO26n-sem 7 | %10,56 | %77,24 | %42,99 | %85,47 |
| YOLO26n-sem 13 | %16,39 | %74,33 | %43,21 | **%91,83** |
| SwiftNet-R18 10 | %10,81 | **%85,63** | **%49,16** | %86,80 |
| PIDNet-S 5 | **%6,25** | %81,50 | %41,96 | %86,87 |

[İki boyutta ölçümler](dikey_dogrulama.csv) · [Karışıklık matrisleri, oturum sayımları ve dosya özetleri](dikey_dogrulama.json) · [Değerlendirme betiği](../../../sanpo_colab/portrait_eval.py)

## Yöntem ve sınırlar

- [Mevcut bölümlerin](../../../sanpo_colab/frames.csv) yalnızca `val` satırları kullanıldı. 23 oturumdan 1.870 SANPO-Real göğüs sol kamera karesi, 113.639.432 geçerli piksel. Eğitim yapılmadı. SANPO resmî test bölümü açılmadı.
- Önceki [0.9 dikey deneyiyle](../../ADIM-09.md) aynı 3:4 kadraj kullanıldı. 512 × 288 görüntü ve etiketten merkezdeki 216 × 288 bölge alındı. Görüntünün her iki yanına 148 piksel RGB (114, 114, 114) dolgu eklendi. Tüm modellerin girişi 512 × 288. Dolgu ve 255 etiketli pikseller puanlanmadı. SwiftNet'in isteğe bağlı 256 × 256 girişi karşılaştırmaya dahil edilmedi.
- Yol → kaldırım oranının paydası tüm gerçek yol pikselleridir. Kesinlik, kaldırım denilen piksellerin doğru olan payıdır. Yakalama, gerçek kaldırımın bulunan payıdır. mIoU sekiz sınıfın IoU değerlerinin aritmetik ortalamasıdır. Sayımlar tüm karelerde toplanır. CSV değerleri 0–1 aralığındadır. JSON'da satırlar gerçek, sütunlar tahmin edilen sınıflardır. `session_counts` sırasıyla yanlış kaldırım sayılan yol ve toplam yol pikselini verir.
- 23 oturumun 18'inde yol var. PIDNet 5'in yol hatası YOLO 7'den 9 oturumda düşük, 8'inde yüksek, 1'inde eşit. En büyük oturum yol piksellerinin %25,36'sını içeriyor. Toplam üstünlük her yürüyüşte tekrarlanmıyor.

## Android maske boyutu kontrolü

[Fit.unpack](../../../core/src/main/kotlin/dev/adim/core/Surfaces.kt) ile aynı piksel merkezleri kullanılarak tahmin ve etiket 192 × 256 boyutunda tekrar karşılaştırıldı. Ölçüm bilgisayarda PyTorch FP32 ile yapıldı. Telefon kamerasının görüş alanı, ONNX çalışma zamanı, ses ve fiziksel engel performansı bu ölçümün dışında.

| Model ve tur | Yol → kaldırım ↓ | Kaldırım kesinliği ↑ | mIoU ↑ |
|---|---:|---:|---:|
| YOLO26n-sem 7 | %10,57 | %77,23 | %42,98 |
| YOLO26n-sem 13 | %16,39 | %74,33 | %43,20 |
| SwiftNet-R18 10 | %10,80 | **%85,64** | **%49,14** |
| PIDNet-S 5 | **%6,24** | %81,52 | %41,94 |

## Danışman onayına sunulacak ince ayar

Öneri, PIDNet-S 5'in ayrı bir kopyasını yalnızca eğitim oturumlarında dikey kırpma, gece benzetimi, gölge ve bulanıklık artırmalarıyla eğitmek. Aynı doğrulama görüntülerinde ana hedef yuvarlanmamış yol → kaldırım oranını %6,2471948 düzeyinin altına indirmek. Kaldırım tahminini azaltarak elde edilen görünür iyileşmeyi ayırt etmek için kesinliği, yakalamayı, mIoU'yu ve oturum bazında farkları birlikte incelemek gerekir.

Danışman onayı bekleniyor. Uygulamaya aktarım yapılmadı. [120 karelik ek derleme](YAYA_120.md) ayrı tutuldu. Resmî test bölümü bütün adaylar sabitlendikten sonra ortak bir son değerlendirme için ayrıldı.

## Tekrar çalıştırma

Proje kökünde SANPO Python ortamıyla `python sanpo_colab/portrait_eval.py` çalıştırılır. Yerel `sanpo_colab/data/val` önbelleği, betikteki dört kayıt ve `.tools/swift` başlangıç dosyaları gerekir. Kullanılan ortam PyTorch 2.11.0+cu128, Ultralytics 8.4.254, NumPy, Pillow, requests ve tqdm içerir. Betik turu, kayıt özetini, sınıf sırasını ve boyutları kontrol eder. Çıktılar `reports/portrait_val.json` ve `reports/portrait_val.csv` içine yazılır.
