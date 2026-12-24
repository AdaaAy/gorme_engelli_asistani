# Adım Lab 0.7 OfflineFlow test düzeltmesi

Tarih: 24 Aralık 2026. Başlangıç: `941d246` (Adım Lab 0.7 birleştirmesi).
Bu doğrulama depo kökündeki bağımsız `app/` ve `core/` projesine aittir.

## Neden ve değişiklik

Üç `OfflineFlowTest`, kamera ve tahminciyi taklit ederken `SessionLog.fingerprint`
gerçek SANPO model dosyalarını açıyordu. Bu bilgisayarda yeni ağırlıklar yoktu.
Bekleme yardımcısı oturum hatasını kontrol etmediğinden eksik dosya hatası
`Oturum zamanında sonlanmadı` olarak görünüyordu. Yardımcıya hata denetimi
eklenip testler yeniden çalıştırıldığında `FileNotFoundException ·
models/pidnet-sanpo-e05.onnx` görüldü.

`Lab` artık model dosyasını açan işlevi tahminci gibi bağımlılık olarak alıyor.
Varsayılan işlev yine paketli `models/` dosyalarını okuyor. Test sahte
tahminciyle birlikte her dosya için küçük, belirli test baytları sağlıyor.
SHA-256 hesaplama ve `models.json` yazımı gerçek kayıt kuyruğunda çalışıyor;
üç test de dört modelin hash değerlerini denetliyor. Bekleme yardımcısı
oturum hatasını hemen bildiriyor ve zaman aşımında durum bilgisini gösteriyor.

Ek `SessionTest.missingModelFingerprintIsNotExported` testi, dosya açma
hatasının tamamlanmış oturum veya dışa aktarılabilir rapor üretmediğini sınar.
Eksik gerçek ağırlıkların uygulamada hata sayılması değiştirilmedi.

## Sonuçlar

| Kontrol | Sonuç |
|---|---|
| Önce yalnız üç OfflineFlow testi | 3/3 başarılı |
| Ardından tüm çekirdek JVM testleri | 58/58 başarılı, yeniden çalıştırıldı |
| Ardından tüm uygulama JVM testleri | 21/21 başarılı, yeniden çalıştırıldı |
| Debug ve Android test APK derlemesi | Model denetimi atlanarak başarılı |
| Lint Debug | Hata yok; 17 uyarı |

Windows, JDK 21, Gradle 8.14.1 kullanıldı. Robolectric'in boşluk içeren
kullanıcı yolunu `%20` olarak ele aldığı yerel ortam sorunu için Android test
JAR'ı `C:/Users/Public/codex-robolectric-cache` dizinine kopyalandı. Git dışında
tutulan `.gradle/robolectric-local.init.gradle` içeriği:

```groovy
allprojects {
    tasks.withType(Test).configureEach {
        systemProperty 'robolectric.dependency.dir', 'C:/Users/Public/codex-robolectric-cache'
    }
}
```

`JAVA_HOME` kurulu JDK 21'i gösterirken depo kökünde çalıştırılan komutlar:

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests dev.adim.lab.OfflineFlowTest -x :app:checkModels -I .gradle/robolectric-local.init.gradle
.\gradlew.bat :core:test --rerun :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug -x :app:checkModels -I .gradle/robolectric-local.init.gradle --continue
```

Yerel raporlar: `app/build/reports/tests/testDebugUnitTest/index.html`,
`core/build/reports/tests/test/index.html`, `app/build/reports/lint-results-debug.html`.

## Bekleyen doğrulamalar

Yeni SANPO ağırlıkları hâlâ eksik; normal `checkModels` koşulu geçmiyor.
Bu nedenle üretilen APK kullanıma hazır sayılmaz. Model denetimi üretim
yapılandırmasında kapatılmadı; yalnız yukarıdaki komutlarda atlandı.
Gerçek ONNX çıkarımını çalıştıran `-PsanpoHost` testi bu kapsamda çalıştırılmadı.
Bağlı cihaz olmadığı için kamera, ARCore ve ses cihazda sınanmadı.
P95 uyarı gecikmesi ve false-safe rate ölçülmedi.
