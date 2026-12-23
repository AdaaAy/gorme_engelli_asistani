# V3 bağımsız nesne bileşeni doğrulaması

Tarih: 24 Aralık 2026. Dal: `codex/v3-nesne-bileseni`.
Adım Lab semantik dosyaları değiştirilmeden ayrı nesne tespit paketi,
kutu çizimi ve Debug fotoğraf ekranı eklendi.

## Model izi

Açıkça seçilen dosya: yerel `last (1).pt`. SHA-256:
`df84e3c9f559b86db0821a0fc4f2a7a0eb7675f504634d77cc6663c654c31526`.
Checkpoint koşu adı `expanded-human-v3`, veri yolu
`/kaggle/working/sanpo-yolo-v3/dataset.yaml`; altı sınıf sırası doğrulandı.
Epoch alanı `-1`; eğitim turu ve en iyi checkpoint olduğu iddia edilmez.
Kaggle veri hash'i/koşu dosyası ve tüm sınıf başarıları bu işte doğrulanmadı.

Export ortamı: Python 3.12.10, Ultralytics 8.4.189, PyTorch 2.11.0+cu128;
export ve referans çıkarımları CPU'da yapıldı. ONNX IR 8, opset 17;
FP32 giriş `[1,3,640,640]`, çıktı `[1,300,6]`. One-to-many çıkarımı ve
graph içinde NMS (IoU 0,7, skor 0,25). İkinci bir Android NMS uygulanmaz.

Nihai ONNX SHA-256:
`89757d62481243d92f32e696f835bc4e47092bb71a8b90a9c4e2ac984d460c2d`.
Model ağırlıkları ve kaynak görüntüler Git'e eklenmedi. Manifest ve
[export kontrol kaydı](v3-export-parity-2026-12-24.json) sürümleniyor.

## Çalıştırılan kontroller

| Kontrol | Sonuç | Sınırı |
|---|---|---|
| `:core:test` | 63 test başarılı; 6 yeni nesne testi | Geometri, sınıf sırası, geçersiz kutular ve kare güncelliği; gerçek sensör yok |
| `:app:testDebugUnitTest` | 21 test başarılı; 2 yeni kutu arayüz testi | Robolectric/native çizim ve erişilebilir açıklama; gerçek TalkBack testi değil |
| Son çizim düzenlemesi sonrası hedefli UI testi | 2/2 başarılı | Yalnız `ObjectOverlayTest` yeniden çalıştırıldı |
| `:app:assembleDebug` | Başarılı | Ağırlık ve manifest APK'da |
| `:app:assembleDebugAndroidTest` | Başarılı | Native referans fixture'ları test paketinde |
| PyTorch ↔ ONNX CPU | İki referansta başarılı; 4 ve 7 tespit | Aynı tensör/girdi, sınıf eşit, kutu farkı ≤0,1 giriş pikseli, skor farkı ≤0,001 |
| Android ONNX native testi | API 37 x86_64 emülatörde **1/1 başarılı** | Aynı 640×640 RGB referansta 4 kutu; koordinat toleransı 0,002 normalize, skor 0,002 |
| Debug Activity açılışı | `am start -W`: Status ok | Fotoğraf seçme ve kutu gösterme akışının tümü cihazda tamamlanmadı |

PyTorch/ONNX karşılaştırma görüntüleri:
`coco_000000001268.jpg`, `coco_000000007816.jpg`; genişletilmiş verinin mevcut
doğrulama bölümünden alındı. Bunlar export referanslarıdır. Etiketli doğruluk,
bağımsız test başarısı veya model seçimi için kullanılmadı.

PyTorch Results koordinatları görüntü sınırında kırpılır; ONNX ham çıktı
koordinatları kırpılmaz. Eşdeğerlik aynı sınır kırpmasından sonra sınandı.
Android çözücüsü de kaynak sınırına kırpar. Android test girdisi önceden
hazırlanmış 640×640 RGB PNG olduğundan Android/Pillow yeniden boyutlandırma
farkı bu testin kapsamı dışındadır.

Native test komutu (test APK'sı ve uygulama APK'sı kurulduktan sonra):

```powershell
adb -s emulator-5580 shell am instrument -w -e class dev.adim.lab.objects.V3ObjectDetectorTest dev.adim.lab.test/androidx.test.runner.AndroidJUnitRunner
```

Çıktı: `OK (1 test)`; 6,459 saniye test toplam süresidir, model çıkarım
gecikmesi veya P95 değildir. Emülatör soğuk açılışından sonra ekran
görüntüsünde **System UI isn't responding** iletişim kutusu görüldü.
Uygulamanın crash log'u boştu; bu gözlem telefon kararlılığı veya eksiksiz
UI doğrulaması olarak yorumlanmadı.

## Bekleyen doğrulamalar

- Gerçek telefonda fotoğraf seçme, EXIF yönü, kutu konumu ve TalkBack.
- Çeşitli kaynak en-boy oranlarında Android ön işleme eşdeğerliği.
- V3'ün etiketli veride sınıf bazlı recall/precision değerlendirmesi ve Kaggle
  koşusunun veri hash'iyle tam eşleştirilmesi.
- Semantik modelle aynı canlı karede çalışma, maske/kutu/derinlik eşlemesi,
  CPU/bellek/termal davranış ve P95 uyarı gecikmesi.
- Etiketli kontrollü sahada false-safe rate. Yön/yürünebilirlik başarısı
  veya mesafe doğruluğu iddiası yoktur; bu bileşen yön/ses kararı üretmez.

## Çalışmaya devam

Kullanım, model hazırlığı ve API sözleşmesi:
[V3 nesne bileşeni rehberi](../../docs/v3-nesne-bileseni.md).
Sonraki iş fotoğraf deneyinin gerçek telefon doğrulamasıdır. Ardından V3
sonuçları, semantik çalışma kuyruğuna müdahale etmeden ortak kare kimliğiyle
gölge değerlendirmeye bağlanabilir. Mevcut `Lab`, `Engine`, `Observation`,
`Navigator` ve semantik model ağırlıkları değiştirilmedi.
