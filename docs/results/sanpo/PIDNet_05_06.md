# PIDNet-S · 5. ve 6. tur karşılaştırması

[Karşılaştırma defteri](../../../sanpo_colab/SANPO_Karsilastirma_05_06.ipynb)

SANPO-Real göğüs sol kamera, 512 × 288, sekiz sınıf. Doğrulamada 23 oturumdan 1.870 kare, streste dört ayrı oturumdan 419 kare var. Resmî test bu karşılaştırmaya dahil edilmedi. Bu değerlendirme Colab çıktılarının ve Drive'daki piksel sayımlarının incelemesine dayanıyor.

| Ölçü (%) | Doğrulama 5 | Doğrulama 6 | Stres 5 | Stres 6 |
|---|---:|---:|---:|---:|
| mIoU | 54,08 | 57,07 | 26,17 | 27,61 |
| Yol → kaldırım | 5,45 | 9,23 | 5,09 | 9,19 |
| Alt orta yol → kaldırım | 7,07 | 13,01 | 5,79 | 9,96 |
| Yol → yaya geçidi | 4,37 | 8,86 | 50,80 | 52,77 |
| Kaldırım yakalama | 89,76 | 90,41 | 90,65 | 96,87 |
| Kaldırım kesinliği | 91,84 | 90,64 | 4,86 | 4,00 |
| Kaldırım IoU | 83,13 | 82,69 | 4,84 | 3,99 |
| Merdiven → kaldırım | 0,81 | 0,91 | 3,48 | 7,10 |
| Yaya geçidi → kaldırım | 0,87 | 1,12 | 32,91 | 34,26 |

Matrislerde satır gerçek sınıf, sütun tahmindir. Yakalama için doğru kaldırım pikseli sayısı gerçek kaldırım toplamına, kesinlik için aynı sayı kaldırım tahminlerinin toplamına bölündü. Alt orta alan görüntünün alt yarısındaki orta yarı genişliktir. Oranlar piksel bazındadır.

Streste 77.941 gerçek kaldırım pikselinin tamamı tek oturumda. 5. tur 1.452.468 kaldırım tahmininin 70.651'inde, 6. tur 1.889.786 tahminin 75.502'sinde doğru. Kaplamalı patika, geçit ve merdivenlerden çok sayıda yanlış pozitif geliyor. İki oturumda yol var ve 3.783.919 yol pikselinin 3.766.561'i tek oturumda. Bu dağılım genelleme iddiasını sınırlar.

5. tur kritik karışmalar, 6. tur genel mIoU için karşılaştırma referansıdır. Hiçbiri bağımsız geçiş kararı için onaylanmadı. PP-MobileSeg-Tiny aynı bölüm, etiket ve ölçülerle değerlendirilmeli. Nihai test öncesi yol ve geçit etiketleriyle tahminler özellikle kapalı geçişlerde gözden geçirilmeli.
