# PP-MobileSeg-Tiny · Dikey ve yatay görüntülerle 10 ek tur

**[PP Vistas 50 + SANPO 9 + Dikey · ZIP](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pp-portrait-v1/pp-vistas50-sanpo09-portrait10.zip)** · [Android kurulumu](README.md#android)

**İki hedefi birlikte karşılayan tur çıkmadı.** Dikey görüntüde yolun en fazla %8’ini kaldırım sanan turlar arasında en çok kaldırımı **+10** buldu. Yol hatası %7,47, kaldırım yakalama %82,69 oldu. Yakalama hedefi %85’ti. +10 cihazda denenebilmesi için ayrıca ONNX’e çevrildi. Uygulamadaki model değişmedi.

Tam ONNX grafiği 1.870 dikey doğrulama karesinde %7,47 yol hatası, %82,69 yakalama ve %45,96 mIoU verdi. Tek ve iki parçalı grafiklerin sekiz referans örneğinde PyTorch ile en düşük piksel uyumu %99,9993 oldu. Bu kontrol dönüştürülen dosyaların tutarlılığını ölçer. Cihaz performansı ve saha güvenliği ayrıca değerlendirilmelidir.

ZIP SHA-256 `b806db67e7fbf195e222d05a9e9fb4df868b9357d7a285446d76a7e21d318c2e`

Başlangıç ağırlığı **PP Vistas 50 + SANPO 9**. **+10** satırı bu kayıttan 10 ek tur eğitilen **PP Vistas 50 + SANPO 9 + Dikey** modelini gösterir. [Üç modelin indirme sayfası](README.md).

## Dikeyde kazanç, yatayda sonuç

Başlangıçtan +10’a dikey mIoU **7,23 puan arttı**, yatay mIoU **0,52 puan düştü**. Yatayda yol hatası %5,16’dan %6,44’e yükseldi. Dikeyde en yüksek yakalamayı +8 verdi, ancak %8,82 yol hatasıyla sınırı aştı. En yüksek dikey mIoU ise +9’da görüldü.

| Ek tur | Dikey yol hatası ↓ | Dikey yakalama ↑ | Dikey mIoU ↑ | Yatay yol hatası ↓ | Yatay yakalama ↑ | Yatay mIoU ↑ |
|---|---:|---:|---:|---:|---:|---:|
| Başlangıç | %7,82 | %77,19 | %38,73 | %5,16 | %87,68 | %51,02 |
| +1 | %7,87 | %78,80 | %43,88 | %6,97 | %87,70 | %49,63 |
| +2 | %6,84 | %78,23 | %44,69 | %6,84 | %88,04 | %50,23 |
| +3 | %6,60 | %79,41 | %45,16 | %6,96 | %88,49 | %50,42 |
| +4 | %7,66 | %82,00 | %45,38 | %7,98 | %89,92 | %50,33 |
| +5 | %6,80 | %80,98 | %45,54 | %6,08 | %88,89 | %50,50 |
| +6 | %6,60 | %81,30 | %45,60 | %6,18 | %89,16 | %50,61 |
| +7 | %8,00 | %82,53 | %45,70 | %7,24 | %90,17 | %50,43 |
| +8 | %8,82 | %83,56 | %45,53 | %8,14 | %91,02 | %50,58 |
| +9 | %7,66 | %80,85 | %46,25 | %7,18 | %88,57 | %50,56 |
| +10 | %7,47 | %82,69 | %45,96 | %6,44 | %89,94 | %50,50 |

**Yol hatası** gerçek yol piksellerinin kaldırım sanılan payı. **Yakalama** gerçek kaldırım piksellerinin bulunan payı. **mIoU** sekiz sınıfın ortalama IoU değeri. Karar, yuvarlamadan önceki dikey oranlarla verildi.

[10 ek turun CSV verisi](dikey-yatay.csv) ayrıca kaldırım kesinliğini ve 192 × 256 Android ızgarası sonuçlarını içeriyor. Oranlar 0–1 aralığında. Yukarıdaki dikey sütunlar 216 × 288 kadrajı gösteriyor. [Üç modelin karşılaştırması](README.md) Android ızgarasını kullandığı için oranlar küçük farklar gösterebilir.

## Deney nasıl yapıldı?

- Her turda 7.114 SANPO-Real eğitim karesinin yarısı yatay kaldı. Diğer 3.557 karenin 512 × 288 girişinde yalnızca `148 ≤ x < 364` aralığı korundu. Yanlar RGB (114, 114, 114) ile dolduruldu. Bu alanların etiketi 255 olduğundan kayba katılmadı. İki kadrajın kaybı eşit ağırlıkla toplandı.
- AdamW ile ilk beş turda gövde ve sınıflandırıcı öğrenme hızları sırasıyla 0,00001 ve 0,00005 idi. +6’da optimizasyon durumu korunarak hızlar yarıya indirildi. Yol hatası sınırı içinde en iyi yakalama üç tur iyileşmezse duracak şekilde ayarlandı. Deney +10 sınırına ulaştı.
- Aynı 23 doğrulama oturumundan 1.870 kare yatay ve [dikey](../../../sanpo_colab/portrait_eval.py) olarak değerlendirildi. Dikey sonuçlar merkez kırpma simülasyonuna ait. Fiziksel telefonla saha testi yapılmadı.

## Tekrar çalıştırma

[Eğitim betiği](../../../sanpo_colab/pp_portrait.py) projenin CUDA destekli SANPO ortamını, yerel `sanpo_colab/data/train` ve `data/val` önbelleklerini ve `reports/vistas_sanpo/pp50_s12/epoch_09.pt` kaydını gerektirir. Veri ve ağırlıklar Git’te yoktur. Başlangıç dosyasının SHA-256 özeti `13d3d7adb9fbaaa9453b297a203caa9abc4fc12562718d87a6b29fe58af43fb6`.

Proje kökünde ilk komut +5’e kadar çalışır. İkinci komut +5 kaydından devam eder. Sonuçlar `reports/pp_portrait/` altında sırasıyla `v50_s09` ve `v50_s09_to10` klasörlerine yazılır. Betik mevcut klasörlerin üzerine yazmaz.

```sh
python sanpo_colab/pp_portrait.py
python sanpo_colab/pp_portrait.py --continue-from-five
```
