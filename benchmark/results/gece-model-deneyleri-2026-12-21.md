# Gece model geliştirme ve değerlendirme — 21 Aralık 2026

## Sonuç özeti

- 14 yeni eğitim ve önceki 2 pilotun karşılaştırmaları tamamlandı. Seçim sabit ortak val üzerinde yapıldı.
- YOLO26n expanded-freeze bağımsız COCO testinde 368/837 hedef yakaladı (kaynak 353/837). Yanlış pozitifler 92 -> 167. Kutu mAP50-95 %32.13 -> %30.38.
- YOLOE yoloe-pe-expanded bağımsız testte 109/241 hedef yakaladı ve kaynakla aynı sonucu verdi. Maske mAP50-95 %23.50 -> %23.54.
- İki seçili ONNX adayının ve iki eski pilot ONNX'inin her biri 10 gerçek görüntü ile PT/ONNX tutarlılık kontrolünden geçti.
- 800/300/150 COCO kutu ve 476/187/77 maske görüntüsü denetlendi. 162,369,627 bayt yeni veri indirildi (5 GB sınırı içinde).
- 15 özel engel sınıfı, semantik zemin maskeleri, kalibre mesafe ve ESHOT etiketli fotoğrafları eksik. Gerçek cihaz güvenlik ölçümleri bekliyor.

Çalışma alanı: `bitirme_ml_gece`, dal: `codex/ml-data-audit`. Seed 42. COCO bağımsız test hazırlığı seed 2026 ve ek val seed 2027.

## Ortam ve protokol

- Python 3.12.10, PyTorch 2.11.0+cu128, torchvision 0.26.0+cu128, Ultralytics 8.4.189, ONNX 1.24.0, ONNX Runtime 1.32.0.
- RTX 3050 Laptop (4096 MiB), NVIDIA sürücü 610.91, CUDA 12.8 PyTorch derlemesi. Başlangıçta 77.49 GiB boş disk. `pip check` temiz.
- Ayrı aday klasörleri, AMP kapalı, tek GPU, worker=0, 320 px doğrulama, batch 2 (tespit) / 1 (instance segmentation). Tam ayar ve kaynak SHA-256 her deney manifestinde; ham dosyalar Git dışında.
- 50 COCO val görüntüsü (nesne), 30 filtrelenmiş aynı kaynak val görüntüsü (maske). Eski pilot süreleri son CSV epoch zamanını, yeni süreler eğitim ve son doğrulama duvar süresini gösterir. Sabit eşik hedef recall: 17 COCO hedef sınıf, confidence 0.25 ve sınıf bazlı IoU >= 0.5 eşlemesi; örnek bulunmayan sınıflar ortalamada varsayılmaz. Bu nesne recall metriği, uyarı kaçırma veya false-safe rate ölçümü değildir.

## Eğitim ve karşılaştırma

| Model/deney | Epoch | Süre (s) | Kutu P | Kutu R | mAP50 | mAP50-95 B | mAP50-95 M | Hedef recall sabit eşik | Kaçan hedef nesne |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| YOLO26n kaynak | — | — | %74.75 | %40.79 | %52.69 | %38.48 | — | %42.07 | 95 |
| YOLO26n ilk pilot | 20 | 391.4 | %74.17 | %35.25 | %46.95 | %33.80 | — | %37.80 | 102 |
| YOLOE kaynak | — | — | %67.57 | %41.87 | %50.38 | %38.48 | %34.87 | %42.11 | 33 |
| YOLOE ilk pilot | 10 | 225.9 | %43.88 | %37.60 | %41.80 | %28.41 | %26.06 | %21.05 | 45 |
| augmentation | 9 | 124.0 | %49.78 | %42.22 | %49.10 | %34.76 | — | %38.41 | 101 |
| control | 20 | 284.6 | %70.91 | %28.19 | %34.63 | %21.92 | — | %29.27 | 116 |
| expanded-freeze | 14 | 629.9 | %60.50 | %48.21 | %51.02 | %37.55 | — | %40.24 | 98 |
| expanded-head-only | 6 | 164.3 | %74.71 | %40.80 | %52.78 | %38.58 | — | %42.07 | 95 |
| expanded-low-lr | 9 | 406.9 | %49.80 | %44.74 | %43.85 | %30.81 | — | %39.02 | 100 |
| freeze | 15 | 176.1 | %53.34 | %44.82 | %50.10 | %35.47 | — | %42.07 | 95 |
| imbalance | 20 | 261.2 | %52.25 | %46.31 | %52.13 | %36.76 | — | %39.63 | 99 |
| low-lr | 12 | 169.3 | %56.67 | %22.83 | %27.86 | %17.67 | — | %19.51 | 132 |
| low-lr-stable | 20 | 276.7 | %43.52 | %48.42 | %47.70 | %34.08 | — | %39.02 | 100 |
| resolution | 6 | 88.3 | %49.28 | %46.58 | %47.03 | %33.02 | — | %34.76 | 107 |
| yoloe-expanded-low-lr | 10 | 633.3 | %50.44 | %32.78 | %39.98 | %28.96 | %25.22 | %15.79 | 48 |
| yoloe-low-lr | 6 | 136.9 | %47.28 | %36.30 | %41.04 | %28.06 | %26.11 | %21.05 | 45 |
| yoloe-pe-expanded | 9 | 296.7 | %67.64 | %41.88 | %50.32 | %38.43 | %34.85 | %42.11 | 33 |
| yoloe-pe | 6 | 75.6 | %67.56 | %41.88 | %50.33 | %38.43 | %34.85 | %42.11 | 33 |

### YOLOE maske metrikleri

| Deney | Maske precision | Maske recall | Maske mAP50 | Maske mAP50-95 |
|---|---:|---:|---:|---:|
| original-yoloe | %83.25 | %36.66 | %51.12 | %34.87 |
| pilot-yoloe | %47.42 | %34.99 | %39.96 | %26.06 |
| yoloe-expanded-low-lr-val320 | %49.83 | %31.58 | %38.77 | %25.22 |
| yoloe-low-lr-val320 | %47.90 | %34.59 | %40.96 | %26.11 |
| yoloe-pe-expanded-val320 | %82.99 | %36.90 | %51.10 | %34.85 |
| yoloe-pe-val320 | %83.20 | %36.72 | %51.10 | %34.85 |

### Giriş çözünürlüğü incelemesi

416 px gerçek çıkarımda orijinal YOLO26n hedef recall %46.34, 416 px eğitilmiş aday %39.02. 320 px orijinal sonuç %42.07. 416 px kaynak modeli daha yüksek recall verdi. Cihaz gecikmesi ve enerji etkisi ayrıca doğrulanmalı. Aday seçimi ortak 320 px koşulunda yapılır.

## Deney parametreleri ve checkpoint'ler

| Deney | Durum | LR | Bias warmup LR | Freeze | Mosaic | Sınıf ağırlığı | Giriş / batch | Patience | Aday |
|---|---|---:|---:|---:|---:|---:|---|---:|---|
| augmentation | complete | 0.000119 | 0.0 | — | 0.0 | 0.0 | 320 / 2 | 5 | `ml/night-runs/controlled/augmentation/weights/best.pt` |
| control | complete | 0.000119 | 0.1 | — | 1.0 | 0.0 | 320 / 2 | 5 | `ml/night-runs/controlled/control/weights/best.pt` |
| expanded-freeze | complete | 3e-05 | 0.0 | 10 | 1.0 | 0.0 | 320 / 2 | 5 | `ml/night-runs/controlled/expanded-freeze/weights/best.pt` |
| expanded-head-only | complete | 3e-05 | 0.0 | yalnız projeksiyon | 1.0 | 0.0 | 320 / 2 | 5 | `ml/night-runs/controlled/expanded-head-only/weights/best.pt` |
| expanded-low-lr | complete | 3e-05 | 0.0 | — | 1.0 | 0.0 | 320 / 2 | 5 | `ml/night-runs/controlled/expanded-low-lr/weights/best.pt` |
| freeze | complete | 0.000119 | 0.0 | 10 | 1.0 | 0.0 | 320 / 2 | 5 | `ml/night-runs/controlled/freeze/weights/best.pt` |
| imbalance | complete | 0.000119 | 0.0 | — | 1.0 | 0.5 | 320 / 2 | 5 | `ml/night-runs/controlled/imbalance/weights/best.pt` |
| low-lr | complete | 3e-05 | 0.1 | — | 1.0 | 0.0 | 320 / 2 | 5 | `ml/night-runs/controlled/low-lr/weights/best.pt` |
| low-lr-stable | complete | 3e-05 | 0.0 | — | 1.0 | 0.0 | 320 / 2 | 5 | `ml/night-runs/controlled/low-lr-stable/weights/best.pt` |
| resolution | complete | 0.000119 | 0.0 | — | 1.0 | 0.0 | 416 / 2 | 5 | `ml/night-runs/controlled/resolution/weights/best.pt` |
| yoloe-expanded-low-lr | complete | 3e-05 | 0.0 | — | 1.0 | 0.0 | 320 / 1 | 5 | `ml/night-runs/controlled/yoloe-expanded-low-lr/weights/best.pt` |
| yoloe-low-lr | complete | 3e-05 | 0.0 | — | 1.0 | 0.0 | 320 / 1 | 5 | `ml/night-runs/controlled/yoloe-low-lr/weights/best.pt` |
| yoloe-pe-expanded | complete | 3e-05 | 0.0 | yalnız projeksiyon | 1.0 | 0.0 | 320 / 1 | 5 | `ml/night-runs/controlled/yoloe-pe-expanded/weights/best.pt` |
| yoloe-pe | complete | 3e-05 | 0.0 | yalnız projeksiyon | 1.0 | 0.0 | 320 / 1 | 5 | `ml/night-runs/controlled/yoloe-pe/weights/best.pt` |

yoloe-pe post-training doğrulama hatası: TypeError("BaseValidator.get_model() got an unexpected keyword argument 'load_vp'"). Mevcut checkpoint ile kurtarılan doğrulama süresi 11.00 s. Eğitim tekrarlanmadı. İlk hata logu ve manifest korundu.

Kaynak/pilot dosyaları: `ml/night-runs/yolo26n.pt`, `yoloe-26n-seg.pt`, `yolo26n-coco-pilot/weights/best.pt`, `yoloe-coco-seg-pilot/weights/best.pt`. Her adayın `results.csv`, `args.yaml`, `last.pt` ve dönem checkpoint'leri korunur.

### Performans düşüşü incelemesi

Küçük ve dengesiz COCO örneklemi, 320 çözünürlük, küçük batch ve varsayılan mosaic olası etkenler. Kurulu trainer.py build_optimizer fonksiyonu optimizer=auto durumunda warmup_bias_lr=0.0 ayarlıyor. Açık AdamW kontrol ve low-lr deneyleri varsayılan 0.1 başlangıç bias LR ile çalıştı. Low-lr ilk epoch lr/pg2 0.0670099 iken eski pilot 0.00003927 idi. Bu nedenle low-lr-stable deneyinde yalnız warmup_bias_lr=0.0 değiştirildi. Diğer kontrollü deneyler başlangıç pilotuyla uyumlu bias warmup kullanır. İlk pilotların düşüşünü bu tek mekanizmaya bağlamak mümkün değildir.

## Veri denetimi

| Veri | train | val | test | Hatalı etiket/görüntü | Tam tekrar grubu | Bölme çakışması |
|---|---:|---:|---:|---:|---:|---:|
| coco | 200 | 50 | — | 0 | 0 | 0 |
| seg | 124 | 30 | — | 0 | 0 | 0 |
| heldout | 200 | 50 | 150 | 0 | 0 | 0 |
| combined | 800 | 50 | 150 | 0 | 0 | 0 |
| seg-expanded | 476 | 30 | 77 | 0 | 0 | 0 |
| supplemental | 800 | 300 | 150 | 0 | 0 | 0 |
| supplemental-seg | 476 | 187 | 77 | 0 | 0 | 0 |

- coco-target-expansion: 98,303,090 yeni indirme baytı; 0 başarısız kaynak isteği. Orijinal COCO kaynak ve lisans bağlantıları manifestte.

- coco-heldout: 23,692,582 yeni indirme baytı; 0 başarısız kaynak isteği. Orijinal COCO kaynak ve lisans bağlantıları manifestte.

- coco-validation-expanded: 40,373,955 yeni indirme baytı; 0 başarısız kaynak isteği. Orijinal COCO kaynak ve lisans bağlantıları manifestte.

### 32 hedef sınıf için kapsama

İhtiyaç hesabı örnek kapsamını planlamak üzere sınıf başına en az 100 eğitim görüntüsü ve en az 30 doğrulama görüntüsü varsayar. Bu, saha başarımı garantisi veya ekipçe onaylanmış son eşik değildir.

| Sınıf | COCO train görüntü/nesne | COCO val görüntü/nesne | 100 train görüntüsüne eksik | 30 val görüntüsüne eksik |
|---|---:|---:|---:|---:|
| person | 412/1535 | 142/487 | 0 | 0 |
| bicycle | 62/109 | 27/37 | 38 | 3 |
| car | 172/565 | 64/244 | 0 | 0 |
| motorcycle | 55/107 | 26/42 | 45 | 4 |
| bus | 73/107 | 29/39 | 27 | 1 |
| truck | 82/109 | 26/40 | 18 | 4 |
| traffic light | 45/135 | 17/63 | 55 | 13 |
| fire hydrant | 101/107 | 30/32 | 0 | 0 |
| stop sign | 81/107 | 28/32 | 19 | 2 |
| bird | 39/106 | 21/37 | 61 | 9 |
| cat | 93/106 | 34/37 | 7 | 0 |
| dog | 82/106 | 31/37 | 18 | 0 |
| suitcase | 44/107 | 10/38 | 56 | 20 |
| chair | 84/200 | 35/98 | 16 | 0 |
| couch | 80/107 | 30/38 | 20 | 0 |
| potted plant | 56/112 | 20/37 | 44 | 10 |
| cell phone | 86/106 | 30/38 | 14 | 0 |
| Direk | 0/0 | 0/0 | 100 | 30 |
| Yol babası | 0/0 | 0/0 | 100 | 30 |
| Çöp kutusu | 0/0 | 0/0 | 100 | 30 |
| Bariyer | 0/0 | 0/0 | 100 | 30 |
| Trafik konisi | 0/0 | 0/0 | 100 | 30 |
| Elektrikli scooter | 0/0 | 0/0 | 100 | 30 |
| Merdiven | 0/0 | 0/0 | 100 | 30 |
| Kaldırım kenarı | 0/0 | 0/0 | 100 | 30 |
| Çukur | 0/0 | 0/0 | 100 | 30 |
| Açık rögar | 0/0 | 0/0 | 100 | 30 |
| Ağaç | 0/0 | 0/0 | 100 | 30 |
| Kapı | 0/0 | 0/0 | 100 | 30 |
| Durak tabelası | 0/0 | 0/0 | 100 | 30 |
| Durak kabini | 0/0 | 0/0 | 100 | 30 |
| Yaya geçidi | 0/0 | 0/0 | 100 | 30 |

15 özel sınıf için kaynak doğrulanmış etiket yok. Durak tabelası ve kabini ayrı. COCO olmayan nesneler arka plan olarak uydurulmaz. Veri olmadan 32 sınıflı fine-tuning başlatılmadı.
COCO etiketleri CC BY 4.0; fotoğraf hakları görüntüye göre değişir. Kaynak lisans kimlikleri manifestlerde. Yakın tekrar adayları 64-bit dHash Hamming <=3 eşiğiyle işaretlenir; kesin kopya kararı insan incelemesi gerektirir.

Kaynak etiket SHA-256 değerleri, görüntü kimlikleri ve kayıtlı lisans kimlikleri provenance-audit.json ile denetlendi. Tüm manifest kümeleri eşleşti. Orijinal seg pilotu kaynak COCO manifestinin alt kümesidir.
Birleşik veri kümesinde yakın tekrar adayı sayısı: 0
12 örnek kutu/maske görseli yerel kontakt sayfasında gözden geçirildi. COCO oyuncak bisiklet ve saha dışı sahneler de içerir. Kapsamlı insan etiket turu bekliyor.

## Ortak genişletilmiş doğrulama sonuçları

| Model | Görüntü | Hedef nesne | Kaçırma | Hedef recall | Hedef makro recall | Kutu mAP50-95 | Maske mAP50-95 |
|---|---:|---:|---:|---:|---:|---:|---:|
| augmentation | 300 | 1376 | 842 | %38.81 | %36.26 | %29.53 | — |
| control | 300 | 1376 | 1016 | %26.16 | %21.70 | %18.17 | — |
| expanded-freeze | 300 | 1376 | 777 | %43.53 | %42.09 | %31.92 | — |
| expanded-head-only | 300 | 1376 | 794 | %42.30 | %42.48 | %34.22 | — |
| expanded-low-lr | 300 | 1376 | 876 | %36.34 | %32.45 | %28.66 | — |
| freeze | 300 | 1376 | 792 | %42.44 | %38.60 | %30.71 | — |
| imbalance | 300 | 1376 | 810 | %41.13 | %39.71 | %29.68 | — |
| low-lr-stable | 300 | 1376 | 832 | %39.53 | %37.04 | %29.97 | — |
| low-lr | 300 | 1376 | 1090 | %20.78 | %16.81 | %15.90 | — |
| original-yolo26n | 300 | 1376 | 796 | %42.15 | %42.26 | %34.18 | — |
| original-yoloe | 187 | 626 | 379 | %39.46 | %41.90 | %31.84 | %25.06 |
| pilot-yolo26n | 300 | 1376 | 838 | %39.10 | %37.67 | %29.85 | — |
| pilot-yoloe | 187 | 626 | 530 | %15.34 | %13.72 | %16.22 | %13.57 |
| resolution | 300 | 1376 | 884 | %35.76 | %33.87 | %32.31 | — |
| yoloe-expanded-low-lr | 187 | 626 | 539 | %13.90 | %13.47 | %16.98 | %13.97 |
| yoloe-low-lr | 187 | 626 | 530 | %15.34 | %14.05 | %16.36 | %13.85 |
| yoloe-pe-expanded | 187 | 626 | 378 | %39.62 | %41.93 | %31.84 | %25.10 |
| yoloe-pe | 187 | 626 | 379 | %39.46 | %41.90 | %31.82 | %25.08 |

## Doğrulama setiyle dondurulan aday seçimi

İlk 50/30 görüntü korunarak 300 kutu ve 187 maske görüntülü ortak ek doğrulama seti oluşturuldu. Tüm adaylar aynı genişletilmiş val kümesinde ölçüldü. Eski küçük val sonuçları deney kontrolü olarak yukarıda yer alır.
Seçim yalnız doğrulama üzerindeki sabit eşik hedef recall (öncelik), eşitlikte hedef sınıflarının makro recall değerine dayanır.

| Görev | Aday | Kaynak recall / kaçan | Aday recall / kaçan | Kaynak / aday makro recall |
|---|---|---|---|---|
| detect | expanded-freeze | %42.15 / 796 | %43.53 / 777 | %42.26 / %42.09 |
| segment | yoloe-pe-expanded | %39.46 / 379 | %39.62 / 378 | %41.90 / %41.93 |

### detect: 17 COCO hedef sınıfı (val)

| Sınıf | Gerçek nesne sayısı | Kaynak FN | Aday FN | Kaynak R | Aday R |
|---|---:|---:|---:|---:|---:|
| person | 487 | 253 | 241 | %48.05 | %50.51 |
| bicycle | 37 | 21 | 21 | %43.24 | %43.24 |
| car | 244 | 160 | 149 | %34.43 | %38.93 |
| motorcycle | 42 | 21 | 20 | %50.00 | %52.38 |
| bus | 39 | 17 | 19 | %56.41 | %51.28 |
| truck | 40 | 31 | 33 | %22.50 | %17.50 |
| traffic light | 63 | 45 | 47 | %28.57 | %25.40 |
| fire hydrant | 32 | 13 | 13 | %59.38 | %59.38 |
| stop sign | 32 | 16 | 12 | %50.00 | %62.50 |
| bird | 37 | 20 | 23 | %45.95 | %37.84 |
| cat | 37 | 14 | 15 | %62.16 | %59.46 |
| dog | 37 | 17 | 17 | %54.05 | %54.05 |
| suitcase | 38 | 25 | 24 | %34.21 | %36.84 |
| chair | 98 | 67 | 65 | %31.63 | %33.67 |
| couch | 38 | 21 | 21 | %44.74 | %44.74 |
| potted plant | 37 | 30 | 31 | %18.92 | %16.22 |
| cell phone | 38 | 25 | 26 | %34.21 | %31.58 |

### segment: 17 COCO hedef sınıfı (val)

| Sınıf | Gerçek nesne sayısı | Kaynak FN | Aday FN | Kaynak R | Aday R |
|---|---:|---:|---:|---:|---:|
| person | 196 | 111 | 110 | %43.37 | %43.88 |
| bicycle | 13 | 6 | 6 | %53.85 | %53.85 |
| car | 111 | 76 | 76 | %31.53 | %31.53 |
| motorcycle | 14 | 3 | 3 | %78.57 | %78.57 |
| bus | 21 | 9 | 9 | %57.14 | %57.14 |
| truck | 19 | 13 | 13 | %31.58 | %31.58 |
| traffic light | 24 | 17 | 17 | %29.17 | %29.17 |
| fire hydrant | 20 | 6 | 6 | %70.00 | %70.00 |
| stop sign | 18 | 7 | 7 | %61.11 | %61.11 |
| bird | 34 | 27 | 27 | %20.59 | %20.59 |
| cat | 28 | 14 | 14 | %50.00 | %50.00 |
| dog | 26 | 15 | 15 | %42.31 | %42.31 |
| suitcase | 31 | 29 | 29 | %6.45 | %6.45 |
| chair | 21 | 10 | 10 | %52.38 | %52.38 |
| couch | 16 | 8 | 8 | %50.00 | %50.00 |
| potted plant | 20 | 16 | 16 | %20.00 | %20.00 |
| cell phone | 14 | 12 | 12 | %14.29 | %14.29 |

### Bağımsız COCO test sonuçları

| Model | Test görüntüsü | Kutu P | Kutu R | Kutu mAP50-95 | Maske R | Maske mAP50-95 | Sabit hedef recall | Kaçan nesne |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| detect original | 150 | %57.82 | %39.62 | %32.13 | — | — | %42.17 | 484 |
| detect selected | 150 | %54.19 | %40.86 | %30.38 | — | — | %43.97 | 469 |
| segment original | 77 | %45.15 | %39.56 | %30.72 | %38.22 | %23.50 | %45.23 | 132 |
| segment selected | 77 | %45.01 | %39.58 | %30.76 | %38.23 | %23.54 | %45.23 | 132 |

Test verileri seçim tamamlandıktan sonra bir kez değerlendirildi. Test sonucu ile aday değiştirilmez.

## Export doğrulamaları

| Model | Girdi | Çıktı | ONNX boyut (bayt) | SHA-256 | Örnek / sonuç |
|---|---|---|---:|---|---|
| export-pilot-yolo26n | [1, 3, 320, 320] | [[1, 84, 2100]] | 9758254 | `082b51397c17e6ea86da742d1da9b0dc9148272f91f4d588017e4a2d9bf7d1b0` | 10 / geçti |
| export-pilot-yoloe | [1, 3, 320, 320] | [[1, 116, 2100], [1, 32, 80, 80]] | 11026152 | `d8c0fc59f17d9763305c1029903feb807fef382f2b0f5f07dde99ecdc9c8426c` | 10 / geçti |
| export-selected-yolo26n | [1, 3, 320, 320] | [[1, 84, 2100]] | 9758266 | `0c026505bfd07fa51eeb1759e28bc9a77663dbc3caa86c68a1993f092d1a81f7` | 10 / geçti |
| export-selected-yoloe | [1, 3, 320, 320] | [[1, 116, 2100], [1, 32, 80, 80]] | 11026153 | `783aee40abbf41c9cbda647532af2466509431fe8d501ad5b5e3f30db8cdc410` | 10 / geçti |

Mevcut ana APK model ağırlıkları ve SHA-256 manifestleri doğrulandı:
- depth-metric-336x252.onnx: SHA-256 `5ad1696478046680545931e9e3458a2d03376d7e07292a452e7bddf90ba337cf`, manifest eşleşmesi True, girdi [1, 3, 336, 252], çıktı [1, 336, 252].
- yolo26n-320.onnx: SHA-256 `bf4242a3d7b9a0a684f172d51db1328906e1341c420bf3803db80a1f4ffa5e88`, manifest eşleşmesi True, girdi [1, 3, 320, 320], çıktı [1, 300, 6].
- yoloe26n-97-320.onnx: SHA-256 `ba6ef1eb356c99162ebdf963163b539f68d99d5c996d4c8d7e01a5eda08b6a9b`, manifest eşleşmesi True, girdi [1, 3, 320, 320], çıktı [1, 300, 6].

Ana APK YOLOE modelinin 97 etiketi Android manifestindedir ve çıktısı 1×300×6 kutudur. Yeni COCO YOLOE adayları 80 sınıflı instance maskesi çıktısı üretir. Adayların sınıf ve çıktı sözleşmeleri ayrı tutulur.

PT export modülü ve CPU ONNX Runtime çıktıları gerçek görüntüler üzerinde kıyaslandı (atol=0.01, rtol=0.001). Ham tensor, girdi/çıktı, isim sırası ve tüm hatalar verification.json içinde. ONNX sonuçları Android performansı değildir.

## Diğer model hedefleri

- YOLOE: kurulu YOLOESegTrainer, YOLOESegModel, multimodal train veri yükleyici ve YOLOESegValidator sınıf istemleri doğrulandı. İlk pilot 80 COCO sınıfında instance maskesiyle çalıştı, 32 proje sınıfının eğitildiğine dair veri yok. Kutu/maske metrikleri ayrı.
- PIDNet-S / SegFormer-B0: model yol haritası ve kilit dosyası mevcut; Cityscapes-19 semantik maskeli gerçek saha veri seti ve yerel ağırlıklar bulunmadı. `ml/scripts/train_ground_segmentation.py` veri doğrulama, aynı koşulda baseline ve pilot çapraz entropi eğitimi için hazır; gerçek model eğitimi doğrulanmadı. Yerel PIDNet vendor kaynağı ve SegFormer transformers paketi de bu ortamda mevcut değil.
- Depth Anything V2: mevcut 336x252 ONNX üç gerçek COCO görüntüsünde sonlu ve pozitif derinlik çıktısı verdi. `controlled/depth-smoke.json` ölçüm kaydı. Kalibrasyon noktası olmayınca MAE/RMSE hesaplanmadı. `ml/scripts/evaluate_metric_depth.py` gerçek mesafe referanslarıyla çalışır.
- ESHOT OCR: ML Kit fotoğraf protokolü var. Etiketli fotoğraf bulunmadı; `ml/scripts/evaluate_eshot_ocr.py` manuel manifest doğrulaması, JSONL sonucu, eksik örnek sayısı, tam eşleşme ve P95 hesaplar.

## Android doğrulaması ve sonraki adımlar

Yeni adaylar ana Android uygulamasına eklenmedi. Etiketli bağımsız saha testinde kritik engeller ve zor koşullar, kamera/mesafe belirsizliğinde StopAndScan, false-safe rate, uçtan uca P95 uyarı gecikmesi ve gerçek mesafe MAE hedef cihazda ölçülmeli. Masaüstü COCO testinin ayarlanmış modele etkisi ancak tüm seçimler bittikten sonra raporlanmalı.

Ham deneyler: `ml/night-runs/controlled/` (yerel, Git dışında). Ortam listesi `environment.txt`, sınıf bazlı ham metrikler `*-val320.json`, eşik recall `*-target-recall.json`, veri dağılımı `*-audit.json`.

Güncel boş disk: 75.59 GiB.
Python birim testleri: 9 geçti. Tam çıktı controlled/unit-tests.log.

### Sabit sınıf projeksiyon eğitimi doğrulaması

| Deney | Trainer | Checkpoint tipi | Sınıf sayısı | Değişen FP16 projeksiyon değeri |
|---|---|---|---:|---:|
| expanded-head-only | DetectionTrainer | DetectionModel | 80 | 27920 |
| yoloe-pe | YOLOEPESegTrainer | YOLOESegModel | 80 | 16947 |
| yoloe-pe-expanded | YOLOEPESegTrainer | YOLOESegModel | 80 | 30283 |

## Bağımsız test: hedef nesne ve yanlış alarm analizi

| Görev | Kaynak TP / FP | Aday TP / FP | Kaynak sabit precision | Aday sabit precision |
|---|---:|---:|---:|---:|
| detect | 353 / 92 | 368 / 167 | %79.33 | %68.79 |
| segment | 109 / 29 | 109 / 29 | %78.99 | %78.99 |

### detect test sınıf bazında

| Hedef | Gerçek nesne | Kaynak TP / FN / FP | Aday TP / FN / FP |
|---|---:|---:|---:|
| person | 289 | 139 / 150 / 34 | 146 / 143 / 55 |
| bicycle | 26 | 7 / 19 / 5 | 9 / 17 / 6 |
| car | 124 | 51 / 73 / 13 | 55 / 69 / 42 |
| motorcycle | 24 | 11 / 13 / 1 | 10 / 14 / 4 |
| bus | 24 | 14 / 10 / 2 | 14 / 10 / 2 |
| truck | 30 | 9 / 21 / 5 | 6 / 24 / 7 |
| traffic light | 31 | 7 / 24 / 1 | 7 / 24 / 2 |
| fire hydrant | 24 | 16 / 8 / 2 | 15 / 9 / 1 |
| stop sign | 24 | 14 / 10 / 2 | 15 / 9 / 9 |
| bird | 27 | 13 / 14 / 2 | 13 / 14 / 3 |
| cat | 24 | 15 / 9 / 4 | 16 / 8 / 6 |
| dog | 24 | 15 / 9 / 3 | 16 / 8 / 1 |
| suitcase | 26 | 8 / 18 / 2 | 8 / 18 / 4 |
| chair | 70 | 13 / 57 / 5 | 13 / 57 / 8 |
| couch | 23 | 9 / 14 / 6 | 13 / 10 / 13 |
| potted plant | 24 | 5 / 19 / 4 | 5 / 19 / 3 |
| cell phone | 23 | 7 / 16 / 1 | 7 / 16 / 1 |

### segment test sınıf bazında

| Hedef | Gerçek nesne | Kaynak TP / FN / FP | Aday TP / FN / FP |
|---|---:|---:|---:|
| person | 67 | 30 / 37 / 5 | 30 / 37 / 5 |
| bicycle | 1 | 0 / 1 / 0 | 0 / 1 / 0 |
| car | 27 | 14 / 13 / 2 | 14 / 13 / 2 |
| motorcycle | 4 | 4 / 0 / 0 | 4 / 0 / 0 |
| bus | 6 | 4 / 2 / 2 | 4 / 2 / 2 |
| truck | 13 | 2 / 11 / 1 | 2 / 11 / 1 |
| traffic light | 5 | 0 / 5 / 1 | 0 / 5 / 1 |
| fire hydrant | 16 | 9 / 7 / 0 | 9 / 7 / 0 |
| stop sign | 16 | 11 / 5 / 4 | 11 / 5 / 4 |
| bird | 16 | 2 / 14 / 0 | 2 / 14 / 0 |
| cat | 15 | 10 / 5 / 4 | 10 / 5 / 4 |
| dog | 13 | 6 / 7 / 2 | 6 / 7 / 2 |
| suitcase | 10 | 5 / 5 / 1 | 5 / 5 / 1 |
| chair | 8 | 4 / 4 / 0 | 4 / 4 / 0 |
| couch | 6 | 4 / 2 / 5 | 4 / 2 / 5 |
| potted plant | 12 | 1 / 11 / 2 | 1 / 11 / 2 |
| cell phone | 6 | 3 / 3 / 0 | 3 / 3 / 0 |

YOLO26n expanded-freeze bağımsız testte 15 ek hedef nesneyi yakaladı. Hedef yanlış pozitifleri 92'den 167'ye çıktı. Kutu mAP50-95 geriledi. Motosiklet, kamyon ve yangın musluğu sınıflarında TP azaldı. YOLOE PE geniş adayının sabit hedef TP ve FP sayıları kaynakla aynı. Yeni modelin saha güvenliği ancak etiketli gerçek yaya senaryoları ve cihaz ölçümüyle belirlenebilir.

## Seçilen aday dosyaları ve masaüstü çıkarım

| Aday | PT SHA-256 | ONNX dosyası | CPU ONNX medyan / en yavaş (ms) |
|---|---|---|---:|
| expanded-freeze | `7b5f5f11a544d6011ee079285a173a1d1c5b38cc7e055a13c633920d6718b260` | `ml/night-runs/controlled/export-selected-yolo26n/candidate.onnx` | 11.87 / 16.54 |
| yoloe-pe-expanded | `71b324ab708f55abdb83a911017f815208456fbb5d109b6716c31f5eab696eae` | `ml/night-runs/controlled/export-selected-yoloe/candidate.onnx` | 20.81 / 28.08 |

CPU ONNX süreleri on gerçek görüntü içindir. Android uyarı P95 ve false-safe rate henüz ölçülmedi.

### Masaüstü GPU çıkarım süreleri (bağımsız test)

| Görev | Kaynak (ms/görüntü) | Aday (ms/görüntü) |
|---|---:|---:|
| detect | 10.57 | 6.31 |
| segment | 26.55 | 15.26 |

Bu süreler masaüstü Ultralytics doğrulama oturumlarindan gelir. Aynı val/test verisi ve 320 giriş kullanıldı. GPU ısınma ve sistem yükü dengelenmedi.
