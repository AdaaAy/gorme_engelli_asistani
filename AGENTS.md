# Proje çalışma kuralları

Güncel prototip aşaması: Adım Lab (`app/`, `core/`)
üzerinde tek semantik segmentasyon + derinlik + GPS + ses geliştirilir
(ADR 0012). Ayrı nesne modeli/V3 entegrasyonu durduruldu; yalnız nesne adı söyleyen ve yürüyen insan için bip ekleyen YOLO26n istisnadır (ADR 0022, 0023). Ana `android/`
uygulaması ve önceki deneyler korunur; yeni uygulama veya eğitim başlatılmaz.

Bu depo, görme engelli kullanıcılar için Android yürüyüş ve yolculuk asistanıdır. Güncel iş, yürürken engel uyarısı ve GPS rota tarifidir. ESHOT'a özel hat numarası okuma, ESHOT verisi ve 619 durak takibi kapsam dışıdır (ADR 0013). Kapsam kararları `docs/adr/` içindedir. Ayrıntılı mimari ve güvenlik kuralları için `CLAUDE.md` geçerlidir.

## Yapı ve önemli dosyalar

- `android/` ana Gradle projesidir. `android/settings.gradle.kts` modülleri, `android/gradle/libs.versions.toml` bağımlılık sürümlerini tanımlar.
- `android/core/` ortak modelleri, `Guidance` ve gecikme metriklerini içerir. `android/perception/` kamera, algılama hattı ve risk kararlarını, `android/perception-arcore/` isteğe bağlı ARCore ölçümünü içerir.
- `android/audio/` TTS ve uyarı seslerini, `android/navigation/` rota sözleşmesini içerir. `android/app/` arayüzü ve modüller arası bağlantıları kurar. Sağlayıcı seçimi `android/app/src/main/kotlin/com/gormeasistani/AppContainer.kt` içindedir.
- `ml/` model araştırması ve değerlendirmesi, `benchmark/` ortak metrikler ve sonuç şablonları, `docs/adr/` mimari kararlar içindir. `ml/vision-prototype/` bağımsız araştırma prototipidir. Ana Android uygulamasıyla entegrasyonu varsayma.

## Mimari ve güvenlik

- `:perception` ve `:navigation` birbirine bağımlı olmasın. Engel uyarısı `perception → app → audio` yoluyla, rota ve ağ servislerinden bağımsız ilerlesin. Algılama cihaz üzerinde çalışsın.
- KameraX tiplerini ortak `Frame` modeline taşımadan algılama sözleşmelerine sızdırma. ARCore'u isteğe bağlı tut ve kullanmadan önce desteğini sorgula.
- Belirsiz algı, güvenilmez mesafe, kamera kaybı veya gecikmede yön önermek yerine `Guidance.StopAndScan` üret. Tek kareye dayanarak yön kararı verme ve güvenilir olmayan mesafeyi sayıya çevirme. `false-safe rate` ve P95 uyarı gecikmesini ölçmeden başarı iddiasında bulunma.

## Kod ve çalışma biçimi

- Kotlin, Jetpack Compose, Coroutines/Flow ve mevcut elle bağımlılık enjeksiyonunu kullan. AGP 9'un yerleşik Kotlin düzenini ve sürüm kataloğunu izle. Kullanıcı metinleri Türkçe `strings.xml` kaynaklarında olsun. Etkileşimler TalkBack ile kullanılabilir ve dokunma alanları en az 48 dp olsun.
- Görevle ilgili dosyaları ve doğrudan bağımlılıklarını incele. Gereksiz depo taraması, tekrar analiz ve ilgisiz değişikliklerden kaçın. Mevcut mantığı yeniden kullan, amaca yetecek en küçük kod değişikliğini yap.
- Testi değişen modülden başlayarak seç. Android komutlarını `android/` içinde çalıştır. Doğrulanmamış işlevi çalışır diye sunma.
- Model ağırlığı, büyük veri seti, APK, keystore ve gizli bilgileri commit'leme. Önemli mimari kararları ADR ile kaydet. Çalışmayı dal ve PR üzerinden yürüt.
- Özellik durumu, mimari karar veya ölçüm sonucu değişirse ilgili belgeyi aynı PR'da güncelle. Proje durumunu `docs/README.md`, karar gerekçesini `docs/adr/`, ölçüm sonuçlarını `benchmark/results/` altında tut. Cihaz gözlemlerini ve bekleyen doğrulamaları açıkça belirt.
- Kullanıcıya kısa, açık Türkçe yanıt ver. Yapılan değişikliği, çalıştırılan doğrulamayı ve kalan önemli sınırı belirt.
