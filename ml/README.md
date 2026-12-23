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

## Eğitim çalışma planı

[Literatür ve 32 sınıflı veri seti eşlemesi](../docs/engel-tanima-literatur-analizi.md)
ile [aşamalı veri hazırlama ve eğitim planı](../docs/model-egitimi-calisma-plani.md)
G07/G08 çalışmalarına rehberlik eder. Kaynak denetimleri, eğitim ve cihaz
doğrulaması henüz tamamlanmadı.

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
