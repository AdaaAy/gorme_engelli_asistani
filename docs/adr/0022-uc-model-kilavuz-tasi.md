# 0022 — Adım Lab 3 ve ortak zemin modeli seçimi

0.10.0-local3, [kılavuz taşı arayüzünü](0021-kilavuz-tasi-arayuzu.md) ve [görüntü ve ses uyarılarını](0020-gorememe-ve-ses-uyarilari.md) [önceki deney dalına](0020-dort-model-deneyi.md) getirir. Ana ekrandaki model seçici bu dala özgüdür. Kullanıcı ilk açılışta dört adımlı tanıtımı tamamlar. Yürüyüşü bitirmek için iki kez dokunur. Ayarlar altında geliştirici araçları ve gözlemci ekranı vardır.

Uygulama etiketi Adım Lab 3, paket kimliği mevcut kurulumla uyum için `dev.adim.lab.four`, sürüm kodu 34. Aynı imzayla 0.9.21-local4 üzerine kurulabilir. Aktif model yürüyüş, kamera, GPS, saha ve hız testine aktarılır. Son seçim saklanır. İlk kurulum ve kaldırılmış SwiftNet veya EfficientViT seçimi PP Vistas ile açılır. Önceki karşılaştırmalarda kaydedilmiş model kimlikleri korunur.

| Zemin modeli | Eğitim |
|---|---|
| PP-MobileSeg-Tiny | Vistas 50 + SANPO 9 + karma 10 |
| YOLO26n-sem | Vistas 62 + SANPO 7 + karma 10 |
| PIDNet-S | SANPO 5 |

Karşılaştırma aynı kaydı üç modelle işler. [İnsan ve araç demosu](0018-insan-arac-gosterim-ekrani.md) yalnızca geliştirici araçlarında açılır. Zemin karşılaştırmasına veya yönlendirme kararına katılmaz.

## Kurulum ve kontrol

1. JDK 21, Android SDK 36 ve Build Tools 36.0.0 kullanın. [Model tablosundaki](../MIMARI.md) yedi zemin grafiğini temiz bir `app/src/main/assets/models` dizinine koyun. [PP](https://github.com/AdaaAy/gorme_engelli_asistani/releases/tag/pp-models-v1) ve [YOLO](https://github.com/AdaaAy/gorme_engelli_asistani/releases/tag/yolo-vistas62-v1) için +10 paketleri gerekir.
2. Aynı dizine demo için `yolo26n-320.onnx`, derinlik için `dav2-q8.onnx` ve isteğe bağlı `outdoor-238.onnx` ekleyin. Deneme APK’sı bu dosyaları içerir. Demo ağırlığı için ADR 0018 geçerlidir.
3. Proje kökünde `./gradlew :app:checkModels :core:test :app:testDebugUnitTest :app:assembleDebug` çalıştırın. Masaüstü ONNX testleri için `-PsanpoHost` ve eşleşen yerel referanslar gerekir.
4. [Test sonuçları ve kalan kontroller](../../benchmark/results/adim-lab-3-0.10.0.md). Yalnızca gözetimli deneme amaçlıdır.
