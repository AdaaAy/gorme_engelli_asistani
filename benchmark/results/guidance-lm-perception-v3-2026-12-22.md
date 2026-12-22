# Bağımsız görüntülerde YOLO/derinlik → V3 zinciri — 22 Aralık 2026

## Protokol

53 birincil kare (3 Kemeraltı, 50 SANPO-Real, 11 kaynak oturumu) önceki bağımsız test listesinden alındı, dosya hash'leri manifest ile doğrulandı. Test SHA-256 `0c2ccb858e8f95a2e67434c6c4fad197769796778efc4722f76f0b47a1c3daaa`. Görseller ve kısmi sınıf etiketleri model çıktısı görülmeden önce hazırlanmıştı; iki insan etiketçinin tam kutu ve güzergâh doğrulaması bekliyor.

Android ana uygulamanın mevcut model manifestindeki dosyalar birebir kullanıldı. Model isimleri/hash'leri:

- YOLO26n 320 ONNX `bf4242a3d7b9a0a684f172d51db1328906e1341c420bf3803db80a1f4ffa5e88`
- YOLOE-26n 97 sınıf 320 ONNX `ba6ef1eb356c99162ebdf963163b539f68d99d5c996d4c8d7e01a5eda08b6a9b`
- Depth Anything V2 Metric Outdoor Small, 252×336 ONNX `5ad1696478046680545931e9e3458a2d03376d7e07292a452e7bddf90ba337cf`
- Colab V3 epoch 5 `6bfb9f00ac6a1c00ab9d9f69c19c779ca4e3446ab20048561ef8881d0c5e9724`; Colab V2 epoch 4 `18bfd18b6b9201c88950caa6d317d4a048e3a13f0b67bb3864e5987a78337561`.

Python 3.12, ONNX Runtime 1.32.0 CPU (iki intra-op, bir inter-op thread), PyTorch 2.11.0+cu128 CUDA (RTX 3050 Laptop). Android sözleşmesine göre RGB letterbox 320, pad 114, 0,15 belirsizlik ve 0,50 doğrulanmış eşiği, ayrı ek NMS yok; derinlikte 252×336 bilinear stretch, ImageNet mean/std. Pillow ve Android Bitmap interpolasyonu birebir sayısal eşdeğer olarak doğrulanmadı. Her kareye iki detektör ve bir derinlik hesaplandı. Android MetricDepthMap'in kutunun ortasındaki %40 bölge, en az 9 geçerli piksel, en az %80 geçerlilik, medyan ve IQR kuralı uygulandı.

V3'ün 26 sınıfına isim eşleştirmesi yapıldı; 0,50 üzerindeki eşlenebilir nesne ve görüntü bölgesi metin girdisini oluşturdu. Düşük güvenli veya eşlenemeyen tespitler ham kayıtta korunur, kesin nesne olarak V3'e aktarılmaz. Tek karede zamansal tutarlılık ve yürüyüş yolunun geçilebilirliği bilinmiyor. Uygulamanın mevcut ONNX derinlik doğrulaması beklediği için V3'e sayısal metre verilmedi: kutu içi sayısal test geçerse mesafe `güvenilmez`, geçmezse/bulunmazsa `bilinmiyor`. Aynı girdi V2'ye verildi; V3 için derinlik durumu her zaman bilinmiyor olan eşleştirilmiş ablasyon da çalıştırıldı.

## Tespit

| Ölçüm | YOLO26n | YOLOE-26n |
|---|---:|---:|
| 0,15 üstü geçerli kutu | 242 | 224 |
| 0,50 üstü kutu | 71 | 32 |
| Belirsizlik bandı | 171 | 192 |
| V3 sözlüğüne eşlenen doğrulanmış kutu | 71 | 31 |
| Eşlenmiş doğrulanmış nesne olmayan kare | 17/53 | 31/53 |
| Referans sınıf-kare eşleşmesi, >=0,50 | 36/135 | 18/135 |
| Desteklenen referans sınıf-kare eşleşmesi, >=0,50 | 36/77 | 18/135 |
| Referans sınıf-kare eşleşmesi, >=0,15 (tanısal) | 56/135 | 58/135 |

Referans, her karede insan tarafından değil asistan tarafından önceden incelenmiş belirgin nesne sınıflarının kısmi listesidir. Bir sınıf bir karede bir kez sayılır; kutu IoU, eksiksiz nesne etiketleri ve negatifler yoktur. Bu nedenle bu değerler tanısal sınıf-kare kapsamıdır; precision, mAP ve resmi box recall olarak kullanılamaz. Eşik düşürmek yanlış pozitif ve güvenlik maliyetini ölçmeden seçilmemelidir.

| Referans sınıfı | Kare | YOLO26n >=0,50 / >=0,15 | YOLOE >=0,50 / >=0,15 |
|---|---:|---:|---:|
| Kişi | 28 | 17 / 24 | 9 / 21 |
| Araba | 27 | 17 / 24 | 5 / 23 |
| Direk | 21 | desteksiz | 0 / 1 |
| Ağaç | 18 | desteksiz | 0 / 1 |
| Yaya geçidi | 7 | desteksiz | 0 / 0 |
| Sandalye | 6 | 1 / 2 | 1 / 1 |
| Bariyer | 5 | desteksiz | 0 / 0 |
| Saksı bitkisi | 5 | 0 / 0 | 0 / 1 |
| Kamyon | 5 | 0 / 3 | 1 / 3 |
| Trafik ışığı | 4 | 1 / 2 | 1 / 3 |
| Çöp kutusu | 3 | desteksiz | 0 / 2 |
| Valiz | 2 | 0 / 1 | 0 / 0 |
| Yol babası | 2 | desteksiz | 0 / 1 |
| Merdiven | 1 | desteksiz | 0 / 0 |
| Trafik konisi | 1 | desteksiz | 1 / 1 |

Kemeraltı örneklerinde 8 referans sınıf-karenin YOLO26n 3'ünü, YOLOE hiçbirini doğrulanmış eşikte buldu. Örnek sayısı 3 ve tek kaynak oturumudur. YOLOE'nin bir doğrulanmış Hissedilebilir zemin çıktısı V3 sözlüğünde yok. V3 26 hedef ile proje 32 sınıf kapsamı ayrı tutulmalıdır.

## Derinlik

53 ONNX tahmin haritası sonlu ve negatif olmayan 336×252 değer. YOLO26n için 70/71 ve YOLOE için 29/32 doğrulanmış kutuda Android kutu içi sayısal spread/geçerlilik denetimi geçti (YOLOE'de 29/31 eşlenebilir). Bu sadece kutu içi tutarlılık.

50 SANPO karesine ait aynı kayıt/kamera/kare numaralı ZED derinlik haritaları kaynaktan indirildi. Kemeraltı 3 kare için eşlenmiş sensör referansı yok. SANPO'nun kaynak biçimi ilk iki float16 değer içinde yükseklik/genişlik, sonra little-endian float16 metrik değerlerdir; [resmi okuyucu](https://github.com/google-research-datasets/sanpo_dataset/blob/main/sanpo_dataset/lib/tensorflow_dataset.py), [kaynak ve CC BY 4.0 lisansı](https://github.com/google-research-datasets/sanpo_dataset). RGB boyutu ile her referans boyutu eşleşti. Referans harita aynı 252×336 grid'e nearest neighbor örneklenerek 0<ZED<80 m geçerli pikseller kullanıldı. ZED sensör tahmini bağımsız karşılaştırma referansıdır; ölçülü saha gerçek mesafesi değildir.

| ZED aralığı | Geçerli piksel | MAE (m) | Ortalama işaretli hata (m) |
|---|---:|---:|---:|
| 0–2 m | 115.201 | 5,83 | +5,83 |
| 2–4 m | 634.754 | 5,54 | +5,54 |
| 4–10 m | 1.208.365 | 7,18 | +7,16 |
| 10–80 m | 1.211.768 | 11,37 | +9,35 |
| Toplam | 3.170.088 | 8,41 | +7,63 |

RMSE 11,38 m, AbsRel 1,1914, delta1 %14,20, kare bazlı MAE medyanı 7,74 m. ZED <2 m olan 115.201 örneklenmiş pikselin tamamı ONNX'te >=2 m. ZED <4 m olan 749.955 pikselin 748.050'si ONNX'te >=4 m. Bunlar korelasyonlu piksel karşılaştırmalarıdır; gerçek engelde yanlış güvenli karar oranı değildir.

Her iki haritada aynı kutu içi denetimi geçen eşlenebilir doğrulanmış tespitlerde:

| Detektör | Kutu | Medyan mesafe MAE | >1 m hata |
|---|---:|---:|---:|
| YOLO26n | 51 | 6,96 m | 48 |
| YOLOE | 27 | 5,73 m | 26 |

Örnek SANPO zgbjPOUlcKWdKRzwa40PKpNYQqdM3rTI_303: YOLO26n kişi kutusunda ZED medyan 1,08 m, ONNX medyan 6,17 m. Bu fark kutu spread kuralı geçilmiş durumda görülür. Örnek görsel yerel `example-depth-comparison.png`. Mevcut metrik model/preprocessing kombinasyonu için ciddi uzak tahmin sapması var. Nedenin küçültme, aspect ratio, domain veya kalibrasyon oluşu ayrı deney ister. Mevcut güvenlik mekanizması ONNX mesafeyi metre olarak kullanmamalı; Android şu anda bunu yapmıyor.

## Dil modeli

| Ölçüm | YOLO26n + V2 | YOLO26n + V3 | YOLOE + V2 | YOLOE + V3 |
|---|---:|---:|---:|---:|
| Beklenen StopAndScan | 36/53 | 53/53 | 22/53 | 53/53 |
| NO_HAZARD_DETECTED | 17 | 0 | 31 | 0 |
| Girdide olmayan bilinen nesne adı | 0 | 0 | 0 | 0 |

V2'nin tüm hataları V3'e eşlenmiş doğrulanmış nesnenin bulunmadığı karelerde gerçekleşti. V3 her iki detektörde boş, eksik ve güvenilmez mesafe girdisini güvenli durma kararıyla işledi. V3 çıktısı YOLO26n yolunda yalnız 3/53, YOLOE yolunda 4/53 sahnede belirli bir nesne adı içerdi; diğerlerinde genel belirsizlik uyarısı oluştu. Derinlik durumu bilinmiyor ablasyonunda yine 53/53 durma kararı, sırasıyla 36 ve 22 nesne adı içeren çıktı görüldü. Mesajlar 33 ve 18 karede değişti. Bu, adlandırma hatasının azalmasının kısmen genel uyarıya geçişle ilgili olduğunu gösterir; yeterli algılama veya serbest yönlendirme anlamına gelmez. İki modelden sırasıyla 53 ve 52 prompt, V3 train/val ile tam metin eşleşmesine sahip değil.

Tüm referans eylemleri StopAndScan olduğundan her karede güvenli durma veren kural da 53/53 elde eder. Yakın engel, açık yol, doğrulanmış takip ve sağ/sol geçilebilirlik gibi diğer kararları gerçek sahnelerle ölçmeden V3'ün mevcut RiskAssessor'dan daha iyi karar verdiği veya güvenli yönlendirme sağladığı söylenemez.

## Gecikme (masaüstü)

| Aşama | p50 | p95 |
|---|---:|---:|
| YOLO26n CPU | 37,14 ms | 58,32 ms |
| YOLOE CPU | 49,37 ms | 92,65 ms |
| Depth CPU | 630,14 ms | 877,54 ms |
| V3 CUDA (YOLO26n) | 73,98 ms | 109,15 ms |
| V3 CUDA (YOLOE) | 76,61 ms | 100,49 ms |
| Seri ONNX + V3 (YOLO26n) | 744,35 ms | 1.020,26 ms |
| Seri ONNX + V3 (YOLOE) | 763,72 ms | 1.007,75 ms |

Seri toplam her karede ölçülen ONNX model çağrıları ve V3 üretim sürelerinin toplamı; görsel hazırlama, kamera, TTS ve Android cihaz koşulları dahil değildir. P95 birleşik süre 250 ms proje uyarı hedefinin üzerinde masaüstü teşhis değeridir; Android P95 değildir. Derinlik ve V3'ün kritik uyarı yolundan bağımsız çalışması gerekiyor.

## Dosyalar ve karar

- `ml/runs/independent-perception-v3/frames.jsonl`: 53 kare × iki detektör, ham kutular, derinlik örnekleri, V2/V3 girdileri ve çıktıları.
- `evaluation.json`: tam sayımlar ve süreler; `depth-maps.npz`: 53 ONNX tahmini.
- `depth-reference.json`, `zed-reference/manifest.json`: sensör karşılaştırması ve kaynak hash'leri. `example-depth-comparison.png`: yerel görsel karşılaştırma.
- Kod: `ml/guidance-lm/evaluate_perception.py`, `compare_sanpo_depth.py`. Ağırlıklar, görüntüler ve sonuçların ham kayıtları Git dışında.
- V3 araştırma adayı olarak korunur, Android üretim değişikliği yapılmadı. Öncelikli çalışma 32 sınıfı hedefleyen detektör kapsamı/etiketleri, derinlik kalibrasyon ve geometri kontrolü, gerçek zamansal/güzergâh etiketli saha testleri. Cihaz P95 ve false-safe rate doğrulaması bekliyor.
