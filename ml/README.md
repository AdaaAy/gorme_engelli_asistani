# ml/: Model araştırması, export ve benchmark

Bu klasör Python tarafıdır: model karşılaştırma, mobil formata export (`.tflite`, `.onnx`)
ve masaüstünde doğruluk ölçümü.

## Kurulum

```bash
cd ml
python -m venv .venv
# Windows: .venv\Scripts\activate    macOS/Linux: source .venv/bin/activate
pip install -r requirements.txt
```

GPU kullanılacaksa önce PyTorch'u [pytorch.org](https://pytorch.org/get-started/locally/)
sitesindeki komutla kurun.

## COCO veri hazırlama

[COCO başlangıç rehberi](COCO.md) ve `scripts/prepare_coco.py`, resmî COCO 2017
etiketlerinden 200 eğitim / 50 doğrulama görüntülü YOLO pilotu hazırlar.
80 sınıfın kimlikleri, kaynak/lisans bilgileri ve sınıf dağılımı kaydedilir.
Bu adım eğitim veya Android entegrasyonu değildir.

## Planlanan klasörler

```
ml/
├─ export/      modeli .tflite/.onnx'e çeviren scriptler (giriş boyutu, quantization)
├─ eval/        test setinde recall, false negative, mesafe MAE, OCR doğruluğu
├─ configs/     model ve deney ayarları (YAML)
├─ weights/     (git'e girmez) indirilen/eğitilen ağırlıklar
└─ runs/        (git'e girmez) deney çıktıları
```

## Kurallar

- **Ağırlık dosyalarını commit'lemeyin** (`.pt`, `.onnx`, `.tflite` `.gitignore`'da).
  Model paylaşımı GitHub Release asset'i veya Git LFS ile yapılır (bkz. kök `.gitattributes`).
- Her export edilen model için `ModelSpec` bilgileri kaydedilir: ad, sürüm, giriş boyutu,
  SHA-256. Android tarafı yanlış ya da bozuk modeli bu hash ile reddeder.
- Sonuçlar `benchmark/templates/` altındaki şablon sütunlarıyla yazılır. Böylece telefon
  ve masaüstü sonuçları aynı tabloda karşılaştırılabilir.
- Model sınıfları Android'deki `ObstacleClass` listesine eşlenir
  (`android/perception/.../detection/Detector.kt`).

## Gece deneylerini tekrar üretme

Yerel `.ml-venv` Python 3.12 ortamını ve mevcut `ml/night-runs` içindeki
kaynak checkpoint'leri kullan. `scripts/controlled_training.py` tek bir
deneyi çalıştırır; mevcut deney klasörünü korur. Aynı anda ikinci bir GPU
işi başlatmadan önce aktif işin bittiğini doğrula. Örnek:

```powershell
.\.ml-venv\Scripts\python.exe -B ml/scripts/controlled_training.py low-lr-stable
```

Kesilmiş bir deneyin manifesti ve optimizer durumunu taşıyan `last.pt` dosyası
varsa aynı deney adıyla `--resume` seçeneği kullanılabilir. Tamamlanmış eğitim
checkpoint'leri tekrar çalıştırılmaz. Sınıf bazlı metrikler, epoch CSV,
parametreler ve model SHA-256 değerleri deney klasöründe kalır.
`scripts/evaluate_target_recall.py` sabit confidence 0.25, IoU 0.5 ile
hedef COCO sınıflarındaki kaçırılan nesneleri sayar.
`scripts/verify_training_export.py` ayrı klasörde PT ve ONNX gerçek
görüntü çıkarımını karşılaştırır. `scripts/report_night_training.py`
ölçümlerden rapor üretir.

Zemin maskesi için CSV sütunları `image,mask,session,split,license`. Maskeler
görüntü boyutunda, Cityscapes train ID 0–18 ve ignore 255 değerli tek kanal
PNG olmalı. Sınıf dönüşümünü veri kaynağına göre insan doğrulamalı yap.
`scripts/train_ground_segmentation.py` bu sözleşmeyi doğrular ve yerel
PIDNet-S veya SegFormer-B0 varsa baseline ve pilot üretir. İki model de
gerçek semantik maskeler bulunana kadar eğitim dışındadır.

Metrik derinlik CSV: `image,session,x_fraction,y_fraction,distance_m,calibration_method`.
Ölçülen gerçek mesafe görüntüdeki ilgili noktaya ait olmalı.
`scripts/evaluate_metric_depth.py` ONNX ve bu CSV ile MAE, RMSE ve hata
yüzdeliklerini hesaplar.

ESHOT için `scripts/evaluate_eshot_ocr.py manifest.csv --init` boş elle
etiketleme manifesti hazırlar. Etiketli fotoğraflar, kaynak lisansı ve
çekim oturumu doldurulduktan sonra Android fotoğraf protokolünden üretilen
JSONL dosyalarını `--results` ile değerlendir. Eğitim/val/test oturumlarını
ayır. Gerçek etiket olmadığı durumda başarı raporu oluşmaz.

Tam veri ve değerlendirme akışı, yeni çıktı klasörleriyle aşağıdaki scriptlerden
üretilir. Mevcut gece çalışmasında bunların çıktıları `ml/datasets/` ve
`ml/night-runs/controlled/` altındadır:

- `expand_coco_training.py`: COCO train genişletmesi ve aynı küçük val.
- `prepare_heldout_coco.py`: seed 2026 bağımsız test, `--role validation`
  ile seed 2027 ek val. `--exclude-source` ile diğer kümeler dışlanır.
- `prepare_coco_masks.py` ve `prepare_validation_masks.py`: kaynağın
  gerçek tek poligonlu instance etiketleri. Belirsiz örnekler dışarıda kalır.
- `audit_training_data.py`: görüntü, etiket, koordinat, sınıf sayımı ve
  tekrar/bölme kontrolleri.
- `run_night_remaining.py --deadline <Unix epoch seconds> <stages...>`:
  tek GPU'da sırayla deneyler, her deney sonrası sabit eşik değerlendirmesi.
- `evaluate_supplemental_validation.py`: tüm tamamlanan adayların ortak
  büyük val ölçümü. `--recall-only` CPU koşulunu kullanır.
- `select_night_candidates.py`: sabit eşik hedef recall ve makro recall ile
  seçimi kayıt altına alır. `evaluate_night_heldout.py` yalnız bu kayıt
  oluştuktan sonra bağımsız test ölçümlerini çalıştırır.
- `verify_projection_checkpoint.py`: projeksiyon-only checkpoint'in
  öğrenilen sınıf ağırlığı değişimlerini denetler.
- `recover_training_validation.py`: eğitim bitmiş ve ikinci doğrulama
  hatası oluşmuşsa mevcut checkpoint ile değerlendirmeyi kurtarır.
