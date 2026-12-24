# Ana ürün algılama entegrasyonu — ilk kod aşaması

Tarih: 24 Aralık 2026. Başlangıç: `c42640c`.
Dal: `codex/urun-algilama-birlestirme`.
Ürün: `android/`; Adım Lab araştırma uygulaması olarak korundu.
**Öncelikli çift model hattı henüz gerçek model/cihazda doğrulanmış değildir.**

## Tamamlanan değişiklikler

- Aynı `Frame` üzerinden mevcut YOLO + tek semantik model CPU hattı.
  PP/YOLO SANPO aday adaptörü Adım Lab `Engine` sözleşmesini kullanır:
  doğrulanmış dosya özeti, RGB/ImageNet letterbox, FLOAT NCHW giriş,
  INT32 SANPO çıkış, dik kaynak görüntüye ters koordinat dönüşümü.
- Eksik/bozuk/yanlış kare veya boyuttaki maske karar motoruna geçmez.
  Alt orta koridorda yol, bilinmeyen, geçit, bordür, arazi veya merdiven
  ek veto üretir. Kaldırım/patika yürüme izni değildir.
- Boş/düşük güvenli nesne sonucu `Clear` üretmez. Mevcut zamansal engel
  geçmişi korundu. Tekrarlanan/geri giden/gelecek ve yaş sınırını aşan kareler
  reddedilir. Tek işçi ve `conflate` ile bekleyen en yeni kare korunur.
- ARCore tracking/failure ve derinlik akışı durumları ayrı JSONL olaylarıdır.
  NOT_YET_AVAILABLE, TIMESTAMP_MISMATCH, NO_VALID_SAMPLES ve MATCHED ayrılır;
  geçerli grid örnek sayısı kaydedilir. Destek sorgusu mevcut ayrı sorgudur.
  150 ms ARCore RGB gönderim sınırı kaldırıldı; elde edilen FPS ölçülmedi.
- ARCore/DAv2 fiziksel mesafe doğrulaması yokken sesli metre/risk yetkisi
  kapalıdır. Güvenilir mesafe yokluğunda StopAndScan korunur. Aktif kaçınma yoktur.
- Mevcut kritik ses önceliği ve anons tekrar filtresi korundu.
  Release geliştirici araçları/model seçimi gizlendi; dokunma ölçüleri korunur.
- Semantik süre aşamaları JSONL şemasına ve Python özetine eklendi.
  Yeni bağımlılık, model ağırlığı veya başka uygulama projesi eklenmedi.

## Çalıştırılan doğrulama

Son toplu koşuda aşağıdaki JVM görevlerinin tamamı `--rerun` ile çalıştırıldı.
Sayılar ilgili görevlerin XML raporlarından alındı; başka flavor'ın eski
raporları toplama dahil edilmedi.

| Görev | Başarılı test |
|---|---:|
| `:core:test` | 13 |
| `:audio:testDebugUnitTest` | 34 |
| `:perception:testDebugUnitTest` | 53 |
| `:perception-arcore:testDebugUnitTest` | 16 |
| `:transit:testDebugUnitTest` | 16 |
| `:app:testBitirmeDebugUnitTest` | 6 |
| **Toplam JVM** | **138** |
| Python gecikme raporu testleri | 13 |

Yeni 10 `SemanticPipelineTest`, canlı ve replay yolunu sahte modellerle sınar:
aynı kare nesnesi, eksik model, yanlış damga/boyut, semantik veto, çıkarım
hatası, çıkarım sırasında yaş aşımı, monotonluk, gelecek kare, 90° boyut
eşlemesi ve meşgul işçide yalnız ilk/en yeni kareyi işleme.
ARCore'a geçerli örnek sayısını veri varlığından ayıran bir test eklendi.
Risk testlerinde önceki üç `Clear` beklentisi yeni güvenli davranışa güncellendi.
İlk koşuda bu üç eski beklenti başarısızdı; güncelleme sonrası tümü geçti.
Ses testleri meşgul konuşmayı kesen kritik uyarıyı ve 15 saniye tekrar
filtresini sınar; bu gerçek rota servisi veya fiziksel ses çıkışı testi değildir.

```powershell
# android/ içinde
.\gradlew.bat :core:test --rerun :audio:testDebugUnitTest --rerun :perception:testDebugUnitTest --rerun :perception-arcore:testDebugUnitTest --rerun :transit:testDebugUnitTest --rerun :app:testBitirmeDebugUnitTest --rerun :app:assembleBitirmeDebug :app:compileTubitakDebugKotlin :app:compileBitirmeReleaseKotlin :app:lintBitirmeDebug --console=plain
# depo kökünde
python -m unittest discover -s benchmark -p test_summarize_latency.py
```

Sonuç: BUILD SUCCESSFUL. Bitirme Debug APK üretildi; TÜBİTAK Debug ve Bitirme
Release Kotlin derlendi. Lint: 0 hata, 26 uyarı; uyarısız olduğu iddia edilmez.
`git diff --check` geçti. Android testleri `android/` içinde çalıştırıldı.
Adım Lab dosyaları ve bağımlılıkları değiştirilmedi; testleri bu aşamada tekrarlanmadı.

## Gerçek ölçümler

**Bu aşamada yeni cihaz ölçümü yok.** `adb devices -l` listesi boştu.
Aşağıdakiler önceki [tablet raporundaki](adim-lab-tablet-2026-12-24.md)
gerçek gözlemlerdir; bu kodun performans sonucu değildir:

| Gözlem | Değer | Sınır |
|---|---|---|
| Aynı 70 karede YOLO26n-sem toplam P95 | 78,02 ms | Tek model replay; kamera/ses hariç |
| Aynı 70 karede PP-MobileSeg-Tiny toplam P95 | 82,78 ms | Tek model replay; etiket yok |
| ARCore derinlik | 244/244 örnekte geçerli nokta yok | Yalnız bu oturum; cihazın her koşulunu kanıtlamaz |
| Dört model replay en yüksek PSS / termal | 796 MiB / düzey 0 | Ortak kısa koşu; çift model ürüne ait değil |

False-safe, engel kaçırma, yol→kaldırım oranı, birleşik canlı FPS, P95 uyarı
gecikmesi ve uzun süreli bellek/termal davranış **ölçülmedi**. Hedefler ≥10 FPS
ve P95 <250 ms olarak kalır. Sürekli StopAndScan ile `Clear` üretmemek,
ölçülmüş sıfır false-safe veya kullanılabilir ürün başarısı olarak sunulamaz.

## Model ve veri engelleri

Beklenen iki dosya bu çalışma kopyasında bulunmuyor:

| Aday | Dosya | Beklenen SHA-256 |
|---|---|---|
| PP | `pp-sanpo-e03.onnx` | `24f53a7007565befc24712213e4f78279aa8ce0db85317ab4b63593423b76943` |
| YOLO | `yolo-sanpo-e07.onnx` | `86c9c3d9e8832737d356bbc251cc6d21d2fc2f93e0012f05852d9086cc12e50f` |

Yereldeki eski `pp-tiny.onnx`/`yolo26n-sem.onnx` farklı modeldir ve yerine
kullanılmadı. Dosyalar ekipteki doğrulanmış export'tan alınarak Git dışında
`android/model-assets/` içine konabilir; özel dizin için mevcut
`-PperceptionModelAssetsDir=<dizin>` kullanılabilir. Debug aday derlemesi:

```powershell
# android/ içinde, gerçek dosya hazır olduktan sonra
.\gradlew.bat :app:assembleBitirmeDebug -PsemanticCandidate=PP
# Aynı etiketli veri ve başlangıç koşullarında ayrı koşu:
.\gradlew.bat :app:assembleBitirmeDebug -PsemanticCandidate=YOLO
```

Bu aday komutları gerçek dosya eksik olduğundan çalıştırılmadı; normal derleme
`none` kullanır. Seçilen dosya yoksa runtime hata kaydı ve StopAndScan beklenir.
Release aday seçimini kabul etmez (`none`). Üretim modeli seçilmedi.
Adaptörün gerçek ONNX çalıştırması, piksel/rotasyon ve export eşdeğerliği bekliyor.
Ortak insan etiketli kamera doğrulama seti bu aşamada mevcut değildir.

V3 ayrı dalı `origin/codex/v3-nesne-bileseni-pr` (`ad327f7`) incelendi.
Manifest altı sınıfı ve `[1,3,640,640] → [1,300,6]` sözleşmesini tanımlar.
Rapor iki görüntüde PyTorch/ONNX eşleşmesi ve bir emülatör native testini
belgeliyor; bu oturumda tekrarlanmadı. Etiketli sınıf başarısı, kaynak
en-boy oranlarında ön işleme, çift model cihaz benchmark'ı eksik olduğu için
V3 seçilmedi. [Mevcut PR #32](https://github.com/AdaaAy/gorme_engelli_asistani/pull/32)
ve ön sürüm dağıtımı korunur; çalışmalar silinmedi.

## Fiziksel cihazda tamamlanması gerekenler

1. Şarjlı cihazda aynı insan etiketli kareler ve sahne sırasıyla iki adayı
   karşılaştır. Maskede yol→kaldırım = kaldırım tahmin edilen gerçek yol
   pikselleri / tüm gerçek yol pikselleri. Etiketleri çoğunluk maskesinden türetme.
2. Aynı sahneleri YOLO nesne + her semantik adayla ayrı canlı çalıştır.
   Yanlış güvenli karar, kaçırılan engel ve durma süresi/karar kapsamını;
   FPS, JSONL ses isteği P95'i, fiziksel ses başlangıcı, bellek ve 15–30 dakika
   termal davranışı birlikte kaydet. Hız farkı tek başına model seçtirmez.
3. ARCore desteği, tracking/failure ve geçerli derinlik akışını ayrı incele.
   0,5/1/2/3/5 m fiziksel referansla hata/boş veri oranını ölç. DAv2 çıktılarını
   kalibrasyon olmadan metre sayma. Güvenilir sonuç yoksa destekli başka cihaz
   veya kalibre/hizalı/zaman eşli ToF gerekir; StopAndScan kapatılmaz.
4. Kamera kapatma, tracking/derinlik kaybı, yavaş çıkarım ve ağ kesintisini
   dene. Kritik engel sesini rota konuşması sırasında fiziksel olarak ölç;
   TalkBack ve dokunma alanlarını cihazda doğrula.
5. Öncelikli hat doğrulandıktan sonra Adım Lab GPS/RouteService parçalarını
   `navigation.RouteProvider` üzerinden uyarla ve hedef durak→rota→kamera→
   Türkçe uyarı→varış akışını tamamla. Bu akış bu PR'da tamamlanmadı.

Mimari gerekçe ve WalkWithMe inceleme sınırları: [ADR 0011](../../docs/adr/0011-tek-urun-ve-guvenli-algilama.md).
