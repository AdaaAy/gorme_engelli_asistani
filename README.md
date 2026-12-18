# Görme Asistanı

Görme engelli kullanıcılar için Android toplu taşıma asistanı. Proje durağa yürürken
engel uyarısı, ESHOT hat numarasını okuma, durak takibi ve sesli iniş bildirimini kapsar.

Ana uygulamada cihaz üzerinde ONNX algılama ve sesli engel uyarısı var.
Özelliklerin doğrulama durumunu ve sıradaki işleri [proje dokümantasyonundan](docs/README.md)
takip edin.

## Klasörler

| Klasör | İçerik |
|---|---|
| [`android/`](android/) | Android uygulaması (Kotlin, Jetpack Compose, CameraX), çok modüllü Gradle projesi |
| [`ml/`](ml/) | Model araştırması, export ve masaüstü değerlendirme (Python) |
| [`benchmark/`](benchmark/) | Ortak test seti tanımı, metrikler, sonuç şablonları |
| [`docs/`](docs/README.md) | Güncel proje durumu ve mimari karar kayıtlarına bağlantılar |
| [`CLAUDE.md`](CLAUDE.md) | Mimari kurallar, modül sınırları, güvenlik ilkeleri (ekip + yapay zekâ asistanı için) |

## Android kurulumu

1. **Android Studio**'nun güncel kararlı sürümünü kurun: <https://developer.android.com/studio>.
   JDK ayrıca kurmanız gerekmez, Android Studio kendi JDK'sıyla gelir.
2. Android Studio'da **`android/` klasörünü** açın (repo kökünü değil).
3. İlk açılışta Gradle eşitlemesi gerekli dosyaları indirir. SDK Manager eksik bileşen
   isterse **Android SDK Platform 37** ve **Build-Tools 36+** kurun.
4. Tableti hazırlayın (Samsung Galaxy Tab A9+):
   - Ayarlar → Tablet hakkında → Yazılım bilgileri → **Yapım numarası**na 7 kez dokunun.
   - Ayarlar → Geliştirici seçenekleri → **USB hata ayıklama**yı açın.
   - USB ile bağlayın ve tabletteki "USB hata ayıklamaya izin ver?" sorusunu onaylayın.
5. Android Studio'da **Run ▶** düğmesine basın (veya terminalde aşağıdaki komutu çalıştırın).

```bash
cd android && ./gradlew installBitirmeDebug
```

6. **Türkçe ses kontrolü:** Ekranda "Türkçe ses verisi eksik" yazarsa tablette
   Ayarlar → Genel yönetim → Metin okuma çıkışı → tercih edilen motor → Türkçe ses paketini indirin.

Açılış ekranı **ARCore derinlik desteği**ni de gösterir. Bu bilgiyi
[ADR 0001](docs/adr/0001-derinlik-arcore-vs-depth-anything-v2.md)'e not edin.

### Testler

```bash
cd android && ./gradlew test
```

## Python (ml/) kurulumu

Python 3.12 önerilir.

```bash
cd ml && python -m venv .venv && .venv/Scripts/activate && pip install -r requirements.txt
```

(macOS/Linux'ta `source .venv/bin/activate`.) GPU için önce PyTorch'u
[pytorch.org](https://pytorch.org/get-started/locally/) komutuyla kurun. Ayrıntılar: [`ml/README.md`](ml/README.md).

## Gizli bilgiler ve büyük dosyalar

- API anahtarları (harita vb.) `android/local.properties` veya `android/secrets.properties`
  içine yazılır. İkisi de `.gitignore`'da. **Koda anahtar yazmayın.**
- Model ağırlıkları (`.pt`, `.onnx`, `.tflite`) ve veri setleri git'e girmez. Paylaşmak gerekirse
  GitHub Release asset'i veya Git LFS kullanılır (bkz. [`.gitattributes`](.gitattributes)).
- Keystore (`*.jks`, `*.keystore`) asla commit'lenmez.

## Çalışma akışı

`main` korunur. Her iş bir branch'te yapılır (`feature/...`, `ml/...`, `docs/...`), PR ile birleştirilir.

## Bulut

[Çevre Asistanı 0.11.0](bulut/README.md) bağımsız Android prototipidir. Uygulama içindeki Google haritası ve rota takibi geliştirilirken seçilen Gemini modeli görünür geçiş alanını değerlendirir. [Google Cloud kurulumu](bulut/API_SETUP.md) ile emülatörde canlı harita ve yaya rotası doğrulandı; cihazda ses ve GPS takibi bekliyor. Yürüyüş ve video denemelerinde uygulama model yanıtlarını, gecikmeleri ve seslendirme sonuçlarını kaydeder. [Deneme rehberi](bulut/TEST_PLAN.md) · [POCO doğrulaması](benchmark/results/bulut-0.11-poco.md)
