# Görme Asistanı

Görme engelli kullanıcılar için geliştirilen Android toplu taşıma asistanı bitirme projesi.
Hedef yolculuk akışı; durağa yürüme sırasında engel uyarısı, ESHOT hat numarasını
okuma, durak takibi ve sesli iniş bildirimidir. Bu akışın tamamı henüz uçtan uca doğrulanmadı.

**Güncel durum — 25 Aralık 2026:** Çalışma, danışman kararıyla mevcut **Adım Lab**
üzerinde tek semantik segmentasyon modeli + derinlik + GPS + ses prototipine odaklanıyor.
Güncel kod `main` dalındadır. **Prototip bağımsız ve güvenli yürüyüş için doğrulanmış değildir.**

## Bu aşamada ne geliştiriliyor?

- Canlı semantik model **PP Vistas, SANPO 7. tur** ([ADR 0014](docs/adr/0014-canli-zemin-modeli-pp-vistas.md)). Diğer modeller karşılaştırma araçlarında korunuyor.
- Kamera ve model işlemleri cihaz üzerinde yürütülüyor. ARCore derinliği, geometrik tehlike değerlendirmesi, GPS rota takibi ve Türkçe ses hattı mevcut.
- Eksik semantik kanıt belirsizlik olarak ele alınıyor. Doğrulanmamış derinlikten **kaçınma yönü, geçiş önerisi, mesafe ve çarpışmaya kalan süre** üretilmesi uygulama çıkışında kapalı; nitel kritik uyarılar korunuyor.
- GPS, derinlik karesi beklemeden güncelleniyor. Kodda kritik uyarı konuşması rota konuşmasına öncelikli.
- Ayrı nesne modeli/V3 entegrasyonu durduruldu. Yeni uygulama veya eğitim başlatılmıyor; ana `android/` uygulaması ve önceki deneyler korunuyor.

- **0.9.5 denemeleri** (engel uyarısı, rota ve tarama, AR derinlik testi) geliştirici araçlarında, onayla açılan ayrı ekranlardır. Deneyseldir, düzeltilmiş tarama cihazda henüz sınanmadı.

Ekip için başlangıç noktası: [0.9.5 devam notu](docs/DEVAM-0.9.5.md).
Kapsam ve gerekçe: [ADR 0012](docs/adr/0012-semantik-derinlik-yaya-prototipi.md).

## Tamamlananlar ve doğrulama düzeyi

| Alan | Mevcut kanıt | Sınır |
|---|---|---|
| Güncel prototip kodu | Tek canlı model, güvenlik kapısı, bağımsız GPS güncellemesi, ses önceliği ve ARCore filtre tanıları eklendi. | Yeni kodun fiziksel cihaz doğrulaması tamamlanmadı. |
| Yerel testler | 104 çekirdek + 31 uygulama JVM testi ve 22 Python rapor testi başarılı. | Otomatik testler saha güvenliğini kanıtlamaz. |
| Derleme ve statik kontrol | Debug ve cihaz test APK'ları üretildi; model dosyası denetimi geçti. Lint: 0 hata, 20 uyarı. | Test APK'sının üretilmesi, cihaz testlerinin çalıştığı anlamına gelmez. |
| Semantik model değerlendirmesi | YOLO 7 için 1.870 doğrulama karesinde mIoU %53,27; 419 stres karesinde %25,48. | Stres başarımı düşük; bu değerler engel algılama veya güvenli yürüyüş başarımı değildir. |
| Tablette canlı temel ölçüm | Kurulu **0.7 sürümünde** YOLO: 6,51 maske/sn, toplam işlem P95 116,90 ms. | Güncel kodun performansı ve fiziksel ses uyarı gecikmesi değildir. |
| Derinlik denemesi | 0.7 sürümünde kullanılabilir nokta sıfırdı. Nedeni bulundu: SM-X210'da güven görüntüsü farklı zaman damgası taşıyor, birebir eşitlik kuralı dolu kareleri atıyordu. Deneme ekranlarında düzeltildi ve cihazda derinlik alındı. | Normal saha ve yönlendirme modlarında eski kural sürüyor. Mesafe doğruluğu yalnız birkaç yüzeyde ölçüldü. |

Ölçüm koşulları, test komutları ve sınırlar: [güncel prototip raporu](benchmark/results/semantik-yaya-prototipi-2026-12-24.md).
Model karşılaştırmaları: [SANPO sonuçları](docs/results/sanpo/dort_model.md).

## Eksikler ve sıradaki işler

1. **Cihaz testi:** Tablette birleştirmeden önceki 0.9.5 kurulu. `main`'deki birleşik sürüm kurulup iki cihaz testi ve kısa tarama denemesi yapılmalı. APK aynı anahtarla imzalanmalı, yoksa güncelleme reddedilir.
2. **Güvenilir derinlik:** Zaman damgası düzeltmesi normal modlara, ölçümle doğrulanarak taşınmalı. 0,5 / 1 / 2 / 3 / 5 metre fiziksel referansla mesafe doğrulanmalı. Bu tamamlanana kadar kaçınma yönü ve mesafe anonsu kapalı kalmalı.
3. **Etiketli saha değerlendirmesi:** Engel kaçırma, yanlış uyarı ve **false-safe rate** (engel varken güvenli/temiz kabul etme oranı) ölçülmeli. SANPO'nun sekiz yüzey sınıfı insan, araç, direk ve çukuru ayrı sınıflar olarak tanımaz; bunların eksiksiz algılandığı iddia edilmiyor.
4. **Uçtan uca gecikme ve dayanıklılık:** Fiziksel ses başlangıcı, kamera/ağ kaybı, rota sırasında kritik ses önceliği ve 15–30 dakikalık termal kararlılık sınanmalı. **10 FPS ve P95 uyarı gecikmesi <250 ms hedefleri karşılandı denemez.**
5. **Erişilebilirlik ve yolculuk:** Güncel prototipte gerçek cihaz/TalkBack ve Türkçe ses doğrulaması; ardından toplu taşıma yolculuğunun uçtan uca değerlendirmesi bekliyor.

## Toplu taşıma hedefinin durumu

Aşağıdaki çalışmalar ana `android/` uygulamasındadır; güncel Adım Lab prototipiyle
birleştirilmiş ve doğrulanmış tek bir yolculuk akışı oluşturmaz.

| Yolculuk adımı | Durum |
|---|---|
| Durağa yürüme | Rota modülü ve sözleşmesi mevcut; ana uygulamada canlı rota doğrulaması bekliyor. |
| Yürürken engel uyarısı | Cihaz içi algılama ve ses hattı mevcut; etiketli saha başarımı ve fiziksel P95 ses gecikmesi doğrulanmadı. |
| ESHOT hat numarası okuma | Fotoğraf üzerinden ML Kit OCR pilotu mevcut; canlı kamera OCR'ı ve gerçek tabela değerlendirmesi bekliyor. |
| Durak takibi ve iniş bildirimi | 619 Seyrek → Ulukent için deneysel GPS takip ve ses kodu mevcut. Ana menüden başlatılamıyor; gerçek yolculuk doğrulaması bekliyor. |

Ayrıntılar ve geçmiş kayıtlar: [proje durum belgesi](docs/README.md).

## Depoda nereden başlanmalı?

| Konum | İçerik |
|---|---|
| [`app/`](app/) ve [`core/`](core/) | **Güncel Adım Lab prototipi:** Android arayüzü/algılama adaptörleri ve bağımsız karar mantığı |
| [`android/`](android/) | Korunan ana toplu taşıma uygulaması; ayrı Gradle projesi |
| [`tools/`](tools/) | Cihaz kontrolü, oturum raporu ve değerlendirme araçları |
| [`sanpo_colab/`](sanpo_colab/) ve [`ml/`](ml/) | Önceki model araştırmaları, eğitim ve değerlendirme araçları; yeni eğitim bu aşamada kapsam dışı |
| [`benchmark/results/`](benchmark/results/) | Ölçüm koşulları, sonuçlar ve doğrulama sınırları |
| [`docs/adr/`](docs/adr/) | Mimari ve kapsam kararları; güncel prototip kararı ADR 0012 |

## Yeniden üretme

Adım Lab için depo kökü Android Studio'da açılır; mevcut yapı **JDK 21, SDK 36,
AGP 8.11.1 ve Gradle 8.14.1** kullanır. Ana `android/` projesinin Gradle düzeni ayrıdır.
Model dosyaları Git'te bulunmaz; klonlama tek başına çalışır APK üretmeye yetmez.
Gerekli dosya ve hash sözleşmeleri [uygulama derlemesinde](app/build.gradle.kts),
ayrıntılı ortam ve test komutları [doğrulama raporunda](benchmark/results/semantik-yaya-prototipi-2026-12-24.md) yer alır.

JDK 21 ve yerel SDK/model dosyaları hazırken, PowerShell'de:

```powershell
cd android
..\gradlew.bat -p .. :core:test :app:testDebugUnitTest :app:checkModels :app:assembleDebug :app:lintDebug
cd ..
python -m pip install -r tools/requirements.txt
python -m unittest discover -s tools -p test_review.py
```

Boşluk içeren Windows kullanıcı yolunda Robolectric için kullanılan yerel önbellek
ayarı raporda açıklanır. [Adım Lab eski sürüm rehberi](ADIM_LAB.md) ve
[mimari belgesi](docs/MIMARI.md) tarihsel ayrıntılar içerir; eski model/yön
varsayılanları yerine güncel ADR 0012 esas alınmalıdır.

API anahtarları, imza anahtarları, model ağırlıkları, APK'lar ve ham kişisel kayıtlar
commit edilmez. Değişiklikler dal ve PR üzerinden yürütülür.
