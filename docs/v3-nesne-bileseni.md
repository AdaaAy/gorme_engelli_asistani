# V3 bağımsız nesne deneyi

Adım Lab içinde semantik model entegrasyonundan ayrı nesne tespit bileşeni.
`Engine`, `Lab`, `Observation`, `Navigator` ve mevcut model listesi değiştirilmedi.
PIDNet/PP eğitimi ve entegrasyonu bu bileşenden bağımsız sürdürülebilir.

## Kullanım

Debug APK, uygulama menüsüne ayrıca **V3 Nesne Deneyi** girişi ekler. Bu girişten
fotoğraf seçilir; cihaz üzerinde nesne tespiti çalışır, kutular ve Türkçe sınıf
listesi gösterilir. Kamera, konum veya ağ izni kullanılmaz. Fotoğraf uygulama
tarafından kaydedilmez veya dışarı gönderilmez. Release sürümünde bu giriş yoktur.

Bu sürüm canlı kamera/semantik sonuç birleştirmesi, mesafe, risk, yürünebilirlik
veya sesli yön kararı üretmez. Boş tespit listesi alanın boş olduğunu göstermez.
Fotoğraf 1280 piksel uzun kenara kadar küçültülür; EXIF yönü ImageDecoder ile
uygulanır. Ekrandaki kutular bu dik görüntüye göre çizilir.

## Bağımsız sözleşme

- `core/.../objects/ObjectDetection.kt`: KameraX/Android bağımlılığı olmayan
  `ObjectFrame`, `ObjectResult`, altı nesne sınıfı ve normalize kutular.
- `ObjectFrame`: kaynak kare kimliği, monoton teslim zamanı ve dik görüntü
  boyutları. Fotoğraf deneyindeki zaman sensör çekim zamanı değildir.
- `ObjectResult`: aynı kare, tamamlanma zamanı, model SHA-256 kimliği,
  yalnız çıkarım süresi ve tespit listesi. Mesafe veya güvenli alan alanı yoktur.
- `isCurrentFor`: gelecekteki canlı birleştirme için başka/eski/gelecek zamanlı
  kareyi reddeder. Fotoğraf ekranı statik incelemedir; canlı güncellik ölçümü değildir.
- `ObjectDetector`: Bitmap ödünç alan ayrı arayüz. `V3ObjectDetector.open`
  elle oluşturulur; oluşturma, çıkarım ve kapatma worker üzerinde yapılır.
- `ObjectOverlay`: görüntünün `ContentScale.Fit` görünümüyle aynı dönüşüm.
  Başka kareye ait sonuç çizilmez. Türkçe metinler kaynaklardadır; nesne listesi
  TalkBack ile okunabilir. Gerçek TalkBack cihaz doğrulaması bekler.

Sonraki canlı entegrasyon bu arayüzün arkasına eklenmelidir. Görkem'in
`Prediction(mask, ...)` sözleşmesine nesne kutusu eklenmedi. Tek kareden yön
üretilmemeli; model kuyruğu mevcut derinlik uyarısını geciktirmemelidir.

## V3 modelini hazırlama

### Hazır entegrasyon paketi

Doğrulanan ONNX ve manifest [GitHub Release ön sürümünde](https://github.com/AdaaAy/gorme_engelli_asistani/releases/tag/v3-objects-preview-2026-12-24)
paylaşıldı. `v3-objects-preview-2026-12-24.zip` dosyasını indirin. Bu özel
depoya erişimi olan ekip üyeleri indirebilir.

[PR #32](https://github.com/AdaaAy/gorme_engelli_asistani/pull/32) kodunu aldıktan
sonra ZIP içindeki `objects/` dizinini `app/src/debug/assets/objects/` olarak
kopyalayın. `v3.onnx` ile `v3.json` birlikte kullanılmalıdır. Semantik
`models/` dizinine kopyalamayın. ZIP ayrıca kurulum notu, export kontrol kaydı
ve hash listesi içerir. Model ağırlığı Git geçmişinde bulunmaz.

ZIP SHA-256:
`efb6d3da1625d7fb816e58dc176da8cac5c8f4d8feeb54ba238465e36132c313`.

### Checkpoint'ten yeniden üretme

Bu çalışma açıkça seçilen `last (1).pt` dosyasını kullandı. Checkpoint'te
`expanded-human-v3` koşu adı, `sanpo-yolo-v3/dataset.yaml` yolu ve aşağıdaki
altı sınıf doğrulandı. Checkpoint epoch alanı `-1`; dosyadan son epoch veya
en iyi doğrulama turu çıkarılmadı. Kaggle koşusunun tam veri hash kaydı ve
sınıf başarı raporu bu export kontrolüyle doğrulanmış değildir.

```text
0 person, 1 traffic light, 2 pole, 3 tree, 4 crosswalk, 5 stairs
```

Mevcut araştırma ortamındaki PyTorch/Ultralytics/ONNX bağımlılıklarıyla,
depo kökünden:

```powershell
python tools/export_v3_objects.py --checkpoint '<açıkça seçilen V3 checkpoint yolu>' --reference-image '<pozitif referans görüntüsü>' --reference-image '<ikinci referans görüntüsü>'
```

Betik farklı sınıf sırası/koşu kaydında durur; başka `best.pt`/`last.pt`
dosyasına otomatik geçmez. Kaynak checkpoint'i değiştirmeden geçici kopyadan
export eder. CPU PyTorch ve CPU ONNX çıktılarındaki kutu/sınıf/skoru referans
görüntüler üzerinde karşılaştırdıktan sonra şunları üretir:

- `app/src/debug/assets/objects/v3.onnx`: Git dışında kalan ağırlık.
- `app/src/debug/assets/objects/v3.json`: model/hash/giriş/çıkış/sınıf manifesti.
- `app/src/androidTest/assets/reference/objects-v3-*`: Git dışındaki Android
  karşılaştırma girdisi ve beklenen kutular.
- `.tools/v3-export-verification.json`: yerel export kontrolü.

ONNX sözleşmesi: FP32 NCHW RGB `/255`, `[1,3,640,640]`, 114 renk dolgulu
letterbox; çıktı `[1,300,6]` = `[x1,y1,x2,y2,score,class]`, giriş piksel
koordinatları. Checkpoint'in mevcut one-to-many çıkarım dalı korunup NMS
graph'a eklendi (IoU 0,7; skor 0,25). Android yeniden NMS yapmaz. Letterbox
çözücüsü dolgu alanını çıkarır, kaynak sınırında kırpar ve 0–1'e normalize eder.
Model manifesti, SHA-256, veri tipi ve giriş/çıkış biçimi çalıştırmadan önce
denetlenir. Model yoksa veya uyuşmazsa ekran hata gösterir; başka model açılmaz.

Testler ve APK (JDK 21; depo kökünde):

```powershell
.\gradlew.bat :core:test :app:testDebugUnitTest :app:assembleDebug --max-workers=2
.\gradlew.bat :app:assembleDebugAndroidTest --max-workers=2
```

Windows'ta boşluk içeren kullanıcı yolunda Robolectric native kitaplık yüklemesi
`ada%20ay` benzeri yanlış yol üretirse, Maven önbelleğindeki
`android-all-instrumented-15-robolectric-13954326-i7.jar` dosyasını boşluksuz
bir yerel dizine kopyalayın. `.tools/robolectric-cache.init.gradle.kts` içine
aşağıdaki betiği koyup test komutuna `-I .tools/robolectric-cache.init.gradle.kts`
ekleyin; dizini kendi makinenize göre uyarlayın. Bu dosyalar Git'e girmez.

```kotlin
allprojects {
    tasks.withType<Test>().configureEach {
        systemProperty("robolectric.offline", "true")
        systemProperty("robolectric.dependency.dir", "C:/Users/Public/codex-bitirme-robolectric")
    }
}
```

Android export eşleşmesi için test sınıfı:
`dev.adim.lab.objects.V3ObjectDetectorTest`.

Ölçüm ve doğrulama durumu [sonuç raporundadır](../benchmark/results/v3-nesne-bileseni-2026-12-24.md).
Bağımsız bileşen kararının gerekçesi [ADR 0010](adr/0010-v3-ayri-nesne-bileseni.md) içindedir.
