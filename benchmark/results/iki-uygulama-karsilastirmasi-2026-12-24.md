# İki Android uygulamasının derleme ve entegrasyon karşılaştırması

Kaynak: `1bf88d3`; inceleme tarihi: 24 Aralık 2026. Öncelik, semantik yüzey
algılama ile Kaggle V3 nesne tespitini aynı uygulamada çalıştırmaktır.
Bu rapor bir mimari öneridir; ürün tabanının değiştirildiği anlamına gelmez.

## Doğrulama kapsamı

Windows üzerinde ana uygulama `android/`, Adım Lab depo kökünden derlendi.
Bağlı Android cihazı yoktu. Cihaz/emülatör testi, gerçek kamera, ARCore,
TalkBack, çift modelin birlikte çıkarımı ve saha doğrulaması yapılmadı.
Android P95 uyarı gecikmesi ve false-safe rate ölçülmedi.

| Kontrol | Ana uygulama | Adım Lab |
|---|---|---|
| Debug APK | Bitirme Debug başarılı | Model kontrolü açık tam Debug derleme başarılı |
| Saf çekirdek | 13 test başarılı | 57 test başarılı |
| Ses | 34 test başarılı | Android testleri içinde sınırlı senaryolar var |
| Algılama | 43 test başarılı | Android testleri ve çekirdek testleri altında |
| Durak takibi | 16 test başarılı | Eşdeğer toplu taşıma modülü yok |
| Android uygulama JVM testleri | 6 test başarılı | 19 test başarılı |
| Rapor araçları | Bu çalışmada çalıştırılmadı | `tools/test_review.py`: 12 test başarılı |

Ana uygulamanın seçilen test toplamı 112'dir. Gradle bazı görevleri mevcut
geçerli çıktıdan `UP-TO-DATE` kabul etti; tüm testler bu oturumda yeniden
çalıştırılmış değildir. Test sayıları kapsam veya kalite sıralaması değildir.
Android test APK'sı üretmek, testi bir Android cihazında çalıştırmak değildir.
Adım Lab toplamı 76 JVM testi ve ayrıca 12 Python rapor testidir.
19 Android JVM testi: Dashboard 7, OfflineFlow 2, RouteService 5, Session 5.
Oturum/kamera testleri sentetik kamera ve tahminci kullanır; gerçek model
çıkarımını, donanım sürücüsünü veya gerçek GPS'i doğrulamaz.

### Ortam ve model hazırlığı

- Ana uygulama bu makinenin Java 25 ortamıyla derlendi. Adım Lab'ın
  Gradle 8.14.1/Kotlin betik altyapısı Java 25 sürümünü okuyamadı;
  mevcut JDK 21 ile derleme tamamlandı. Proje bağımlılıkları değiştirilmedi.
- Adım Lab model dosyaları ilk başta eksikti. Ayrı Python 3.12 ortamında
  `tools/requirements.txt` kuruldu ve `tools/prepare_models.py` çalıştırıldı.
  Betik kaynak ağırlıkların beklenen hash'lerini denetledi. PP dönüşümü ve
  PP/YOLO parçalı modelleri üretildi. Tek sentetik girdide parçalı ve özgün
  PP/YOLO çıktılarının eşleşmesi 1.0 oldu. Bu, doğruluk ölçümü değildir.
- Derleme ve test hatalarını ayırmak için ilk araştırma derlemesinde
  `-x :app:checkModels` kullanıldı. Sonrasında model kontrolü açık
  `:app:assembleDebug :app:assembleDebugAndroidTest` başarılı oldu.
  Son APK'da sekiz temel model dosyasının bulunduğu ZIP içeriğinden doğrulandı.
- Ana APK'daki üç ONNX dosyasının bulunması ve yerel model dosyalarının
  `models.json` içindeki SHA-256 değerleriyle eşleşmesi doğrulandı.
- Adım Lab'ın ilk Android JVM test koşusunda 19 testten 11'i başarısız oldu.
  İlk hata Robolectric'in `ada ay` kullanıcı yolunu `ada%20ay` olarak dosya
  yoluna dönüştürüp Android test JAR'ını bulamamasıydı; sonraki native yükleme
  hataları aynı koşuda geldi. Bu sonucu uygulama mantığı hatası saymamak için
  test JAR'ı boşluksuz yerel bir önbelleğe kopyalanıp yeniden sınandı.
  Yeniden çalıştırmada 19 testin tamamı geçti. Bu düzeltme geçici Gradle
  başlangıç betiğiyle yalnız test ortamına uygulandı.
- Model ağırlıkları, Python ortamı, makineye özgü SDK dosyası ve geçici
  günlükler Git dışında tutuldu. Uygulama kodu değiştirilmedi.

### Yeniden çalıştırma

Ana uygulama (`android/` içinde):

```powershell
.\gradlew.bat :core:test :audio:testDebugUnitTest :perception:testDebugUnitTest :transit:testDebugUnitTest :app:testBitirmeDebugUnitTest :app:assembleBitirmeDebug
```

Adım Lab (depo kökünde, `JAVA_HOME` mevcut JDK 21'i göstermeli):

```powershell
uv venv .tools/py --python 3.12
uv pip install --python .tools/py/Scripts/python.exe -r tools/requirements.txt
.\.tools\py\Scripts\python.exe tools/prepare_models.py
.\gradlew.bat :core:test :app:assembleDebug :app:assembleDebugAndroidTest --max-workers=2
.\gradlew.bat :app:testDebugUnitTest --max-workers=2 -I .tools/robolectric-cache.init.gradle.kts
.\.tools\py\Scripts\python.exe tools/test_review.py
```

Bu makinedeki son test komutunun başlangıç betiği aşağıdadır. Önce
`android-all-instrumented-15-robolectric-13954326-i7.jar` Maven test
önbelleğinden belirtilen boşluksuz dizine kopyalandı. Bu yerel yol ve betik
depoya eklenmedi. Başka makinede önbellek yolu uyarlanmalıdır.

```kotlin
allprojects {
    tasks.withType<Test>().configureEach {
        systemProperty("robolectric.offline", "true")
        systemProperty("robolectric.dependency.dir", "C:/Users/Public/codex-bitirme-robolectric")
    }
}
```

APK yolları: `android/app/build/outputs/apk/bitirme/debug/app-bitirme-debug.apk`
(247.422.064 bayt), `app/build/outputs/apk/debug/app-debug.apk`
(202.709.789 bayt). Paket boyutları performans karşılaştırması değildir;
paketlenen modeller ve yerel kütüphaneler farklıdır.

## Entegrasyon için somut farklar

| İhtiyaç | Ana uygulamayı temel alırsak | Adım Lab'ı temel alırsak |
|---|---|---|
| V3 kutu tespiti | ONNX yükleme, letterbox ve kutu çözümleme altyapısı var; V3 çıkışı ve etiketleri uyarlanmalı | Yeni nesne tespit çalıştırıcısı, kutu modeli ve kutu çizimi eklenmeli; ana uygulamanın kodundan uyarlanabilir |
| Semantik maske | Yeni sözleşme, çalıştırıcı ve maske gösterimi gerekli | `Engine`, `Mask`, model sınıf eşlemeleri ve renkli gösterim mevcut |
| Maske ve derinlik | Piksel/poz/zaman hizalaması ve yüzey değerlendirmesi taşınmalı | `Semantics`, `LocalMap`, `Navigator` ve güncellik kontrolleri mevcut |
| Çift model | Yeni zamanlama ve sonuç birleştirme gerekli | Yeni zamanlama ve sonuç birleştirme gerekli; mevcut üç-model karşılaştırması modelleri sırayla çalıştırıyor |
| Güvenli ses | `Guidance.StopAndScan`, kritik ses ve anons filtresi mevcut | Belirsizliği açık durma davranışına eşleyen karar katmanı ve ortak kritik ses önceliği gerekli |
| Toplu taşıma | OCR ve durak takip kodu korunur; özellikler henüz tamamlanmış değil | Ana projedeki OCR/durak modülleri daha sonra uyarlanmalı |
| Mimari ve erişilebilirlik | AGP 9, sürüm kataloğu ve ayrı modüller mevcut | AGP 8 ve iki modül var; kullanıcı metinleri kodda. Ortak proje kurallarına uyarlama ve TalkBack doğrulaması gerekli |

İncelenen ana dosyalar: `android/app/.../AppContainer.kt`,
`android/perception/.../onnx/{MobileModels,OnnxProviders,PipelineMath}.kt`,
`app/.../lab/{Lab,Observation}.kt`, `app/.../lab/model/Engine.kt`,
`core/.../core/{Surfaces,Navigator,Guidance,Policy}.kt`.

### Model sözleşmesi sınırları

Adım Lab'daki `Model.YOLO`, V3 nesne dedektörü değil, semantik modeldir.
`Predictor` şu anda `Prediction(mask, ...)` döndürüyor; kutu sonucu bu
sözleşmeye maske gibi sokulmamalıdır. İki uygulama da semantik model ve V3'ü
birlikte çalıştırmayı henüz gerçekleştirmiyor.

Ana uygulamanın kutu çözücüsü belirli ONNX çıkış biçimini, yükleyicisi
`models.json` manifestini bekliyor. V3 için çıktı boyutu, koordinatlar,
normalizasyon, NMS durumu ve altı sınıfın sırası ayrıca doğrulanmalıdır.
Mevcut sınıf eşlemesi V3'ün tüm İngilizce sınıf adlarını kapsamıyor;
ağırlığı değiştirip aynı eşlemeyi kullanmak yeterli değildir.

Görkem'in uygulamasındaki hazır Cityscapes PIDNet ile eğitilen SANPO PIDNet
aynı giriş/sınıf sözleşmesine sahip değil. PP eğitiminin ve Kaggle V3'ün
son eğitim ağırlıklarının kimliği, export eşdeğerliği ve ortak veri üzerinde
başarımı bu derleme çalışmasında doğrulanmadı. Yeni eğitilmiş modeller
yerine mevcut paketli modeller derlendi.

## Öneri

Zaman kısıtında yürünebilir alan adayı ve nesne tespitini aynı ekranda
göstermek için Adım Lab daha az yeni altyapı gerektiriyor. Semantik maske,
derinlikle eşleme, yerel yüzey mantığı ve kayıt üzerinden değerlendirme
zaten mevcut. Ana uygulamanın nesne tespit parçalarını buraya uyarlamak,
bu yüzey altyapısının tamamını ana uygulamaya taşımaktan daha sınırlı
görünüyor. Bu bir iş kapsamı değerlendirmesidir; cihaz kararlılığı veya
daha düşük false-safe rate sonucu değildir.

İlk ortak PR için önerilen sınır:

1. Adım Lab'a ayrı `ObjectDetector`/`ObjectResult` sözleşmesiyle V3 ekle.
   Aynı kaynak kareden, aynı görüntü yönü ve özgün koordinat sisteminde
   maske ve kutu üret. Kare kimliğini ve her sonucun yaşını kaydet.
2. Önce kayıtlı görüntülerde maske ve kutuları beraber göster. V3 sonucu
   bulunamamasını veya kaldırım etiketini geçiş izni kabul etme.
   Etiketli örneklerde nesne kaçırma ve yolun kaldırım sayılmasını ayrı ölç.
3. Sonuç birleştirmede eski/eksik veriyi reddet; tek kareden yön üretme.
   Derinlik uyarı yolunu model kuyruğunda bekletme. CPU iş parçacığı ve
   örnekleme sıklığını cihaz ölçümünden sonra seç.
4. Ana uygulamadaki güvenli durma ve kritik ses önceliğini ortaklaştır.
   Algılama internete/rotaya bağımlı olmasın. Yeni kullanıcı metinlerini
   kaynaklara taşı; TalkBack ve dokunma alanlarını doğrula.

Telefon üzerinde model yükleme, çift modelin bellek/termal davranışı ve
P95 gecikmesi sonraki zorunlu kontroldür. Kontrollü etiketli saha ölçümü
tamamlanmadan yön sesi ve yürünebilirlik başarısı onaylanamaz. Bu inceleme
ana uygulamanın yerine Adım Lab'ı geçirmedi ve mevcut dalları kaldırmadı.
