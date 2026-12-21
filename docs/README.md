# Görme Asistanı proje dokümantasyonu

Android uygulaması görme engelli kullanıcıların durağa yürümesini, doğru ESHOT
hattını bulmasını ve doğru durakta inmesini desteklemek için geliştiriliyor.
Kapsamın gerekçesi [ADR 0004](adr/0004-kapsam-toplu-tasima-asistani.md) içinde.

## Güncel durum

Robotics Live için yalnızca debug APK'da ayrı kamera deneyi eklendi.
[Kurulum ve kullanım](robotics-live.md), [karar ve sınırlar](adr/0009-robotics-live-debug-deneyi.md).
Bulut deneyi ana algılama ve ses akışına bağlı değildir. İlk tablet denemesinde
[üç tur metinsiz tamamlandı](../benchmark/results/robotics-live-2026-12-05.md).
Görüntü ve istemi tek turda gönderen güncelleme ile içerik kaydetmeyen mesaj
türü sayaçları eklendi. İkinci raporda her turda transkripsiyon alanı geldiği
görüldü; normal metin yoksa bu alanı gösteren düzeltme eklendi.
Güncel yanıtın canlı doğrulaması, TalkBack ve içerik doğruluğu bekliyor.

| Yolculuk adımı | Durum ve doğrulama | Sıradaki adım |
|---|---|---|
| Durağa yürüme | Rota sağlayıcısı için modül ve sözleşme var. Canlı rota doğrulaması bekliyor. | Bir güzergâhta durağa kadar yürüyüş akışını doğrula. |
| Yürürken engel uyarısı | Ana APK'da ONNX algılama var. Cihazda uyarı duyuldu. [Aşama ölçümünde](../benchmark/results/latency-phases-2026-11-18.md) en yavaş uyarılarda en çok süre kare beklemede geçti. Kamera kaynağına seçilmeyen kareleri de sayan ölçüm eklendi, cihaz doğrulaması bekliyor. | Kamera callback aralıklarıyla tespitin kare seçimini karşılaştır. Model ve sahne bilgisiyle yeniden ölç. Etiketli sahnelerde false-safe rate ölç. |
| ESHOT hat numarası okuma | Debug sürümlerine paketli ML Kit ile fotoğraf seçme, ham metin/sayı adayları, beklenen hatla değerlendirme ve JSONL dışa aktarma deneyi eklendi. Canlı OCR ve cihaz doğrulaması bekliyor. | [Fotoğraf pilot protokolüyle](../benchmark/eshot-fotograf-ocr-protokolu.md) 50–100 tabela görüntüsünde tam eşleşme, belirsizlik ve hataları ölç. |
| Durak takibi ve sesli iniş bildirimi | TÜBİTAK sürümünde 619 Seyrek → Ulukent için çevrimdışı durak/güzergâh kopyası, telefon GPS'i, sıralı takip ve sesli bildirim eklendi. [ADR 0008](adr/0008-deneysel-durak-takibi.md). Cihaz/yolculuk doğrulaması bekliyor. | Seçilen biniş durağından gerçek yolculukta konum, durak geçişleri ve bildirimleri kaydet. |

20 Kasım cihaz denemesinde kullanıcı art arda durma uyarıları bildirdi.
Kaydedilen bazı ses istekleri arasında 0,2–0,8 saniye vardı. Süren kesintide
neden değişiminin kısa aralıklarla acil anons üretmesi tekrar filtresiyle önlendi.
Önceki oturumun kapanışının yeni oturumun kamera kayıtçısını kaldırmasını
önlemek için kayıtçı bağlantısı atomik olarak güncellendi.
Kullanıcı sonraki denemede seslerin birbirini kesmediğini, tekrarların rahatsız
edici olduğunu ve derinlik sonucunun geç kaldığını bildirdi. Süren durma
uyarıları için hatırlatma aralığı 15 saniyeye çıkarıldı. İlk kesinti ve yeni kritik
engel anonsu hemen veriliyor. Debug ekrana derinlik hesabını açıp kapatan
karşılaştırma düğmesi eklendi. [İlk karşılaştırmada](../benchmark/results/depth-comparison-2026-11-20.md)
açık ve kapalı oturumlar kaydedildi. Süren uyarılarda yaklaşık 15 saniyelik
tekrar aralıkları görüldü. Sonraki kapalı oturum 91,9 saniye sürdü.
Kapalı hesapta model çıkarımı P95'i 153,9 ms'den 96,7 ms'ye düştü.
Ses isteği P95'inde iyileşme doğrulanmadı. Az ses örneği, kaydedilmeyen model
ve sahne koşulları ile ölçülmemiş false-safe rate değerlendirmeyi sınırlıyor.

G01 deney kaydı JSONL v2 ile standartlaştırıldı. Cihaz/derleme/model/kamera
bağlamı oturum başında, sahne koşulları debug deney dosyasından kaydediliyor.
Karar kimliği, StopAndScan ve anons filtresi nedenleri ile başarısız, yarım kalan
ve eşleşmeyen olay sayaçları eklendi. Karar kimliği akışa teslimden önce
atanıyor; iptalde ses katmanına ulaşmayan kararlar da raporlanıyor. Derinlik
çağrısının istisna ve boş sonuçları kare/sağlayıcı bilgisiyle kaydediliyor. [Deney protokolü](../benchmark/README.md)
kurulum ve rapor alanlarını açıklar. Yeni biçimin iki cihazda CameraX/ARCore
Logcat doğrulaması ve gerçek sahne ölçümleri bekliyor. Gecikme veya false-safe
rate iyileşmesi iddiası yoktur.

## Belge bağlantıları

COCO 2017 için [veri hazırlama pilotu](../ml/COCO.md) eklendi. Resmî train/val
ayrımıyla küçük bir YOLO kutu veri seti oluşturulur; 80 sınıf kimliği, kaynak
etiket özeti ve lisans bilgileri kaydedilir. Bu adım birleşik 32 hedefli model
eğitimini veya Android entegrasyonunu tamamlamaz. Eğitim, görsel etiket
incelemesi ve cihazda false-safe rate / P95 doğrulaması bekliyor.
[İlk pilotta](../benchmark/results/coco-pilot-2026-11-30.md) 200 eğitim / 50
doğrulama görüntüsü hazırlandı; tüm görüntü/etiket kontrolleri geçti.
Eğitimde 75, doğrulamada 58 sınıfın örneği var; kapsam henüz yeterli değil.

ARCore görüntü ve nesne mesafesi ana algılama akışına bağlandı.
Destek sorgusu başarılı cihazda derinlik seçeneği açıkken ortak ARCore akışı
kullanılır. Diğer durumda CameraX seçilir. [ADR 0007](adr/0007-arcore-ortak-kamera-ve-mesafe.md)
uygulamayı ve bekleyen mesafe doğrulamasını açıklar. Tablette ortak ARCore
akışının çalıştığı görüldü. İlk kontrolde bazı kareler 250 ms sınırını aştı.
Piksel okuma maliyetini azaltan düzenleme yapıldı. Bilinen mesafelerle
sayısal doğruluk, yaşam döngüsü geçişleri ve false-safe rate kontrolü bekliyor.

- [Kurulum ve ilk çalıştırma](../README.md)
- [Geliştirme görevleri ve önerilen iş bölümü](gelistirme-ve-dogrulama-plani.md)
- [Mimari karar kayıtları](adr/README.md)
- [Modül sınırları ve güvenlik ilkeleri](../CLAUDE.md)
- [Ölçüm protokolü ve sonuç şablonları](../benchmark/README.md)
- [TÜBİTAK 2209-A çalışma belgeleri](tubitak-2209a/00-kapsam-ve-acik-maddeler.md)

## Güncelleme düzeni

21 Kasım PR incelemesinde iki durum regresyon testleriyle düzeltildi.
Toparlanma sonrasında aynı kesinti yeniden oluştuğunda ilk uyarı tekrar
aralığını beklemeden veriliyor. Kayıtlı kare yolunda başka kareye ait
tespit reddediliyor ve eşleşmeyen derinlik risk kararından çıkarılıyor.

- Özelliği değiştiren PR'da ilgili satırı güncelle. Tamamlanan doğrulamaya bağlantı ver ve bekleyen cihaz denemesini belirt.
- Mimari karar değiştiğinde ADR'ye bağlamı, seçenekleri, gerekçeyi ve sonuçları yaz.
- Cihaz denemesinde cihazı, uygulama sürümünü, modeli, sahneyi, örnek sayısını ve sonucu kaydet. Ham kayıtları `benchmark/results/raw/`, paylaşılabilir özeti `benchmark/results/` altında tut.

COCO17 veri hazırlama pilotu 531 eğitim ve 151 doğrulama görüntüsüyle teknik doğrulamadan geçti. Görsel etiket denetimi ve bağımsız saha testi bekliyor. [Dağılım ve ortam raporu](../benchmark/results/coco17-2026-12-21.md).

WOTR kaynağının 13.928 görüntü XML etiketi denetlendi; COCO ile 23 sınıflı 837 görüntüden oluşan birleşik aday hazırlandı. Görsel etiket denetimi, lisans incelemesi ve saha testi bekliyor. [WOTR dağılımı ve birleştirme raporu](../benchmark/results/wotr-2026-12-21.md).

ROD kaynağının 24.326 görüntü/etiket kaydı denetlendi; COCO+WOTR ile 26 sınıflı 1.090 görüntüden oluşan aday hazırlandı. Açık rögar sayısı sınırlı, nihai etiket ve lisans denetimi bekliyor. [ROD dağılımı ve eşleme raporu](../benchmark/results/rod-2026-12-21.md).

VIDVIPo açık sınıf sözlüğü ve yayımlanmış dağılımı denetlendi. Kapı/durak tabelası aday ID'leri ve merdiven/yol babası eşlemeleri hazır; veri seti erişimi ve birleştirme izni bekleniyor. [VIDVIP inceleme raporu](../benchmark/results/vidvip-erisim-2026-12-21.md).
