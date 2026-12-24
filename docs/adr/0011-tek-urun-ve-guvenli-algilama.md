# 0011 — Tek ürün uygulaması ve doğrulama kapılı algılama

Tarih: 24 Aralık 2026. Durum: altyapı uygulandı; model ve cihaz doğrulaması bekliyor.

Güncel prototip önceliğinde yerine geçen karar: [ADR 0012](0012-semantik-derinlik-yaya-prototipi.md).
Ayrı nesne + semantik entegrasyonu durduruldu; bu aşamanın kodu ve gerekçesi korunur.

Bu tarihsel çalışmanın kaynak kodu [önceki dalda](https://github.com/AdaaAy/gorme_engelli_asistani/tree/codex/urun-algilama-birlestirme) korunur; güncel prototip dalı bu entegrasyona bağımlı değildir.

## Bağlam

Ürün tabanı `android/` olarak korunur. Kökteki `app/` ve `core/` Adım Lab
araştırma/benchmark uygulamasıdır. Önceki dallar, deneyler ve sonuçlar korunur.
24 Aralık tablet kaydı PP ve YOLO semantik adaylarının hızını karşılaştırdı;
etiketli doğruluk ölçmedi. 244 ARCore örneğinde kullanılabilir derinlik yoktu.

WalkWithMe [sitesi](https://senior.ceng.metu.edu.tr/2026/WalkWithMe/) ve
[posteri](https://senior.ceng.metu.edu.tr/2026/mainpage/posters/WalkWithMe-poster.pdf)
incelendi. Site tarayıcı metin çıkarımında okunabilir içerik vermedi. Poster
kamera, mikrofon ve GPS girdisini; Vosk, MiDaS ve ToF bileşenlerini; navigasyon
mantığı ve ses/titreşim geri bildirimini tanımlıyor. Risk değerlendirme,
derinlik kalibrasyonu, eşzamanlama, kaynak kodu ve ölçülmüş başarı ayrıntısı
vermiyor. Bu nedenle yalnız modül ayrımı açısından referanstır.

## Karar

- Mevcut CameraX veya ortak ARCore kaynağından tek `Frame` kullanılır.
  YOLO nesne ve tek semantik model aynı kareyi seri işler. `conflate` meşgul
  işçinin arkasında yalnız en yeni kareyi tutar. İkinci kamera/kuyruk yoktur.
- ONNX Runtime korunur. Adım Lab `Engine` CPU ön/son işleme sözleşmesi ana
  modüle uyarlandı; Adım Lab uygulama modülüne bağımlılık eklenmedi.
  Semantik sözleşme FLOAT `[1,3,288,512]`, ImageNet normalizasyonu,
  114 RGB letterbox ve INT32 `[1,288,512]` SANPO sınıflarıdır.
  Maske padding'den çıkarılıp nesne kutularıyla aynı dik görüntü alanına taşınır.
- PP ve YOLO adayları dosya özeti, tensor tipi/boyutu ve etiket aralığıyla
  denetlenir. `-PsemanticCandidate=PP` veya `YOLO` yalnız debug derlemesinde
  kullanılır. Varsayılan `none`; release `none` olarak sabittir.
  Bu ayar model onayı değildir. Seçilen dosya `android/model-assets/` içinde
  olmalıdır; mevcut `perceptionModelAssetsDir` ile başka dizin kullanılabilir.
- Kare kimliği monoton zaman damgasıdır. Tekrarlanan, geriye giden, gelecekteki,
  eski kareler; başka kareye veya görüntü boyutuna ait semantik sonuçlar reddedilir.
  Modelden sonra da 250 ms yaş sınırı denetlenir. Bu sınır P95 başarısı değildir.
- Ortak risk kararında semantik sonuç ek bir veto kapısıdır: alt orta görüntüde
  yalnız kaldırım/kaplamalı patika adayı kabul edilir. Diğer sınıflar, eksik model
  veya bozuk sonuç StopAndScan üretir. Bu koridor ve tüm piksel koşulu henüz
  saha doğrulaması olmayan, muhafazakâr araştırma kuralıdır; ölçümle ayarlanmalıdır.
  Maske engel mesafesi sağlamaz ve tek başına yürüme izni vermez.
- `TemporalRiskAssessor` boş/düşük güvenli tespitten `Clear` üretmez.
  Tutarlı engel için mevcut çok kareli geçmiş korunur. Güvenilir derinlik yoksa
  StopAndScan sürer. Aktif sağa/sola kaçınma komutu eklenmez.
- ADR 0007'nin ortak ARCore kamerası korunur; **derinliği otomatik olarak
  sesli metre bilgisine yetkilendiren davranışı bu karar sınırlar**.
  `depthValidatedForGuidance=false`: ARCore ve DAv2 mesafesi fiziksel doğrulama
  tamamlanana kadar ürün risk/anons kararında kullanılmaz. DAv2 yalnız debug
  tanısıdır. Release varsayılanı CameraX ve derinlik hesabı kapalıdır.
- ARCore destek sorgusu, tracking/failure durumu ve derinlik örnek sayısı ayrı
  tutulur. RGB/derinlik damga uyuşmazlığı ile henüz veri olmaması ayrıştırılır.
  ARCore kaynak kodundaki 150 ms gönderim aralığı kaldırıldı: önceki sınır
  en fazla 6,67 kare/sn idi. Bu değişiklik 10 FPS elde edildiği anlamına gelmez.
- Ses yolunun rota/ağdan bağımsızlığı, kritik ses önceliği ve mevcut 15 saniye
  durma hatırlatma filtresi korunur. Normal release ekranda geliştirici araçları
  ve model seçimi gösterilmez. Yeni framework/bağımlılık eklenmez.

## Sınırlar ve sonraki kapı

Beklenen SANPO PP/YOLO dosyaları yerelde yoktur; eski `pp-tiny.onnx` ve
`yolo26n-sem.onnx` yerine geçmez. Gerçek çift çıkarım, doğruluk ve canlı performans
doğrulanmadı. Varsayılan APK bu aşamada yürüyüş rehberi değildir; StopAndScan
üretmesi beklenir. Sürekli durma üzerinden sıfır false-safe elde etmek ürün
başarısı sayılamaz; kullanılabilirlik/durma süresi ve engel kaçırma da ölçülmelidir.

Kaggle V3'ün ayrı `origin/codex/v3-nesne-bileseni-pr` dalındaki `ad327f7`
raporu da incelendi: altı sınıf sözleşmesi, iki görüntüde PyTorch/ONNX
eşleşmesi ve bir emülatör native testi kayıtlıdır. Bu kontroller yeniden
çalıştırılmadı. Etiketli sınıf başarımı, çeşitli en-boy oranlarında Android
ön işleme, canlı çift model, cihaz gecikme ve false-safe doğrulaması hâlâ eksiktir.
Bu yüzden V3 ürün dedektörü olarak seçilmedi; mevcut bağımsız bileşen ve
ön sürüm dağıtımı korundu. PP/YOLO üretim seçimi de yapılmadı.
Güvenilir derinlik için destekli cihazda fiziksel mesafe deneyi veya kalibre,
kamera ile hizalı ve zaman eşlenmiş harici ToF gerekir; yalnız sensör eklemek yeterli değildir.

Adım Lab `Gps` ve `RouteService` incelendi. Yeniden kullanılabilir kısımlar:
izin/foreground konum yaşam döngüsü, monoton ve doğruluk denetimli konum,
sınırlı HTTPS istek/yanıtı, yaya rotası ayrıştırma ve başlangıç/hedef yakınlığı
denetimidir. Görsel odometri ve pusula birleştirmesi doğrudan taşınmamalıdır.
Hedef sağlayıcı `navigation.RouteProvider` olarak kalır. Kullanıcının öncelik
kuralı gereği çift model hattı cihazda doğrulanmadan rota/durağa varış akışına
geçilmedi; mevcut ESHOT OCR ve durak takibi yeniden geliştirilmedi.

Doğrulama ve engeller: [aşama raporu](https://github.com/AdaaAy/gorme_engelli_asistani/blob/codex/urun-algilama-birlestirme/benchmark/results/urun-algilama-entegrasyonu-2026-12-24.md).

Numara notu: V3'ün ayrı dalındaki ADR 0010 ile çakışmamak için 0011 kullanıldı.
