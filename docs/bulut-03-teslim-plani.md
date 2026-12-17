# Bulut 03 — 15 günlük mobil teslim planı

**16–30 Aralık 2026 · Çevre Asistanı 0.11.0 · Temel dal: `codex/bulut-03`**

## Teslim hedefi

POCO X6 Pro üzerinde sesli veya yazılı hedef seçme, Google Haritalar'a geçme, sesli çevre betimlemesini duraklatma, sürdürme ve bitirme akışlarını gösteren erişilebilir bir Android uygulaması.

619 durak takibi ve ESHOT fotoğraf OCR bu teslimin kapsamı dışında. Robotics ER 2 Live deneysel olarak kalır. Bulut çıktısını çevre betimlemesi olarak sunarız. Bağlantı, kamera veya güncellik sorunu varsa durum kullanıcıya bildirilir ve belirsiz görüntüden yönlendirme üretilmez.

## Başlangıç durumu

[POCO doğrulamasında](../benchmark/results/bulut-0.11-poco.md) 59 JVM testinin geçtiği kayıtlı. Kamera ve ses akışının gerçek bulut gecikmesi ile TalkBack kullanımı bu teslim için ayrıca ölçülecek. [Mevcut uygulama ve deneme rehberi](../bulut/README.md)

## Günlük yapılacaklar

| Tarih | Senin mobil görevin | Tamamlanma ölçütü |
| --- | --- | --- |
| 16 Aralık | Temel APK'yı aç ve mevcut akışı kaydet | POCO'da başlangıç APK'sı ve açık sorunlar listesi |
| 17 Aralık | Ana ekran ve aktif yolculuk taslağı | Bir ana eylem, okunaklı tipografi ve açık durum etiketleri |
| 18 Aralık | Ortak renk, yazı ve düğme düzeni | Büyük yazıda kesilmeyen ekran ve en az 48 dp dokunma alanları |
| 19 Aralık | Ana ekranı ve “Hedefi söyle” eylemini düzenle | TalkBack ile ana eylem bulunabiliyor |
| 20 Aralık | Sesli hedefi doğrulama, tekrar ve iptal | Mikrofon izni reddedilse de hedef yazılabiliyor |
| 21 Aralık | Aktif yolculuk ekranı | Analiz durumu, duraklatma ve bitirme açıkça erişilebilir |
| 22 Aralık | Haritalar geçişi ve ses etkileşimi | İki uygulama arasında geçiş ve ses çakışması POCO'da kontrol edildi |
| 23 Aralık | Bağlantı, kota ve kamera hata durumları | Kullanıcı sorunu anlayabiliyor, eski yanıt seslendirilmiyor |
| 24 Aralık | Ayarları ve geçmişi sadeleştir | API anahtarı, model ve tanı kayıtları ana akışın dışında |
| 25 Aralık | Entegrasyon ve teslim adayı | Temel akış uçtan uca tekrarlandı, yeni özellik ekleme kapanışı |
| 26 Aralık | Ölçüm ve model seçimi | Aynı sahnelerde cihaz, model, örnek sayısı ve gecikme kaydedildi |
| 27 Aralık | TalkBack ve cihaz testleri | Kullanıcı akışı ekrana bakmadan yürütüldü, sorunlar yazıldı |
| 28 Aralık | Kritik hataları düzelt | Son APK temiz kurulumla tekrar denendi |
| 29 Aralık | Sunum provası ve yedek kayıt | 3–4 dakikalık demo ve videosu hazır |
| 30 Aralık | Son kontrol ve teslim | APK, sunum, ölçüm özeti ve demo videosu hazır |

## Teslim kontrol listesi

- [ ] Sesli ve yazılı hedef seçimi, düzeltme ve iptal doğrulandı.
- [ ] Google Haritalar geçişi, duraklatma, sürdürme ve bitirme POCO'da doğrulandı.
- [ ] TalkBack odağı, etiketler, büyük yazı ve dokunma alanları kontrol edildi.
- [ ] Kamera görüntülerinin buluta iletildiği izin akışında açıklandı.
- [ ] Bağlantı kesintisi, izin reddi ve gecikmiş yanıt senaryoları denendi.
- [ ] Kareden ses başlangıcına kadar geçen süre ve geç kaldığı için elenen yanıt oranı kaydedildi.
- [ ] Demo, yedek video ve teslim paketi hazır.

## İş bölümü ve günlük takip

- **Sen:** Arayüz, sesli hedef akışı, TalkBack, Haritalar geçişi, cihaz testi ve APK.
- **Ekip arkadaşın:** Aynı sahnelerde model karşılaştırması, gecikme ve betimleme hatalarının kaydı, sunum grafikleri.
- **Birlikte:** 25 Aralık'ta teslim adayını, 29 Aralık'ta demo akışını kontrol edin.

Her gün tamamladığın işi `- [x]` ile işaretle. Açık işi `- [ ]` olarak bırak. Sonucu ve varsa engeli aşağıya bir satırla ekle.

| Tarih | Tamamlanan iş | Cihazda gözlem veya açık sorun |
| --- | --- | --- |
| 16 Aralık | [x] Başlangıç akışı ve açık maddeler kaydedildi; debug APK derlendi, 59 JVM testi geçti; lint 0 hata / 79 uyarı. [Başlangıç raporu](../benchmark/results/bulut-03-baslangic-2026-12-16.md) | [ ] POCO'da açılış ve akış kontrolü: ADB'de yalnız Samsung tablet bağlı; ilk adım henüz tamamlanmadı. |
| 17 Aralık (16 Aralık'ta hazırlandı) | [x] [Ana ekran ve aktif yolculuk taslağı](bulut-03-ekran-taslagi.md): tek vurgulu eylem, tipografi önerisi ve açık durum etiketleri; dört örnek ekranlı etkileşimli HTML. | [x] Android ekranları uygulandı. 59 JVM testi geçti. API 37 emülatöründe iki Android testi 1,0 ve 2,0 yazı ölçeğinde geçti. [ ] POCO ve TalkBack kontrolü bekliyor. |
| 18 Aralık (16 Aralık'ta uygulandı) | [x] Ortak renk, yazı ve düğme düzeni. 59 JVM testi ve API 37 emülatöründe iki ekran ayarında 3 Android testi geçti. | Ana ekran ve örnek yolculuk durumları 320 dp genişlikte %200 yazıyla 48 dp ve metin taşması kontrollerini geçti. POCO ve TalkBack bekliyor. |
| 19 Aralık (16 Aralık'ta uygulandı) | [x] Ana ekranın odak sırası ve hedefe göre değişen düğme eylemi düzenlendi. 59 JVM ve 4 Android testi geçti. | API 37 emülatöründe TalkBack 17 açıkken ilk odak hedef sorusuna geldi. Tab ile “Hedefi söyle” bulundu. POCO'da kaydırma ve Türkçe ses kontrolü bekliyor. |
| 25 Aralık | [x] 0.11.1-rc1 yerel aday APK derlendi ve imzası doğrulandı. Yeni özellik ekleme kapandı. [Test sonuçları](../bulut/TEST_RESULTS.md#0111-rc1) | [x] API 37 emülatöründe çevrimdışı rotalı yolculuk ve serbest yürüyüş geçti. [ ] POCO'da gerçek bulut, kamera, navigasyon ve ses kontrolü bekliyor. |
| 26 Aralık | [x] Ortak sahne ve puanlama yöntemi hazır. [Model karşılaştırma raporu](../benchmark/results/bulut-03-model-karsilastirma.md) | [ ] Eşleştirilmiş canlı ölçüm, model kararı ve POCO doğrulaması bekliyor. |
