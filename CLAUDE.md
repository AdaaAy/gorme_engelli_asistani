# CLAUDE.md

## Güncel prototip kararı — 24 Aralık 2026

Danışman geri bildirimiyle bu aşama mevcut Adım Lab (`app/`, `core/`)
segmentasyon/derinlik/GPS/ses bileşenleri üzerinde yürür (ADR 0012).
Ayrı nesne modeli ve V3 entegrasyonu durduruldu. Tek canlı semantik model
PP Vistas 7. turdur (ADR 0014); yeni uygulama/eğitim başlatılmaz. Ana `android/`
uygulaması ve önceki çalışmalar korunur. Aşağıdaki AGP 9 ve modül kuralları
ana uygulamaya aittir; Adım Lab'ın mevcut AGP 8/JDK 21 yapısı yeniden yazılmaz.
Adım Lab testleri için `android/` içinden `../gradlew.bat -p ..` kullanılabilir.
Doğrulanmamış derinlikten kaçınma yönü/mesafe üretilmez.

Görme engelli kullanıcılar için Android **toplu taşıma asistanı** (bitirme projesi + TÜBİTAK
2209-A, 2 kişi). Kapsam yalnızca toplu taşıma yolculuğudur (ADR 0004): durağa yürüme (durağa
yaya yönlendirmesi + yürürken engel uyarısı), doğru hattı bulma (ESHOT hat numarası OCR),
doğru durakta inme (durak takibi, sesli iniş teyidi). Otobüs içi yönlendirme (kapı/giriş, boş
koltuk, kart okutucu ve dur butonu, inme kapısı; ADR 0003) bitirme projesinde kapsamda,
2209-A başvurusunda ileri çalışmadır. Genel amaçlı yaya navigasyonu ve GPS'siz bina içi
navigasyon **kapsam dışı**.

## Repo yapısı

- `android/`: Gradle kökü (Android Studio'da bu klasör açılır)
- `ml/`: Python: model araştırma, export, masaüstü değerlendirme
- `benchmark/`: ortak test seti tanımı, metrik tanımları, sonuç şablonları
- `docs/adr/`: karar kayıtları. Önemli bir karar = yeni ADR

## Build / test

`android/` klasöründe çalıştırılır (Windows'ta `gradlew.bat`):

```bash
./gradlew assembleDebug          # debug APK
./gradlew installBitirmeDebug    # bağlı cihaza kur (sunum sürümü, toplu taşıma kapalı)
./gradlew installTubitakDebug    # toplu taşıma açık sürüm (applicationId sonu .tubitak)
./gradlew test                   # tüm JVM unit testleri
./gradlew :core:test             # yalnızca core (en hızlı geri bildirim)
./gradlew connectedAndroidTest   # cihaz/emülatör testleri
./gradlew lint
```

## Modüller ve sınırlar

| Modül | Sorumluluk | Bağımlı olabileceği |
|---|---|---|
| `:core` | Saf Kotlin/JVM: modeller, `Guidance`, saat, gecikme istatistiği | (hiçbiri) |
| `:audio` | TTS, konuşma tanıma, önceden kayıtlı uyarı sesleri | `:core` |
| `:perception` | CameraX, `Detector`, `DepthProvider`, `InferenceEngine`, `RiskAssessor`, OCR | `:core` |
| `:perception-arcore` | İsteğe bağlı ARCore `DepthProvider` | `:perception` |
| `:navigation` | `RouteProvider`, konum, yaya yönlendirmesi | `:core` |
| `:transit` | `TransitDataSource` (ESHOT), durak takibi | `:core` |
| `:app` | Compose UI, izinler, `AppContainer` (elle DI), modlar arası koordinasyon | hepsi |

Kesin kurallar:
- `:perception` ↔ `:navigation`/`:transit` birbirine **bağımlı olamaz**. Birleştirme yalnızca `:app`'te yapılır.
- `:perception` ağ erişimi kullanmaz. Engel uyarısı yolu (perception → app → audio)
  navigasyondan geçmez. **Harita/rota servisi çökse bile uyarılar sürmeli.**
- Açık kararlar arayüz arkasında durur. Uygulama seçimi yalnızca `AppContainer`'da yapılır:
  `InferenceEngine` (LiteRT/ONNX), `Detector` (YOLO11n/YOLO26n/MobileNet SSD),
  `DepthProvider` (DAv2 Small birincil, ARCore isteğe bağlı), `RouteProvider`
  (Google Routes/Mapbox), `TransitDataSource`.
- ARCore desteklenmeyen cihazda uygulama bozulmamalı: manifest "AR Optional",
  önce `availability()` sorulur, ARCore sınıfları `:perception-arcore` dışına sızmaz.
- `Frame`, CameraX tiplerine bağlı olmamalı (kayıtlı veriyle benchmark tekrar oynatma için).

## Güvenlik ilkeleri (en önemli bölüm)

1. **Güvenli varsayılan:** Emin değilsek yön önerilmez, `Guidance.StopAndScan` üretilir
   ("dur ve çevreyi tara"). Düşük güven, derinlik yok, kamera yok veya hat gecikmesi = StopAndScan.
2. **Zamansal tutarlılık:** Tek karelik tespit doğrudan yön komutuna dönüşmez. Engel birkaç
   kare boyunca tutarlı görülmeli.
3. **Mesafe uydurulmaz:** Güvenilir değilse `Meters?` null döner.
4. **Kritik uyarılar düşük gecikmeli:** Önceden kayıtlı kısa sesler (`AlertCuePlayer`,
   SoundPool) önce çalınır, ayrıntıyı TTS sonra söyler. Kritik TTS `QUEUE_FLUSH` ile keser.
5. **Gecikme hedefi:** Uyarı P95 < 250 ms. Debug kaydı analiz callback'inden ses isteğine kadar olan süreyi ölçer (`FRAME_ANALYSIS_STARTED` → `AUDIO_REQUESTED`).
   Ortalama değil kötü durum ölçülür. Performans iddiası ancak ölçümle yapılır.
6. **Algılama tamamen cihaz üzerinde.** Harita, rota ve ESHOT verisi internet kullanabilir.
7. En kritik metrik **false-safe rate**: engel varken "temiz" demek. Değişiklikler bunu artırmamalı.

## Kodlama kuralları

- Kotlin, Jetpack Compose, Coroutines + Flow. Kalıcı veri için Room + DataStore. OCR için ML Kit (paketli model).
- Kaynak klasörü `src/main/kotlin`. Paket kökü `com.gormeasistani.<modül>`.
- AGP 9 "built-in Kotlin" kullanılıyor: `org.jetbrains.kotlin.android` eklentisi **eklenmez**,
  `kotlinOptions` yerine `kotlin { compilerOptions { } }` yazılır. Compose için `kotlin-compose` eklentisi.
- Tüm sürümler `android/gradle/libs.versions.toml` içinde. Yeni bağımlılığın sürümü
  tahmin edilmez, resmî kaynaktan (Google Maven, Maven Central, sürüm notları) doğrulanır.
- Bağımlılık enjeksiyonu elle yapılır (`AppContainer`). Hilt yok.
- Kullanıcıya dönük metinler Türkçe ve `strings.xml`'de. Kod tanımlayıcıları İngilizce, yorumlar Türkçe.
- Erişilebilirlik: her etkileşimli öğe TalkBack ile okunabilir olmalı, dokunma alanı ≥ 48 dp
  (ana eylemler 72 dp).
- Saf mantık (risk, takip, istatistik) mümkünse `:core`'da ya da Android API'si kullanmayan
  sınıflarda tutulur ve JVM unit testi yazılır.

## Yapılmayacaklar

- Model ağırlığı (`.pt`, `.onnx`, `.tflite`), büyük veri seti, keystore commit'lenmez.
- API anahtarı koda yazılmaz. Anahtarlar `local.properties` veya `secrets.properties`'e
  konur (ikisi de git'e girmez).
- YOLO/derinlik modeli benchmark tamamlanmadan uygulamaya gömülmez.
- `main`'e doğrudan push yapılmaz. Branch açılır, ardından PR.

## Ekip

- Android (UI, ses, navigasyon, ESHOT): Ada
- Model araştırma, export, benchmark (`ml/`): ekip arkadaşı
- Test cihazları: Samsung Galaxy Tab A9+ (tablet) ve bir Android telefon (model henüz belli değil).
