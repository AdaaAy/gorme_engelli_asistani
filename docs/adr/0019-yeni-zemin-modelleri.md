# 0019 — Canlı zemin modeli PP Vistas 50 + SANPO 9 + Dikey 10

Tarih: 26 Aralık 2026. Durum: kabul edildi (ekip kararı); tablette kamerayla deneme bekliyor.
ADR 0014'ün model sürümünü değiştirir. Gerekçesi ve sınırları geçerliliğini korur.

## Karar (Adım Lab 0.9.20)

- Canlı model (`PPV`): PP-MobileSeg-Tiny, 50 tur Vistas + 9 tur SANPO + 10 tur dikey görüntü.
- `YOLO`: YOLO26n-sem, 62 tur Vistas + 7 tur SANPO + 10 tur dikey ve yatay görüntü. Yalnız karşılaştırmada.
- SwiftNet, PIDNet 5 ve eski PP 3 karşılaştırmada değişmeden kalır. PIDNet'in yeni eğitimi ayrıca değerlendirilecek.
- `PrototypeSafety` kapısı, "Dur" ve bipler değişmedi. Bunlar zemin modeline değil derinliğe dayanır.

## Gerekçe

ADR 0014'teki 45 fotoğraf ve 85 video karesinin aynı noktaları kullanıldı.

| Ölçüm | Önceki canlı model | Yeni PP | Yeni YOLO |
|---|---:|---:|---:|
| Yola kaldırım dedi | 1 / 100 | 1 / 100 | 6 / 100 |
| Yolu doğru bildi | 87 / 100 | 91 / 100 | 74 / 100 |
| Kaldırımı bildi (asfalt dahil) | 47 / 78 | 67 / 78 | 69 / 78 |
| Asfalt kaldırımı bildi | 13 / 27 | 23 / 27 | 23 / 27 |

## Sınırlar

- Tek semt, tek yağmurlu gün. Model bu noktalarla karşılaştırılarak seçildi; sonuç bağımsız bir sınav değildir.
- Yeni PP 100 yol noktasının 4'üne "kaplamalı patika" dedi (öncekinde 0). Böyle bir yerde yol uyarısı eksik kalabilir.
- Üreticinin SANPO dikey sınavında kaldırım yakalama %82,7'dir, kendi %85 hedefinin altındadır.
- Tablette hız ve doğruluk ölçülmedi. Ağ yapısı ve girdi boyutu öncekiyle aynıdır.
- Vistas ağırlığının kullanım koşulları netleşmedi. Model dosyası ve APK herkese açık dağıtılmaz.

Geri dönüş için önceki PPV ve YOLO dosyaları, adları, tur bilgisi ve özetleri 0.9.19 sürümünden geri alınır.
