# Görme Asistanı proje dokümantasyonu

Android uygulaması görme engelli kullanıcıların durağa yürümesini, doğru ESHOT
hattını bulmasını ve doğru durakta inmesini desteklemek için geliştiriliyor.
Kapsamın gerekçesi [ADR 0004](adr/0004-kapsam-toplu-tasima-asistani.md) içinde.

## Güncel durum

Danışman incelemesi için [ana sayfadaki durum ve eksik listesi](../README.md)
güncel özeti verir. Adım Lab tabanı, tablet kayıtları ve tek model prototipi
#33 → #34 → #36 sırasıyla `main` dalına alındı. Önceki kapsam dışı PR
kayıtları kapatıldı; dallar ve commit geçmişi korunuyor. Bu düzenleme yeni
bir cihaz veya saha doğrulaması değildir.

Danışman geri bildirimiyle güncel öncelik **mevcut Adım Lab üzerinde tek
semantik model + derinlik + GPS + ses prototipi** olarak değişti. Ayrı nesne
modeli/V3 entegrasyonu durduruldu; ana `android/` uygulaması korunuyor.
Tek canlı aday YOLO26n-sem SANPO 7. turdur; seçim gerekçesi ve stres kümesi
sınırları [ADR 0012](adr/0012-semantik-derinlik-yaya-prototipi.md) içindedir.
Kaçınma yönleri ve mesafe anonsu fiziksel doğrulama tamamlanana kadar kapalıdır.
GPS güncellemesi derinlikten ayrıldı; ARCore filtre tanıları eklendi.
[Testler ve cihaz sınırları](../benchmark/results/semantik-yaya-prototipi-2026-12-24.md).


## Önceki aşamaların kayıtları

Aşağıdaki kayıtlar kendi tarihlerindeki durumu anlatır. Eski çift model ve
eğitim önerileri güncel çalışma planı değildir; ADR 0012 önceliklidir.

Adım Lab 0.7, Samsung SM-X210 tablette kuruldu ve ilk model karşılaştırması
alındı. Aynı 70 karede toplam işlem P95: YOLO 78 ms, PP 83 ms, PIDNet 220 ms,
SwiftNet 1027 ms. SwiftNet canlı denemede 0,91 maske/sn ve 1194 ms P95 maske
yaşı üretti; bu cihazda CPU ile canlı kullanım adayı olarak önerilmiyor.
ARCore kaydında 244 ölçümün tamamında geçerli nokta sayısı sıfırdı.
Etiketli doğruluk, false-safe rate ve fiziksel uyarı gecikmesi ölçülmedi.
[Cihaz gözlemleri ve sınırlar](../benchmark/results/adim-lab-tablet-2026-12-24.md).

Adım Lab 0.7'deki üç `OfflineFlowTest` hatası düzeltildi: sahte tahmincili
testlerin model parmak izi kaydı artık gerçek SANPO dosyalarına bağlı değil.
58 çekirdek ve 21 uygulama JVM testi yeniden çalıştırılıp geçti.
[Tanı, komutlar ve sınırlar](../benchmark/results/adim-lab-offline-flow-2026-12-24.md).
Model dosyaları eksik olduğu için bu kod doğrulamasında `checkModels` atlandı;
gerçek model çıkarımı ve cihaz doğrulaması bekliyor.

İki uygulamanın [derleme ve entegrasyon karşılaştırması](../benchmark/results/iki-uygulama-karsilastirmasi-2026-12-24.md)
tamamlandı. İki Debug APK üretildi; ana projede seçilen 112 JVM testi,
Adım Lab'da 76 JVM ve 12 rapor testi başarılı. Semantik yüzey + V3 nesne
tespiti önceliğinde Adım Lab daha az taşıma işi gerektiren adaydır; iki model
henüz birlikte çalıştırılmadı. Cihaz, P95 gecikme ve false-safe rate
doğrulaması bekliyor. Uygulama tabanı bu incelemeyle değiştirilmedi.

Ekip arkadaşının Adım Lab 0.5 araştırma projesi ve SANPO/PIDNet eğitim
dosyaları depoya alındı. [Deney rehberi](../ADIM_LAB.md) ve
[mimari açıklaması](MIMARI.md) ayrı uygulamanın kurulumunu anlatır.
Ana uygulama `android/` altında, deney uygulaması kökteki `app/` ve `core/`
altındadır; ana uygulamaya model veya davranış entegrasyonu yapılmadı.
Bu birleştirmede derleme ve cihaz doğrulaması yapılmadı.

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
| Durak takibi ve sesli iniş bildirimi | 619 Seyrek → Ulukent için çevrimdışı durak/güzergâh kopyası, telefon GPS'i, sıralı takip ve sesli bildirim kodu var; ana menü girişi kaldırıldığı için şu anda ekrandan başlatılamıyor. [ADR 0008](adr/0008-deneysel-durak-takibi.md). Cihaz/yolculuk doğrulaması bekliyor. | Seçilen biniş durağından gerçek yolculukta konum, durak geçişleri ve bildirimleri kaydet. |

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

**G01 durumu: cihaz doğrulaması bekliyor.** Deney kaydı JSONL v2 ile standartlaştırıldı. Cihaz/derleme/model/kamera
bağlamı oturum başında, sahne koşulları debug deney dosyasından kaydediliyor.
Karar kimliği, StopAndScan ve anons filtresi nedenleri ile başarısız, yarım kalan
ve eşleşmeyen olay sayaçları eklendi. Karar kimliği akışa teslimden önce
atanıyor; iptalde ses katmanına ulaşmayan kararlar da raporlanıyor. Derinlik
çağrısının istisna ve boş sonuçları kare/sağlayıcı bilgisiyle kaydediliyor. [Deney protokolü](../benchmark/README.md)
kurulum ve rapor alanlarını açıklar. Yeni biçimin iki cihazda CameraX/ARCore
Logcat doğrulaması ve gerçek sahne ölçümleri bekliyor. Gecikme veya false-safe
rate iyileşmesi iddiası yoktur.

G02 için [hedef sınıflar ve etiketleme rehberi taslağı](../benchmark/etiketleme-rehberi.md)
hazırlandı. Kullanıcı mevcut listeden 31 sınıf seçti; durak tabelası ve kabini
ayrı hedefler olarak kararlaştırıldı (toplam 32 eğitim sınıfı). Mevcut model
kimlikleri ve uygulama eşlemesi kaydedildi. Etiket tanımları, örnek görüntüler
ve iki kişinin bağımsız etiketleme karşılaştırması
bekliyor. Taslak, model veya uygulama davranışını değiştirmez.

Android ana menüsünden Engel uyarısı seçilince kamera izni kontrol edilir ve
mevcut cihaz içi algılama açılır. Durdurma düğmesi ve sistem geri hareketi
oturumu kapatır. Durak takibi ana menüden kaldırıldı. Yolculuk planlama sıradaki arayüz adımı.
Engel uyarısı akışı için cihazda kamera ve TalkBack doğrulaması bekliyor.

## Belge bağlantıları

COCO 2017 için [veri hazırlama pilotu](../ml/COCO.md) eklendi. Resmî train/val
ayrımıyla küçük bir YOLO kutu veri seti oluşturulur; 80 sınıf kimliği, kaynak
etiket özeti ve lisans bilgileri kaydedilir. Bu adım birleşik 32 hedefli model
eğitimini veya Android entegrasyonunu tamamlamaz. Eğitim, görsel etiket
incelemesi ve cihazda false-safe rate / P95 doğrulaması bekliyor.
[İlk pilotta](../benchmark/results/coco-pilot-2026-11-30.md) 200 eğitim / 50
doğrulama görüntüsü hazırlandı; tüm görüntü/etiket kontrolleri geçti.
Eğitimde 75, doğrulamada 58 sınıfın örneği var; kapsam henüz yeterli değil.

G10 için kullanıcıyla kararlaştırılan altı risk/anons senaryosu
[senaryo tablosunda](../benchmark/g10-risk-ve-ses-senaryolari.md) kaydedildi.
Push öncesi yerel doğrulamada audio modülünde 34, perception modülünde 43
JVM testi geçti (toplam 77); Bitirme ve TÜBİTAK Debug Kotlin derlemeleri
başarılı. Gerçek ses, TalkBack ve etiketli sahne ölçümleri bekliyor. Güven eşiği altındaki çıktıların
yok sayılması, belirsizlik bandından ayrı bir durum olarak belgelendi.

ARCore görüntü ve nesne mesafesi ana algılama akışına bağlandı.
Destek sorgusu başarılı cihazda derinlik seçeneği açıkken ortak ARCore akışı
kullanılır. Diğer durumda CameraX seçilir. [ADR 0007](adr/0007-arcore-ortak-kamera-ve-mesafe.md)
uygulamayı ve bekleyen mesafe doğrulamasını açıklar. Tablette ortak ARCore
akışının çalıştığı görüldü. İlk kontrolde bazı kareler 250 ms sınırını aştı.
Piksel okuma maliyetini azaltan düzenleme yapıldı. Bilinen mesafelerle
sayısal doğruluk, yaşam döngüsü geçişleri ve false-safe rate kontrolü bekliyor.

- [Engel tanıma literatür analizi ve 32 sınıfın veri seti eşlemesi](engel-tanima-literatur-analizi.md)
- [Mobilio makalesi: uygulanabilir yöntemler, mevcut eksikler ve B planı](mobilio-makale-ve-b-plani.md)
- [Mobilio GitHub deposu: dosya bazında katkılar, güvenlik farkları ve pilot sırası](mobilio-github-incelemesi.md)
- [Mobilio ve segmentasyon: kısa ekip konuşma notu](mobilio-segmentasyon-konusma-notu.md)
- [Aşamalı veri hazırlama ve model eğitimi çalışma planı](model-egitimi-calisma-plani.md)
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
