# Çevre Asistanı • Android 0.3

Görme engelli ve az gören bireyler için çevre betimlemesi araştırması. İlk sürüm, Türkiye'de yetişkin geliştiricilerin sabit konumda yaptığı kapalı denemeler içindir. Hareket kararlarında kullanılmamalıdır.

0.3 APK · [0.2 denetimi](AUDIT_0.2.md) · [Telefona kurulum](MANUAL_ACTIONS.md) · [Ücretsiz API kurulumu](API_SETUP.md)

Ayarlar ve API anahtarı → Model bölümünde 3.5 Flash-Lite, 3.8 Flash, Robotics ER 2 Preview ve deneysel ER 2 Live seçilebilir. Önizleme anahtarsız açılır. Analiz için telefonda internet ve faturalandırması kapalı bir Gemini projesi gerekir. Google'a yalnız açıkça başlatılan analizlerde kamera veya galeri görüntüsü ve varsa yazılı soru gönderilir. Çalışma sırasında bilgisayar ve ortak Wi-Fi gerekmez.

Geliştirici paneli → Deney ayarları ile kalite, hız, düşünme ve bütçe seçilir. Kamera karesini karşılaştır veya Galeriden karşılaştır tek JPEG'i seçilen modellere sırayla gönderir. [Demo akışı ve ilk cihaz denemesi](MANUAL_ACTIONS.md).

## Kaynaktan derleme

JDK 17 veya 21, Android SDK Platform 36 ve Build Tools 36.0.0 kullanın. SDK yolunu ANDROID_HOME ile ya da local.properties içinde sdk.dir ile tanımlayın. SDK lisanslarını kendiniz inceleyin. Gradle Wrapper 8.14.1, AGP 8.11.1 ve Kotlin 2.2.21 sabittir. Windows'ta proje kökünden çalıştırın.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
adb devices -l
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

İlk derlemede bağımlılıkların indirilmesi gerekebilir. Release derlemesi kapalıdır. Derleme app/build/outputs/apk/debug/app-debug.apk üretir.  APK yerel derleme çıktısıdır, Git'e eklenmez.

[Mimari](ARCHITECTURE.md) · [Model kararı ve kaynaklar](MODEL_DECISIONS.md) · [Durum](PROJECT_STATUS.md) · [Kısıtlar](KNOWN_LIMITATIONS.md) · [Test planı](TEST_PLAN.md) · [Sonuçlar](TEST_RESULTS.md)
