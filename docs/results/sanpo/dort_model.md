# SANPO · Dört modelin sonuçları

Drive'daki `SANPO_sonuclar/hizli_v1` klasöründe bulunan `dogrulama_karsilastirma.csv` ve `stres_karsilastirma.csv` dosyalarından hesaplandı. 1.870 doğrulama karesi ve 419 stres karesi ayrı değerlendirildi. Her satırdaki hata, taşıt yolu piksellerinin kaldırım olarak etiketlenen yüzdesidir. Tüm değerler yüzde cinsindendir.

| Model ve tur | Doğrulama mIoU ↑ | Yol hatası ↓ | Stres mIoU ↑ | Streste yol hatası ↓ | Streste kaldırım kesinliği ↑ |
|---|---:|---:|---:|---:|---:|
| SwiftNet-R18 10 | 57,93 | 4,81 | 27,84 | 6,31 | 3,60 |
| SwiftNet-R18 9 | 57,28 | 4,68 | 27,43 | 7,63 | 2,70 |
| PIDNet-S 5 | 54,08 | 5,45 | 26,17 | 5,09 | 4,86 |
| PIDNet-S 6 | 57,07 | 9,23 | 27,61 | 9,19 | 4,00 |
| YOLO26n-sem 7 | 53,27 | 5,95 | 25,48 | 10,38 | 3,06 |
| YOLO26n-sem 10 | 54,01 | 8,77 | 26,34 | 12,07 | 2,66 |
| PP-MobileSeg 3 | 49,73 | 10,59 | 25,45 | 9,44 | 2,15 |
| PP-MobileSeg 10 | 50,52 | 13,19 | 26,03 | 12,32 | 1,78 |

SwiftNet-R18 10. tur iki grupta da en yüksek mIoU değerine ulaştı. Doğrulamada 9. turun yol hatası daha düşük. Stres grubunda tam karede PIDNet 5 önde. Alt orta bölgede SwiftNet 10 ve PIDNet 5 sırasıyla %5,75 ve %5,79 ile birbirine çok yakın.

SwiftNet-R18 klasöründeki `stres_10_matris.csv` dosyasına göre 77.941 gerçek kaldırım pikselinden 72.594'ü bulundu (%93,14). Kaldırım tahmini yapılan 2.019.182 pikselin yalnız %3,60'ı doğru. 1.946.588 yanlış kaldırım tahmininin 1.295.491'i (%66,55) kaplamalı patika, 238.860'ı taşıt yolu. Gerçek yol piksellerinin %49,15'i yaya geçidi olarak sınıflandırıldı.

[Oturum dağılımı](PIDNet_05_06.md) dengesiz. Dört stres oturumundan yalnız birinde kaldırım etiketi var. Yol piksellerinin %99'dan fazlası tek oturumda. Bu değerleri sahadaki güvenilirlik oranı olarak kullanma. Oturumlara göre hataları ve yeni rotaları incele. Resmî test ve Android cihaz ölçümleri bu karşılaştırmaya dahil edilmedi.
