# Veri ve derinlik adayı seçimi — 22 Aralık 2026

SANPO-Real eğitim bölümü, direk/ağaç/merdiven/yaya geçidi/kapı ve kaldırım maskeleri ile öncelikli yeni eğitim kaynağı seçildi. Etiket sözlüğü resmî depodan sorgulandı. Kaldırım semantik etikettir; kutuya dönüşüm ayrı incelenmeli. Bus stop etiketi tabela/kabin olarak kendiliğinden ayrılamaz. 53 karelik önceki test ve 50 ZED referansı korunur. Eğitim yeni train oturumlarından hazırlanmalıdır.

Kaynak https://github.com/google-research-datasets/sanpo_dataset (CC BY 4.0).

Scooter için MicroVision uygun fakat veri erişimi istek gerektiriyor. Kaynak https://microlab-chalmers.github.io/microvision-dataset/ . VIP-Mobility360 projenin engellerine uygun, tam arşiv 110 GB; mevcut yaklaşık 62 GB boş disk nedeniyle seçmeli alım gerekir. Kaynak https://opendata.ljmu.ac.uk/id/eprint/226/ . Roadway Obstacle dosyaları erişim kısıtlı, https://zenodo.org/records/14583718 . Mevcut COCO/WOTR/ROD temel karışım olarak korunur. Bu tur yeni tespit eğitimi başlatılmadı.

Derinlik adayları YOLO26n-depth (küçük, çalışan Ultralytics hattı), Metric3Dv2 Small (kamera iç parametreleriyle ölçekleme, ONNX adayı), UniDepthV2 (araştırma referansı, kaynak maliyeti ve BY-NC lisans), MoGe2 Small (35M, metrik, postprocess/ONNX ek işi). İlk pilot YOLO26n-depth seçildi, resmî v8.4.0 ağırlığı indirildi ve 50 SANPO karesinde çalıştırıldı. https://docs.ultralytics.com/tasks/depth ; https://github.com/yvanyin/metric3d ; https://github.com/lpiccinelli-eth/UniDepth ; https://github.com/microsoft/MoGe .

## Aynı referans ve grid karşılaştırması

252×336 ortak grid, aynı 3.170.088 geçerli ZED pikseli, ölçek uydurma yok. Yeni aday 768 px girdi, PyTorch CUDA; eski model ONNX CPU 252×336 girdi. Çözünürlük ve çalışma ortamı farklı olduğu için model mimarisinin tek başına etkisi ve hız üstünlüğü çıkarılamaz.

| Ölçüm | Mevcut DAv2 ONNX | YOLO26n-depth |
|---|---:|---:|
| Genel MAE | 8,41 m | 6,83 m |
| 0–2 m MAE | 5,83 m | 0,70 m |
| 2–4 m MAE | 5,54 m | 1,34 m |
| RMSE | 11,38 m | 13,84 m |
| AbsRel | 1,191 | 0,520 |
| delta1 | %14,20 | %35,89 |

Yakın mesafe hatası azaldı; genel RMSE arttı. Güvenli cihaz kullanımına yeterlilik doğrulanmadı. Aday araştırma için önceliklendirildi. Başka modeller indirilip test edilmedi. Kamera iç parametreleri ve DAv2 orijinal aspect ratio/çözünürlük etkisi ayrıca karşılaştırılmalı. Test bölümüne göre kalibrasyon veya eğitim yapılmadı.

Kod ml/guidance-lm/benchmark_depth_candidate.py. Ağırlıklar ml/weights/depth-candidates/, çıktı ml/runs/yolo26n-depth-common-grid/evaluation.json (Git dışında). 50/50 çıkarım tamamlandı. Yeni GPU adayındaki ilk tek kare inference yaklaşık 41 ms; Android ölçümü bekliyor.
