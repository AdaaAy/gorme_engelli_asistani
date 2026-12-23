# SANPO YOLO Kaggle doğrulama incelemesi

Kaynak: kullanıcının sanpo-val-review.zip dosyası. ZIP CRC kontrolü geçti; SHA-256: a839344a622d572941413b1a626e8b5deee0a5402b21646bef495c45e6770185

263 val görseli: COCO 151, ROD 60, WOTR 36, SANPO 16. Her kaynaktan dosya adına göre ilk iki görüntü, toplam 8 örnek gözle incelendi. Yerelde eğitim/çıkarım tekrarlanmadı; test seti kullanılmadı.

| Sınıf | Nesne | Precision % | Recall % | AP50 % | AP50–95 % |
|---|---:|---:|---:|---:|---:|
| person | 408 | 71.35 | 56.62 | 61.70 | 37.30 |
| traffic light | 98 | 55.45 | 29.59 | 32.78 | 14.41 |
| pole | 122 | 43.20 | 29.93 | 27.33 | 11.70 |
| tree | 100 | 60.14 | 28.00 | 32.93 | 14.06 |
| crosswalk | 27 | 81.51 | 49.01 | 65.40 | 49.60 |
| stairs | 21 | 77.32 | 76.19 | 82.33 | 45.43 |

CSV metrics koşusuna aittir; P/R özet çalışma noktası sabit 0,25 eşikli görsel incelemeyle aynı değildir.

## Sabit 0,25 eşikli matris

| Sınıf | Doğru | Yanlış sınıf | Tespitle eşleşmeyen |
|---|---:|---:|---:|
| person | 245 | 1 | 162 |
| traffic light | 32 | 1 | 65 |
| pole | 40 | 2 | 80 |
| tree | 29 | 4 | 67 |
| crosswalk | 13 | 0 | 14 |
| stairs | 16 | 0 | 5 |

Sayılar inspection/confusion_matrix.png üzerinden okundu. Kutuların örtüşmemesi ve eksik etiketler de eşleşmeleri etkiler. Bunlar false-safe rate değildir.

## Gözlemler ve sonraki iş

- WOTR wotr_30004256.jpg örneğinde ince direkler/ağaçlar eşleşmemiş; wotr_30000443.jpg örneğinde uzaktaki kişiler ve direk kaçırılmış.
- COCO coco_000000007816.jpg örneğinde küçük/örtülü kişiler kaçırılmış; coco_000000001268.jpg örneğinde kişiler eşleşmiş.
- İncelenen iki SANPO karesinde ağaç/kişi kaçırmaları ve sol üstte geniş alanı kaplayan pole etiketi var. Maske sınıfı/instance kimliği ve ayrık bölgelerin tek kutuya birleştirilmesi kaynak maskeyle denetlenmeli; kesin etiket hatası hükmü verilmedi.
- İncelenen iki ROD görselinde altı hedef sınıf için etiket/tespit yok. Rögar/korkuluk bu altı sınıflı modelin hedefi değildir.
- Merdiven sonucu yalnız 21 nesneye dayanır. Saha başarısı veya Android güvenliği çıkarılamaz.

Sonraki adım: mevcut best.pt referansını koru; train_sanpo_pilot.py maske→kutu dönüşümünü seçili SANPO kaynak maskeleriyle denetle. İnce/küçük nesnelerin eğitim verisini güçlendir; kaynak split ve oturum ayrımlarını koru. Veri denetimi sonrası kontrollü eğitim karşılaştırması yap. Son test kapalı kalsın; cihazda false-safe/P95 ölçümü bekliyor.

Seçili ham görseller: benchmark/results/raw/sanpo-val-review/ (Git dışında). Kaynak maske denetimi henüz yapılmadı.
