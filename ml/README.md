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

## Planlanan yapı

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
