# Adım · SANPO teknik kontrolü

Dört farklı eğitim oturumundan göğüs kamerası, sol görüntü, elle etiketli ilk kare. Her kare yol ve kaldırım içeriyor. Bu seçki bağımsız test sonucu değildir.
Windows üzerinde FP32 çıkarım. Performans veya Android hızı ölçülmedi. Kayıt ve maske eşleşmeleri clip.csv içinde.
Yol 1 ve kaldırım 3 ortak sınıflar. Etiketsiz alan 0 hariç diğer sınıflar kaldırım IoU hesabında diğer olarak sayıldı.

| Kare | Model | Yolu kaldırım sayma | Kaldırım yakalama | Paddle eşleşmesi |
|---|---|---:|---:|---:|
| 1 | PP | %0.14 | %65.57 | %99.9992 |
| 1 | PID | %0.69 | %40.68 | — |
| 1 | YOLO | %0.61 | %73.39 | — |
| 2 | PP | %2.96 | %0.00 | %99.9996 |
| 2 | PID | %0.00 | %0.00 | — |
| 2 | YOLO | %1.18 | %1.12 | — |
| 3 | PP | %0.33 | %43.82 | %99.9989 |
| 3 | PID | %14.94 | %2.85 | — |
| 3 | YOLO | %7.59 | %2.77 | — |
| 4 | PP | %0.20 | %93.39 | %100.0000 |
| 4 | PID | %0.56 | %53.55 | — |
| 4 | YOLO | %0.74 | %59.35 | — |

Ortak kare sayısı 4 / 4.
Alt orta bölgede en çok uyuşmazlık görülen kareler 0002 (%100.0), 0003 (%99.5), 0004 (%9.3), 0001 (%0.0).
Uyuşmazlık yalnız inceleme önceliğini gösterir. Çoğunluk tahmini doğru etiket kabul edilmedi.
Elle etiketlenmiş kare sayısı 4.

| Alan | Model | Yol → kaldırım | Kaldırım yakalama | Kaldırım IoU |
|---|---|---:|---:|---:|
| Tam | PID | %2.61 | %14.95 | %13.61 |
| Tam | YOLO | %1.69 | %17.13 | %15.01 |
| Tam | PP | %0.27 | %54.92 | %23.47 |
| Alt orta | PID | %0.00 | %3.45 | %3.42 |
| Alt orta | YOLO | %0.00 | %4.15 | %4.12 |
| Alt orta | PP | %0.42 | %38.45 | %19.11 |

Yerel galeri · `reports/sanpo/masks/gallery.html`
