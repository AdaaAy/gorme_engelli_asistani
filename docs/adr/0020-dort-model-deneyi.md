# 0020 — Dört modelle gözetimli deneme

**Durum** İncelemede. Bu karar yalnızca `0.9.21-local4` deney dalını kapsar. Taban [0.9.20 / af3d977](https://github.com/AdaaAy/gorme_engelli_asistani/commit/af3d977b424e1f22f53efe0e416a5d873b95ec26).

## Amaç

Aynı ARCore ve GPS akışında dört zemin modelini ayrı oturumlarda denemek. İlk açılışta [ADR 0019](0019-yeni-zemin-modelleri.md) uyarınca PP Vistas seçilir. Uygulama sonraki açılışlarda son seçimi yükler. Canlı oturum sırasında model değiştirmek için önce oturumu durdurun.

| Model | Eğitim |
|---|---|
| PP Vistas | Mapillary 50 + SANPO 9 + karma 10 |
| YOLO26n-sem | Mapillary 62 + SANPO 7 + karma 10 |
| PIDNet-S | SANPO 5 |
| EfficientViT-B1 | MIT HAN Lab Cityscapes, 19 sınıf |

0.9.20-local4 içindeki iki SwiftNet grafiği, telefonda alternatif bir mimariyi ölçmek için değiştirildi. Eski SwiftNet tercihi EfficientViT-B1’e taşınır. 256 × 256 seçeneği yalnızca canlı teste uygulanır. Diğer model tercihleri ve geçmiş kayıtların anlamı korunur. [Yerel kontrol sonuçları](../../benchmark/results/adim-lab-4-0.9.21.md).

EfficientViT-B1 yalnızca yol, kaldırım ve araziyi ortak zemin sınıflarına aktarır. Bordür, kaplamalı patika, merdiven ve yaya geçidi için ayrı etiketi yoktur. Bu sınıflardaki sessizlik güvenli geçiş kanıtı sayılmaz. Dört modelin farklı etiket kümeleri nedeniyle karşılaştırmada ortak sınıfları ayrı değerlendirin.

Ana ekrandaki seçim normal yönlendirmeye, canlı kameraya, GPS rotasına, saha moduna ve canlı teste aktarılır. Hedefe git ve saha ayarları gibi ekranlarda yapılan seçim de saklanır. Karşılaştırma aynı kaydı dört modelle sırayla işler. Eski PP SANPO 3 ve COCO gösterim ekranı çıkarıldı.

ARCore derinlik kontrolleri, bip ve Dur kuralları, GPS hesapları ve doğrulanmamış kaçınma önerilerini engelleyen denetimler korunur. Model değişikliği zemin uyarılarını ve gecikmeyi etkileyebilir. Bir modelin seçilebilir olması yürüyüşte doğrulandığı anlamına gelmez.

## Kurulum

- JDK 21, Android SDK 36 ve Build Tools 36.0.0 kullanın. Uygulama kimliği `dev.adim.lab.four`, adı **Adım Lab 4**. Önceki uygulamayla yan yana kurulur. Ayarlar ve kayıtlar ayrıdır. Ana dala almadan önce bu kimliği gözden geçirin.
- [Model tablosundaki](../MIMARI.md) dosyaları boş bir `app/src/main/assets/models` klasöründe hazırlayın. [PP](https://github.com/AdaaAy/gorme_engelli_asistani/releases/tag/pp-models-v1) ve [YOLO](https://github.com/AdaaAy/gorme_engelli_asistani/releases/tag/yolo-vistas62-v1) için +10 paketlerini kullanın. İki eski SwiftNet dosyasını bu klasörün dışında tutun. EfficientViT için aşağıdaki adımları izleyin. Derinlik denemeleri için `dav2-q8.onnx` gerekir, yerel pakette ayrıca `outdoor-238.onnx` var. Önceki derlemelerden COCO ve eski PP dosyalarını taşımayın.
- Proje kökünde `./gradlew :app:checkModels :core:test :app:testDebugUnitTest :app:assembleDebug` çalıştırın. Windows'ta `gradlew.bat` kullanılabilir. Cihaz kontrolü için ARCore ve Depth desteği gerekir.
- APK, eğitim ağırlıkları, test görüntüleri ve yerel ayarlar Git'e eklenmedi. Yerel ONNX referans kontrolü için `-PsanpoHost` ve eşleşen yatay/dikey test dosyaları gerekir.

### EfficientViT-B1 dosyaları

[Resmî Cityscapes B1 ağırlığını](https://huggingface.co/han-cai/efficientvit-seg/resolve/main/efficientvit_seg_b1_cityscapes.pt) yerel `.tools/b1.pt` olarak kaydedin. Dönüştürücü ağırlığın SHA-256 özetini ve kaynak sürümünü kontrol eder. Python 3.12, PyTorch 2.11.0, ONNX 1.18.0, ONNX Runtime 1.22.0, Pillow ve NumPy kullanıldı.

```sh
git clone https://github.com/mit-han-lab/efficientvit.git .tools/efficientvit
git -C .tools/efficientvit checkout de7d7733cc0329f391b33f1f459271562ec27bd5
python tools/export_efficientvit.py .tools/efficientvit .tools/b1.pt
```

Yerel test görüntüleri hazırsa son komuta `--fixtures app/src/androidTest/assets/reference` ekleyin. Bu seçenek yatay ve dikey `rgb_sanpo*.png` dosyalarında iki boyutu da PyTorch ile denetler ve `EVIT*.bin` referanslarını üretir. Uygulamanın içindeki `assets/models` klasöründe de iki ONNX dosyası bulunur.

## İnceleme ve cihaz kontrolü

1. Ana ekranda modeli seçin, oturum onayında adı kontrol edin. Uygulamayı yeniden başlatıp seçimin korunduğunu doğrulayın.
2. GPS, saha ve canlı test ekranlarında başka model seçin. Oturum raporunda `meta.json` içindeki `liveModel` ile `models.json` içindeki ağırlığı karşılaştırın.
3. Karşılaştırmada aynı kaydın dört sonucu olduğunu doğrulayın. Model yüklenemezse eksik karşılaştırmanın görünür kaldığını kontrol edin.
4. Gören gözlemci eşliğinde trafiğe kapalı alanda, sabit konumda deneyin. Derinlik kaybı, uyarı kesilmesi, yanlış güven veren sonuçlar ve P95 uyarı gecikmesi cihazda ölçülmeyi bekliyor. Sessizlik geçiş izni değildir.
