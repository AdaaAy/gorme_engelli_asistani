# Görme Asistanı proje dokümantasyonu

Android uygulaması görme engelli kullanıcıların durağa yürümesini, doğru ESHOT
hattını bulmasını ve doğru durakta inmesini desteklemek için geliştiriliyor.
Kapsamın gerekçesi [ADR 0004](adr/0004-kapsam-toplu-tasima-asistani.md) içinde.

## Güncel durum

Çevre Asistanı bulut prototipinde uygulama içi Maps SDK haritası, Routes API ile güzergâh çizimi ve GPS tabanlı Türkçe adım anonsları eklendi. Kamera servisi ayrı çalışır. [ADR 0009](adr/0009-bulut-uygulama-ici-rota.md) ve [anahtar kurulumu](../bulut/API_SETUP.md). Google Cloud anahtarlarıyla emülatörde gerçek harita ve yaya rotası, Galaxy Tab A9+ üzerinde canlı toplu taşıma önizlemesi doğrulandı. Kamera isteği Gemini anahtarı hatasıyla reddedildi. Fiziksel tablette simüle GPS konumlarıyla gerçek rota adımının TTS tamamlaması doğrulandı; gerçek hareketle GPS, eş zamanlı ses/kamera ve TalkBack doğrulaması bekliyor.

| Yolculuk adımı | Durum ve doğrulama | Sıradaki adım |
|---|---|---|
| Durağa yürüme | Rota sağlayıcısı için modül ve sözleşme var. Canlı rota doğrulaması bekliyor. | Bir güzergâhta durağa kadar yürüyüş akışını doğrula. |
| Yürürken engel uyarısı | Ana APK'da ONNX algılama var. Cihazda uyarı duyuldu. [Aşama ölçümünde](../benchmark/results/latency-phases-2026-11-18.md) en yavaş uyarılarda en çok süre kare beklemede geçti. Kamera kaynağına seçilmeyen kareleri de sayan ölçüm eklendi, cihaz doğrulaması bekliyor. | Kamera callback aralıklarıyla tespitin kare seçimini karşılaştır. Model ve sahne bilgisiyle yeniden ölç. Etiketli sahnelerde false-safe rate ölç. |
| ESHOT hat numarası okuma | Cihazda hat okuma doğrulaması bekliyor. | Etiketli hat tabelası örnekleriyle OCR doğruluğunu ölç. |
| Durak takibi ve sesli iniş bildirimi | Veri kaynağı ve takip yaklaşımı [ADR 0002](adr/0002-toplu-tasima-verisi-ve-inis-takibi.md) içinde. Canlı yolculuk doğrulaması bekliyor. | Bir ESHOT güzergâhında takip ve iniş bildirimini doğrula. |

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

## Belge bağlantıları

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

## Bulut

Model karşılaştırması için aynı sentetik videoya ait referans olaylar, değerlendirme kuralları ve eşleştirilmiş sonuç şablonu hazırlandı. Çevrimdışı entegrasyon kayıtları model sıralamasına alınmadı. [Model karşılaştırma raporu](../benchmark/results/bulut-03-model-karsilastirma.md)

0.11.1-rc1 aday APK emülatöre kuruldu ve v2 imzası doğrulandı. Çevrimdışı kamera hizmetiyle rotalı yolculuk ve serbest yürüyüş testleri geçti. Fiziksel cihaz ve canlı servis doğrulaması bekliyor. [Adayın test sonuçları](../bulut/TEST_RESULTS.md#0111-rc1)

Ayarlar, başlangıç konumu ve Haritalar adımlarını gösterir. API anahtarı, model ve teknik kayıtlar Geliştirici seçenekleri bölümündedir. Ana ekrandaki Geçmiş yolculukların tarihini, saatini ve ulaşım türünü gösterir.

Yürüyüşte bağlantı, kota ve kamera sorunları ayrı Türkçe uyarılarla gösteriliyor.
Kesinti öncesindeki görüntüler geçersiz kılınıyor. Ses sırasındaki ve okunmakta olan
betimlemelerde aynı 7 saniyelik sınır uygulanıyor. Otomatik testlerde örnek hata
durumları kullanıldı. [Gerçek cihazda kesinti ve toparlanma](../bulut/TEST_PLAN.md#yürüyüşte-hata-ve-toparlanma)
ile eski sesin ne kadar sürede kesildiği henüz ölçülmedi.

Rotalı yolculukta Google Haritalar'a ilk aktarım ile açık Haritalar'a dönüş ayrıldı.
API 37 emülatöründe rota istekleri uygulamadan çıkmadan yakalandı. İkinci bir Android
ses odağı isteğiyle geçici kayıpta bekleme ve odak dönüşü sınandı. [POCO denemesinde](../bulut/TEST_PLAN.md#haritalar-ve-ses-odağı)
gerçek navigasyonun korunması, ses çakışması ve kaçan uyarılar henüz doğrulanmadı.

Aktif yolculukta kamera görüntüsü ile güncel analiz sonucu ayrı izlenir.
Ekran ve bildirim aynı duraklatma, sürdürme ve bitirme komutlarını kullanır.
Emülatörde örnek durumlarla yinelenen komutlar, eski uyarının temizlenmesi ve
bitiş mesajı denetlendi. Canlı kamera, bildirim eylemleri ve sesin kesilmesi POCO'da doğrulanacak.

Sesli hedef yalnızca onaydan sonra yazı alanına aktarılır. Tekrar söyleme, iptal,
geri dönüş ve sonuç alınamadığında elle giriş emülatörde örnek tanıma sonuçlarıyla
denendi. POCO'da mikrofon izni reddi ve gerçek Türkçe konuşma testi bekliyor.

**Serbest yürüyüş** ana ekrandan hedef girmeden kamera ve sesli çevre uyarılarını başlatır.
Bu mod konum izni istemez, GPS'i ve Haritalar adımlarını kullanmaz. Görüntü analizi
için internet ve Google AI Studio anahtarı gerekir. Gerçek engellerle saha denemesi bekliyor.

Aktif yolculuk ekranı artık [kamera karelerini ve uyarı kartlarını](../bulut/README.md#yürüyüş-ekranı)
gösteriyor. API 37 emülatöründe örnek verilerle normal ölçekte ve 320 dp genişlikte
%200 yazıyla 14 Android testi geçti. TalkBack açıkken sesli hedef onay başlığı, kart ve eylem etiketleri
erişilebilirlik ağacında denetlendi. 61 JVM testi geçti. POCO'da gerçek kamera,
ses ve TalkBack hareketleri, modelin kutu doğruluğu, P95 ve false-safe rate ölçümü bekliyor.

Çevre Asistanı'nın ana ekranı ve rota önizlemesi
yeşil ve beyaz tasarıma geçti. Hedef girildiğinde **Rotayı önizle** açılır.
Başlatmadan önce hedef ve ulaşım türü kontrol edilebilir. Harita çizimi
temsilîdir. Gerçek güzergâh, süre ve mesafe Google Haritalar'da görülür.
Ekranlar [kullanım rehberinde](../bulut/README.md) açıklanıyor.
POCO'da gerçek yolculuk ve dokunarak TalkBack kullanımı bekliyor.

[Mobil planın 4. adımında](bulut-03-teslim-plani.md) ana ekranın okuma sırası ve
ana düğmenin erişilebilirlik eylemi düzenlendi. API 37 emülatöründe TalkBack 17 ile
ilk odak hedef sorusuna geldi. Tab ile “Hedefi söyle” düğmesine ulaşıldı.
Hedef yazılınca ve silinince düğmenin adı ve eylemi erişilebilirlik ağacında
doğrulandı. POCO'da kaydırma hareketi ve Türkçe sesli okuma kontrolü bekliyor.

Mobil planın 3. adımında renkler, yazı boyutları ve düğme stilleri `AppStyle.kt` içinde toplandı.
Ana ekran ve örnek yolculuk durumlarında 48 dp alt sınırı ve metin taşması API 37 emülatöründe
normal ölçekte ve 320 dp genişlikte %200 yazıyla kontrol edildi. POCO ve TalkBack denemesi bekliyor.

Mobil planın 2. adımı için [ana ekran ve aktif yolculuk taslağı](bulut-03-ekran-taslagi.md)
Android uygulamasına aktarıldı. Model ve Deneme kayıtları Ayarlar ve geçmiş altında.
API 37 emülatöründe örnek hizmet durumlarıyla ekran geçişleri sınandı.
Gerçek kamera, ses, Haritalar, POCO ve TalkBack doğrulaması bekliyor.

[15 günlük mobil teslim planı](bulut-03-teslim-plani.md) kapsamında
16 Aralık başlangıç akışı ve açık maddeler [raporlandı](../benchmark/results/bulut-03-baslangic-2026-12-16.md).
0.11.0 debug APK derlendi; 59 JVM testi geçti, lint 0 hata / 79 uyarı bildirdi.
Bu oturumda yalnız Samsung tablet bağlı olduğundan POCO'da açılış ve kullanım
doğrulaması bekliyor; planın ilk adımı henüz tamamlanmadı.

[Çevre Asistanı 0.11.0](../bulut/README.md) yürüyüş ve video denemelerinde Gemini yorumlarını ve seslendirme sonuçlarını karşılaştırmayı sağlar. POCO X6 Pro'da güncelleme, açılış ve kare sırası doğrulandı. Gerçek bulut gecikmesi ve yürüyüş sırasında zamanında ulaşan uyarı oranı için saha denemesi bekleniyor. [Deneme rehberi](../bulut/TEST_PLAN.md) · [POCO doğrulaması](../benchmark/results/bulut-0.11-poco.md)
