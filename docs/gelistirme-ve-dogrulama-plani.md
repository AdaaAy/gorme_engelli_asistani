# Görme Asistanı geliştirme ve doğrulama planı

21 Kasım 2026 tarihindeki kod ve cihaz gözlemleri temel alınmıştır.
Plan, iki kişilik ekibin nesne tespiti, mesafe ölçümü, Android kamera akışı ve
sesli engel uyarısı çalışmalarını paylaşmasına yardımcı olur. Görevlerin
sorumluları ekip görüşmesinde seçilecektir. Öncelikler ve çalışma alanları
görev dağılımı için öneridir.

İki cihazda ortak hedef, engelleri zamanında algılamak ve güvenilir bilgiyle
uyarmaktır. ARCore destekleyen tablette görüntü ve derinlik ortak oturumdan
alınabilir. Arkadaşın ARCore desteklemeyen cihazında CameraX görüntüsü ve
ONNX nesne tespiti kullanılabilir. Bu cihazda güvenilir metre bilgisi için
monoküler derinlik modelinin ayrıca doğrulanması gerekiyor. Bu fark,
iki cihazın aynı özellikleri aynı doğrulukta sunduğu varsayılmadan ele alınmalıdır.

## Mevcut durum ve eksikler

| Konu | Mevcut durum | Tamamlanması gereken |
|---|---|---|
| Nesne tespiti | YOLO26n ve 97 sınıf adına sabitlenmiş YOLOE ONNX modelleri var. Girdi 320×320. | Hedef sınıflarda etiketli saha testi, görüntü dönüşümü kontrolü ve gerektiğinde fine-tuning. |
| Yeni nesneler | YOLOE listesinde durak, kaldırım kenarı, çukur ve merdiven gibi adlar bulunuyor. Bunlar metin istemleriyle eklenmiş. | Yerel örneklerde başarıyı ölçmek ve eğitim verisi oluşturmak. |
| ARCore | Ortak görüntü ve mesafe akışı ana ekrana bağlandı ve tablette çalıştığı görüldü. | Şerit metreli mesafe doğrulaması, hareket ve izleme kaybı testleri, yaşam döngüsü kontrolü. |
| CameraX | Alternatif kamera kaynağı olarak çalışıyor. | Desteksiz cihazda çözünürlük, kare seçimi, görüntü yönü ve performans ölçümü. |
| ONNX derinlik | CameraX yolunda hesaplanabiliyor. Metre tahminlerinin risk kararında kullanımı kapalı. | Modelin kökeni ve ölçeği, mesafe hatası ve cihaz maliyetini doğrulamak. |
| Ses | İlk kesinti ve kritik uyarı hemen veriliyor. Süren durma uyarılarında 15 saniyelik tekrar aralığı var. | Anons nedenlerini kaydetmek, tekrar yükünü ve kritik uyarının gecikmesini doğrulamak. |
| Ölçüm | Kare ve aşama kayıtları, P95 özeti ve kamera akışı karşılaştırması var. | Cihaz, model, sahne ve karar nedenlerini düzenli kaydetmek. False-safe rate ölçmek. |

Önceki CameraX ve ONNX derinlik karşılaştırmasında derinlik hesabı kapatılınca
nesne modeli çıkarım P95'i 153,9 ms'den 96,7 ms'ye düştü. Analizden ses isteğine
P95 ise 244,5 ms ve 257,9 ms olarak ölçüldü. Ses örnekleri altı ve sekiz adetti.
Bu gözlem, kullanılmayan derinlik hesabının işlem yükünü incelemek için
gerekçe sağlıyor. Genel hız ve güvenlik başarısını belirlemek için daha düzenli
test gerekiyor. Sonuçlar [karşılaştırma raporunda](../benchmark/results/depth-comparison-2026-11-20.md).

Ekrandaki yüzde modelin güven puanıdır. Başarı değerlendirmesinde her sınıf için
doğru tespit, yanlış tespit ve kaçırma sayıları kullanılmalıdır. Sınıf güveni
düşük olduğunda eşik değişikliğinin etkisi etiketli veriyle ölçülmelidir.

## Cihazlara göre çalışma düzeni

| Çalışma | ARCore destekleyen tablet | ARCore desteklemeyen cihaz |
|---|---|---|
| Nesne tespiti ve fine-tuning sonucu | ARCore görüntüsüyle test edilir. | CameraX görüntüsüyle test edilir. |
| Referans mesafe | Şerit metreyle ölçülür. ARCore çıktısı bununla karşılaştırılır. | Şerit metreyle ölçülür. ONNX mesafesi bununla karşılaştırılır. |
| Canlı ARCore entegrasyonu | Gerçek oturum, izleme ve kamera geçişleri doğrulanır. | Destek sorgusunun doğru sonucu ve CameraX'e geçiş doğrulanır. |
| Kayıtlı ARCore verisi | Görüntü, kutu, zaman ve derinlik eşlemesi kaydedilebilir. | Paylaşılan kopyalar üzerinde mesafe ve risk mantığı geliştirilebilir. |
| Performans | Kamera kaynağı açıkça belirtilerek ölçülür. | Cihazın kendi işlemcisi ve kamera akışıyla ayrıca ölçülür. |
| Ses ve TalkBack | Kritik uyarı ve tekrar davranışı test edilir. | Aynı sözleşmeler bağımsız olarak test edilir. |

ARCore kaydı üzerinde yapılan masaüstü analizine, kayıtlı veriden geliştirme
kanıtı olarak yer verilmelidir. Canlı ARCore kamera ve izleme davranışı destekleyen
cihazda test edilir. Böylece arkadaşın destekleyen cihazı beklemeden veri, eğitim,
CameraX ve mesafe değerlendirme işlerinde ilerleyebilir.

## Görevlerin önceliği ve bağımlılıkları

P0 ölçümlerin anlamlı ve güvenlik kararlarının izlenebilir olması için önce
ele alınacak işleri gösterir. P1 bu temel üzerinde yapılacak iyileştirmelerdir.
P2 ise ilk sonuçlara göre kapsamı ve maliyeti değerlendirilecek araştırmadır.

| Görev | İş | Öncelik | Başlangıç için gereken | Önerilen çalışma alanı |
|---|---|---|---|---|
| G01 | Deney kaydını standartlaştır | P0 | Mevcut JSONL kayıtları | Ölçüm ve Android |
| G02 | Hedef sınıfları ve etiket kurallarını belirle | P0 | Yolculuk kapsamı | Veri ve modelleme |
| G03 | Görüntü ve model çıktısı eşlemesini doğrula | P0 | Mevcut modeller | Android ve model export |
| G04 | CameraX akışını desteksiz cihazda doğrula | P0 | G01 ve G03 | Android kamera |
| G05 | ARCore mesafesini ve ortak akışı doğrula | P0 | G01 ve G03 | Android ve mesafe |
| G06 | ARCore olmayan cihazın mesafe yolunu değerlendir | P0 | G01, G03 ve referans mesafeli sahneler | Model ve mesafe |
| G07 | Veri setini oluştur ve denetle | P0 | G02 | Veri toplama ve etiketleme |
| G08 | Fine-tuning ve model karşılaştırması yap | P1 | G03 ve G07 | Model eğitimi |
| G09 | Eğitilmiş modeli Android'e aktar | P1 | G08 | Export ve Android |
| G10 | Risk ve ses davranışını doğrula | P0 | İlk testlerde mevcut model kullanılabilir | Ortak karar mantığı ve erişilebilirlik |
| G11 | Gecikme ve kaynak tüketimini iyileştir | P1 | G01 ve ilgili kamera yolu | Android performans |
| G12 | İki cihazda regresyon ve saha testi yap | P1 | G04, G05, G06, G09 ve G10 sonuçları | Entegrasyon ve test |
| G13 | Deneyleri ve model teslimini yeniden üretilebilir yap | P0 | İlk deneyden itibaren | Dokümantasyon ve deney yönetimi |
| G14 | Yolculuk özellikleriyle bağlantıyı tamamla | P1 | İlgili temel akışların doğrulanması | Uygulama entegrasyonu |

### G01 Deney kaydını standartlaştır

**Eksik ve gerekçe.** Bazı ölçümlerde model seçimi ve sahne bilgisi
kaydedilmedi. Ses isteklerinin neden verildiği bilinmediğinde art arda
anonsların kaynağı da kesinleştirilemiyor. İki cihazın ve farklı kamera
kaynaklarının sonuçları bu bilgilerle karşılaştırılabilir.

**Yapılacak işler**

- Her oturumda cihaz modeli, Android sürümü, commit, APK sürümü, model dosyası
  özeti, girdi boyutu, çalışma motoru ve kamera kaynağını kaydet.
- Sahne kimliği, ışık, kamera yüksekliği, görüntü yönü, uzaklık ve soğuk
  başlangıç veya ısınmış çalışma durumunu belirt.
- Karar türünü, StopAndScan nedenini ve anonsun filtrelenme nedenini kaydet.
  Kamera kesintisi gibi kareye bağlı olmayan olayları belirt.
- Başarısız, yarım kalan ve analiz başlangıcıyla eşleşmeyen olay sayılarını
  rapora dahil et. Aynı kareden çıkan birden fazla kararı ayırt edebilmeyi değerlendir.

**Çıktı ve tamamlanma ölçütü.** Yeni bir denemenin cihazı, modeli, sahnesi ve
anons nedeni kayıt üzerinden belirlenebilmeli. Aynı ham kayıt yeniden
özetlendiğinde aynı sonuç üretilmeli.

### G02 Hedef sınıfları ve etiket kurallarını belirle

**Eksik ve gerekçe.** “Durak” ve “kaldırım” farklı biçimlerde etiketlenebilir.
Durak tabelasını, kabini veya bütün alanı tek bir belirsiz sınıfta toplamak
eğitimi ve değerlendirmeyi zorlaştırır.

**Yapılacak işler**

- İlk çalışma için kişi, araba, otobüs ve motosiklet gibi mevcut sınıflardan
  korunacakları seç. Hedef yeni sınıflar arasından durak tabelası, durak kabini,
  kaldırım kenarı, merdiven, direk, çukur ve scooter önceliklerini belirle.
- Kaldırım alanı, kaldırım kenarı ve yükseklik değişimi için ayrı tanımlar yaz.
  Algılanan durak nesnesinin doğru ESHOT durağıyla nasıl ilişkilendirileceğini belirt.
- Kapalı veya açık rögar, kısmen görünen nesne, çok küçük nesne ve yansıma
  örnekleri için etiket kuralları oluştur.
- Model sınıf kimliği, uygulamadaki ortak sınıf, Türkçe ad ve kullanıcıya
  yapılacak bildirim arasındaki eşlemeyi yaz. OTHER'a düşen hedef sınıfları incele.

**Çıktı ve tamamlanma ölçütü.** İki kişi aynı küçük görüntü grubunu bağımsız
etiketlediğinde uyuşmazlıklar açıklanabilmeli ve kurallar güncellenmeli.
İlk sınıf listesi ve örnekli etiket rehberi ekipçe kararlaştırılmalı.

### G03 Görüntü ve model çıktısı eşlemesini doğrula

**Eksik ve gerekçe.** Düşük güven puanına görüntü ölçekleme, renk dönüşümü,
döndürme veya kutu eşleme hatası katkıda bulunabilir. Bu hata eğitimde de
varsa fine-tuning sonucunu değerlendirmek güçleşir.

**Yapılacak işler**

- Her kamera yolundan modele verilen gerçek görüntüyü kontrollü testte kaydet.
  Renk kanallarını, yönü, en boy oranını ve görüntü kırpılmasını incele.
- Aynı görüntü ve ön işleme ayarlarıyla PyTorch ve ONNX sonuçlarını karşılaştır.
  Güven puanını, sınıf kimliğini ve kutu koordinatlarını kontrol et.
- ARCore görünüm koordinatlarıyla nesne kutusunun ve derinlik örneklerinin
  yatay ve dikey ekranda aynı bölgeye denk geldiğini doğrula.
- 320 ve 640 girdi deneyinde kameradan alınan gerçek ayrıntıyı da kaydet.
  ARCore kopyasının uzun kenarı şu an 320 piksel. 640 deneyinde kaynak
  kopyasını da değerlendirmek gerekir.

**Çıktı ve tamamlanma ölçütü.** Temsilî görüntüler için görüntü, kutu ve
sayısal çıktı karşılaştırması hazırlanmalı. Kabul edilecek sayısal toleranslar
deneyden önce belirlenmeli ve dışa aktarım kontrolüne eklenmeli.

### G04 CameraX akışını desteksiz cihazda doğrula

**Eksik ve gerekçe.** ARCore desteklemeyen cihazın temel kamera yolu CameraX.
Görüntü üretiminin kararlı olması, model ve mesafe çalışmalarının bu cihazda
bağımsız ilerleyebilmesini sağlar.

**Yapılacak işler**

- Analiz çözünürlüğünü gerçek model girdisi ve gecikme bütçesiyle birlikte seç.
  Gerçekte seçilen çözünürlüğü kaydet.
- Kare hazır olduğunda ve tespit başladığında kayıt al. En yeni kare yerine
  eski bir kare işleniyorsa akış, tampon ve iş parçacığı davranışını incele.
- Kamera izninin reddi, ekran dönüşü, arka plana geçiş, geri dönüş, model
  değişimi ve yeniden başlatmayı dene.
- Cihazda ARCore destek sorgusunun CameraX akışını engellemediğini doğrula.

**Çıktı ve tamamlanma ölçütü.** Desteksiz cihazda kamera ve tespit test raporu
hazırlanmalı. Kamera kaybı veya gecikmede StopAndScan üretildiği, geri dönüşte
akışın toparlandığı görülmeli. Çözünürlük seçimi doğruluk ve P95 ile açıklanmalı.

### G05 ARCore mesafesini ve ortak akışı doğrula

**Eksik ve gerekçe.** Test ekranında merkez mesafesi görünmesi, her nesnenin
kutusundan doğru mesafe alındığını tek başına doğrulamaz. Kutunun arkasındaki
duvar veya zeminin örneklenmesi tehlikeli bir uzaklık kararı oluşturabilir.

**Yapılacak işler**

- Sabit nesneleri 0,5, 1, 2, 3 ve 5 metreye yerleştir. Referans uzaklığı
  şerit metreyle ölç ve ölçüm noktasını tarif et.
- Merkezde, kenarda ve kısmen örtülü nesneleri dene. Kutu içindeki geçerli
  derinlik örneklerini ve temsilî uzaklığın nasıl seçildiğini incele.
- İlk açılış, hafif kamera hareketi, hareketsizlik, düşük ışık, düz duvar,
  yansıtıcı yüzey ve izleme kaybı koşullarını değerlendir.
- Kamera ve derinlik zamanlarının eşleşmesini, eski verinin reddini ve
  ARCore ekranından ana ekrana geçişi test et.
- Mesafe MAE'sini, ölçüm üretilemeyen durumları ve tehlikeli biçimde fazla
  uzaklık bildirilen örnekleri ayrı raporla.

**Çıktı ve tamamlanma ölçütü.** Her uzaklık ve koşul için hata ve kapsama tablosu
oluşturulmalı. Kabul edilebilir mesafe hatası ekipçe deneyden önce belirlenmeli.
ARCore hareketten derinlik üretebilir ve doğruluğu yaklaşık 0,5–5 metre aralığında
daha iyidir. Bu nedenle hareket koşulu raporlanmalıdır.
[ARCore Depth açıklaması](https://developers.google.com/ar/develop/depth)

### G06 ARCore olmayan cihazın mesafe yolunu değerlendir

**Eksik ve gerekçe.** Mevcut kod bu cihazda ONNX derinlik modeli çalıştırabilse
de sonucu risk kararında kullanmıyor. Görüntüde nesne bulunması, güvenilir
metre bilgisi gerektiren uyarıları tamamlamaya yetmiyor.

**Yapılacak işler**

- Paketlenen derinlik modelinin eğitim kaynağını, model ailesini, giriş
  normalizasyonunu, çıktı birimini ve lisansını doğrula.
- Göreli derinlik veriyorsa metreye dönüştürme yaklaşımını belirle. Metrik
  çıktı veriyorsa cihazın görüntülerinde referans uzaklıklara karşı test et.
- Aynı nesnelerin şerit metreli sahnelerini her iki cihazla çek.
  Cihazın görüş açısı, çözünürlüğü ve kamera yüksekliğinin etkisini kaydet.
- Derinlik açık ve kapalı çalışmada gecikme, sıcaklık ve batarya yükünü ölç.
  Hesaplanan mesafe kullanılmıyorsa bu maliyeti ürün akışı açısından değerlendir.
- Mesafe doğrulanınca hangi güvenilirlik koşullarında risk kararına
  katılacağını ADR ile kaydet. Belirsiz çıktıda sayısal mesafe ve yön üretme.

**Çıktı ve tamamlanma ölçütü.** Desteksiz cihaz için mesafe hata raporu ve
uygulanabilirlik kararı hazırlanmalı. Mesafe doğrulanana kadar arayüz,
ölçümün durumunu açık göstermeli ve güvenli varsayılan davranış sürmeli.
Bu işin önceliği, arkadaşın cihazındaki temel işlev eksikliğinden kaynaklanıyor.

### G07 Veri setini oluştur ve denetle

**Eksik ve gerekçe.** Hazır sınıf adları İzmir duraklarının, kaldırım kenarlarının
ve cihazın gerçek görüş açısının temsil edildiğini garanti etmez. Öğrenilecek
nesnelerin görüntü ve etiket örnekleri gerekir.

**Yapılacak işler**

- Hazır veri setlerini sınıf tanımı, etiket türü, lisans, çekim açısı ve kaliteye
  göre değerlendir. Uygun veriyi ortak sınıf şemasına dönüştür.
- ESHOT durakları ve durağa yürüyüş sahnelerini her iki cihazla topla.
  Yakın ve uzak nesne, gölge, ters ışık, kısmi örtülme ve farklı arka planlar ekle.
- Önce sınırlı bir pilot veri grubuyla etiket kurallarını dene. Veri miktarını
  sınıf başına kaçırmalar ve çeşitlilik eksiklerine göre genişlet.
- Seçilen hedef sınıfların görüntüdeki örneklerini tutarlı etiketle. Engel
  bulunmayan ve modele benzeyen görüntülerin yanlış alarm üretmesini de test et.
- Eğitim, doğrulama ve test kümelerini çekim oturumu ve konuma göre ayır.
  Aynı videonun benzer karelerini farklı kümelere dağıtmaktan kaçın.
- Sınıf dağılımını, kaynakları ve veri sürümünü kaydet. Paylaşılan görüntülerde
  yüz ve plaka gibi kişisel veriler için mevcut depo kurallarını uygula.

**Çıktı ve tamamlanma ölçütü.** Lisansı ve kaynakları belirtilmiş, etiket
kontrolünden geçmiş bir ilk veri sürümü hazırlanmalı. Test kümesi eğitim
ayarlarını seçmekten bağımsız tutulmalı. Video karelerini oturum bazında
ayırma yaklaşımı veri sızıntısını azaltmaya yardımcı olur.
[Veri ayırma rehberi](https://academy.ultralytics.com/courses/build-with-ultralytics-platform/curate-and-review)

Kaldırım alanı için Cityscapes gibi segmentasyon verileri aday olabilir.
Bu verinin yol ve kaldırım alanı etiketleri, kaldırım kenarı veya ESHOT durak
tabelası hedefleriyle tek tek karşılaştırılmalıdır. Alan sınırı önemliyse
segmentasyon araştırması ayrı deney olarak planlanabilir.
[Cityscapes veri tanımı](https://www.cityscapes-dataset.com/dataset-overview/)

### G08 Fine tuning ve model karşılaştırması yap

**Eksik ve gerekçe.** Uygulamaya eklenen YOLOE sınıf adları yerel saha
örnekleriyle eğitilmiş bir başarı düzeyi göstermiyor. Önceden eğitilmiş
ağırlıkları etiketli proje görüntülerine uyarlamak hedef nesnelere
öğrenilebilir örnekler sağlar.

**Yapılacak işler**

- Mevcut YOLO ve YOLOE sonuçlarını aynı test düzeninde başlangıç ölçümü olarak
  sakla. İlk fine-tuning deneyi için bir aday seç.
- Önceden eğitilmiş ağırlıklar ve ortak sınıf şemasıyla eğitim yap.
  Korunacak mevcut sınıfları veri planına dahil et.
- Model boyutu, 320 veya 640 girdi ve eğitim ayarlarını ayrı deneylerde
  karşılaştır. Her deneyde hangi değişkenin değiştiğini kaydet.
- Model seçimini doğrulama kümesiyle yap. Eğitim süresi, rastgelelik tohumu,
  veri sürümü ve en iyi ağırlık dosyasını kaydet.
- Her sınıfın precision, recall ve kutu başarısını raporla. Precision yanlış
  tespit yükünü, recall gerçek nesnelerin ne kadarının yakalandığını gösterir.
  Özellikle kaldırım kenarı ve çukur kaçırmalarını incele.

**Çıktı ve tamamlanma ölçütü.** Başlangıç modeliyle eğitilmiş modelin aynı
bağımsız test kümesindeki karşılaştırması sunulmalı. Saha başarısı ve mobil
maliyet birlikte değerlendirilerek aday seçilmeli.
[Fine-tuning rehberi](https://docs.ultralytics.com/guides/finetuning-guide/)

### G09 Eğitilmiş modeli Android uygulamasına aktar

**Eksik ve gerekçe.** Eğitimde iyi sonuç veren modelin mobil dışa aktarımında
sınıf sırası, kutu biçimi veya ön işleme değişebilir. Bu durum uygulamanın
doğru nesneye yanlış ad veya mesafe atamasına yol açabilir.

**Yapılacak işler**

- ONNX giriş ve çıkış sözleşmesini, sınıf sırasını, koordinat birimini ve
  filtreleme davranışını açıkça tanımla.
- Temsilî sabit görüntülerde PyTorch ve ONNX çıktılarını karşılaştır.
  Mobil uygulamanın gerçek ön işleme hattıyla aynı kontrolü yap.
- Manifestte model adı, dosya özeti, girdi boyutu ve sınıf listesini güncelle.
  Türkçe ekran adları ve ortak risk sınıfı eşlemelerini kontrol et.
- Her iki cihazda yükleme, bellek, ilk çıkarım ve sürekli çalışma ölçümü yap.
  Önceki modele dönüş için sürümlü model bilgisi tut.
- Büyük model dosyalarını mevcut dağıtım yaklaşımıyla paylaş.
  Model ağırlıklarını ve APK'yı Git değişikliklerine dahil etme.

**Çıktı ve tamamlanma ölçütü.** Aynı örnekte sınıf ve kutu eşlemesi doğrulanmış,
iki cihazda çalıştırılmış ve yeniden üretilebilir bir mobil model paketi hazırlanmalı.

### G10 Risk ve ses davranışını doğrula

**Eksik ve gerekçe.** Doğru nesne tespiti, doğru zamanda ve anlaşılır bir uyarı
verilmesini tek başına sağlamaz. Belirsizlik uyarılarının sıklığı ve kritik
uyarıların önceliği de yolculuk deneyimini etkiler.

**Yapılacak işler**

- Düşük güven, ölçülemeyen mesafe, kamera kaybı, izleme kaybı ve gecikme için
  beklenen kararları örnek senaryolarla yaz.
- Mevcut çok kareli tutarlılık koşulunu ve yön kararlarını etiketli
  sahnelerde değerlendir. Güven eşiklerinin etkisini yanlış alarm ve kaçırmayla ölç.
- Süren durma uyarısı, neden değişimi, toparlanma ve yeni kritik engel için
  ses sırasını ve tekrar filtresini test et.
- Mesafe konuşmasının yuvarlama davranışını, TalkBack erişimini, düğme adlarını
  ve en az 48 dp dokunma alanlarını iki cihazda kontrol et.
- Yolculuk bildirimi veya TTS konuşurken kritik engel uyarısının önceliğini doğrula.

**Çıktı ve tamamlanma ölçütü.** Beklenen karar ve anons sonuçlarıyla bir
senaryo tablosu hazırlanmalı. İlgili regresyonlar otomatik testlerle
korunmalı. Yanlış güvenli karar oranı ve kullanıcı gözlemleri raporlanmalı.

### G11 Gecikme ve kaynak tüketimini iyileştir

**Eksik ve gerekçe.** Önceki kayıtlarda kare beklemesi, görüntü hazırlama ve
çıkarım maliyetleri farklı koşullarda büyüdü. İyileştirme seçimi gerçek
darboğaza göre yapılmalıdır.

**Yapılacak işler**

- CameraX, ARCore ve ONNX derinlik koşullarını kaynak adı ve cihaz bilgisiyle
  ayrı ölç. İlk açılışı ve sürekli çalışmayı ayrı raporla.
- Kamera kopyası, kare bekleme, ön işleme, model çıkarımı, karar ve ses isteği
  aşamalarının P95'lerini incele. Aynı en yavaş karenin aşamalarını da göster.
- Tampon sayısı, çözünürlük, iş parçacığı ve işlem aralığı değişikliklerini
  tek tek dene. Cihazın desteklediği hızlandırıcıları ancak aynı çıktı
  doğrulamasını yaparak değerlendir.
- Yaklaşık 30 dakikalık sürekli kullanımda batarya, sıcaklık, bellek ve zaman
  içindeki performans değişimini kaydet.
- Ses isteği P95 örnek sayısını, filtrelenen ve kabul edilmeyen anonsları
  raporla. Tekrar filtresi nedeniyle azalan örnek sayısını değerlendirmeye kat.

**Çıktı ve tamamlanma ölçütü.** Projenin P95 < 250 ms hedefi her cihaz ve kamera
yolu için değerlendirilmelidir. Mevcut kayıt analiz veya ARCore görüntü kopyası
girişinden kabul edilen ses isteğine kadar olan süreyi ölçer. Duyulan sesin
başlangıcı için ayrıca cihaz ölçümü gerekir. Hızlanan adayın false-safe rate
sonucu da önceki sürümle karşılaştırılmalı.

### G12 İki cihazda regresyon ve saha testi yap

**Eksik ve gerekçe.** Bir cihazda çalışan kamera, model veya mesafe ayarı
diğer cihazın donanımında farklı sonuç verebilir.

**Yapılacak işler**

- Ortak kayıtlı test kümesini her iki cihazda çalıştırarak model farkını ölç.
  Aynı fiziksel sahnelerde ayrı kamera çekimleriyle canlı akışı da kontrol et.
- ARCore desteklenmeme, başlatma hatası ve izleme kaybını kapsa.
  CameraX'e dönüşte kamera sahipliği ve ses davranışını doğrula.
- Uygulama arka planda kalınca, ekran dönünce veya model değişince eski
  oturumun yeni kamera kaydını ve sesi bozmadığını test et.
- Durak çevresi, kaldırım engeli, kısmi örtülme, ters ışık ve kalabalık
  gibi sahneleri önceden tanımlı beklentilerle dene.

**Çıktı ve tamamlanma ölçütü.** Cihaz ve koşul bazında geçen, başarısız ve
doğrulanmayı bekleyen senaryolar raporlanmalı. Model, mesafe veya eşik değişimi
sonrasında kritik sahneler yeniden çalıştırılmalı.

### G13 Deneyleri ve model teslimini yeniden üretilebilir yap

**Eksik ve gerekçe.** Veri veya model sürümü belirsiz olduğunda iki kişinin
sonuçları birleştirmesi ve tezde aynı deneyi açıklaması zorlaşır.

**Yapılacak işler**

- Her iş için dal ve PR kullan. Veri sürümü, model özeti ve test raporunu
  değişikliğe bağla.
- Eğitim ve dışa aktarım komutlarını, ortam sürümlerini ve doğrulama sonuçlarını
  model teslimiyle birlikte ver.
- Kaydedilmiş görüntü, etiket, referans mesafe ve kimlikleri ortak bir düzenle
  paylaş. ARCore mesafesi de kendi hata bilgisiyle bir ölçüm olarak yer alsın.
- Özellik durumunu bu planla ve [proje durum sayfasıyla](README.md) güncelle.
  Mimari değişiklikleri ADR'ye, ölçümleri benchmark sonuçlarına ekle.

**Çıktı ve tamamlanma ölçütü.** Bir ekip üyesi diğerinin teslim ettiği veri ve
komutlarla değerlendirmeyi yeniden çalıştırabilmeli. Canlı cihaz gerektiren
kontroller teslim notunda belirtilmeli.

### G14 Yolculuk özellikleriyle bağlantıyı tamamla

**Eksik ve gerekçe.** Durak nesnesini görmek, doğru ESHOT hattına binme ve
doğru durakta inme akışının yalnızca bir bölümüdür. Engel uyarısı geliştirmesi
projenin toplu taşıma kapsamına bağlanmalıdır.

**Yapılacak işler**

- Durağa yürüyüşte rota bilgisinin ve engel uyarısının eşzamanlı kullanımını
  test et. Ağ veya rota hizmeti kesintisinde engel uyarısının sürmesini doğrula.
- Durak tabelası ve otobüs hattı OCR için ayrı örnek seti ve tam eşleşme ölçümü
  planla. Nesne tespit sınıfını ve OCR çıktısını uygulama katmanında birleştir.
- Durak takibi ve sesli iniş bildirimi için konum kaydıyla uçtan uca senaryo
  oluştur. Bu özellikleri iki cihazın ses ve yaşam döngüsü testlerine dahil et.

**Çıktı ve tamamlanma ölçütü.** Durağa yürüme, doğru hattı bulma ve iniş
bildirimi için ayrı senaryo sonuçları hazırlanmalı. Perception, navigation
ve transit modüllerinin bağımsızlığı korunmalı.

## Önerilen iş bölümü

İşleri çalışma alanlarına göre paylaşmak, her iki kişinin aynı anda
ilerlemesini kolaylaştırabilir. Aşağıdaki gruplar sorumlu ataması içermez.

| Çalışma alanı | Birlikte yürütülebilecek işler | Cihaz gereksinimi | Diğer alana teslim |
|---|---|---|---|
| Android kamera ve ARCore | G03, G04, G05, G11'in kamera bölümü | Canlı ARCore için destekli tablet | Kare kayıtları, koordinat sözleşmesi ve mesafe raporu |
| Veri ve model | G02, G07, G08, G09'un model bölümü | Veri toplama için iki cihaz, eğitim için uygun bilgisayar | Sürüm bilgili model, sınıf eşlemesi ve test raporu |
| Desteksiz cihaz ve mesafe | G04, G06, G09'un cihaz bölümü | ARCore desteklemeyen cihaz | CameraX ve monoküler mesafe değerlendirmesi |
| Entegrasyon ve kullanıcı deneyimi | G01, G10, G12, G13, G14 | İki cihazda karşılıklı kontrol | Ortak karar senaryoları, ölçüm ve yolculuk raporu |

İki kişilik ekipte bu dört alan iki ana çalışma grubuna birleştirilebilir.
Bir grup Android kamera, ses ve cihaz entegrasyonunu; diğer grup veri, eğitim
ve monoküler mesafe değerlendirmesini ağırlıklı yürütebilir. Arkadaşının cihazı
CameraX ve desteksiz cihaz regresyonu için doğrudan kullanılabilir.
ARCore canlı kontrolleri tablet üzerinde yapılırken kayıtlı örnekler paylaşılır.
Veri toplama, etiket kuralları ve sonuç incelemesi ortak yürütülebilir.

PR incelemesinde değişikliği yapmayan kişinin özellikle sınıf eşlemesini,
kamera ve derinlik kimliklerini ve güvenli varsayılanları kontrol etmesi önerilir.
Eğitim bilgisayarının GPU durumu ve ekip üyelerinin ayırabileceği süre,
görevler seçilirken ayrıca değerlendirilmelidir.

## Önerilen ilerleme sırası

1. **Ölçülebilir başlangıç oluştur.** G01, G02 ve G03'ü ele al.
   Mevcut modellerin sabit bir test kümesindeki sonucunu sakla.
2. **İki cihaz yolunu ayırarak doğrula.** G04 ve G05 yürütülürken G06 ve
   G07 ilerleyebilir. Böylece ARCore desteklemeyen cihazın mesafe ihtiyacı
   veri ve eğitim çalışmalarına erken girer.
3. **İlk eğitilmiş adayı hazırla.** G08 ve G09'u tamamla.
   G10 ile mevcut risk ve ses senaryolarını aynı model sürümünde çalıştır.
4. **Cihazdaki maliyeti iyileştir.** G11 değişikliklerini tek tek ölç.
   Her aday için doğruluk ve güvenlik regresyonlarını kontrol et.
5. **Yolculuk ve saha sonucunu birleştir.** G12 ve G14 senaryolarını çalıştır.
   G13 üzerinden model, rapor ve dokümantasyonu birlikte teslim et.

Kesin takvim, veri erişimi, eğitim donanımı ve pilot etiketleme hızından sonra
belirlenebilir. İlk planlama toplantısında sınıf listesini, cihaz bilgilerini,
ilk ölçüm sahnesini, mesafe hata hedefini ve ilk seçilecek görevleri kararlaştırın.
Her görev kaydına sorumlu, durum, PR, kanıt ve sıradaki adım sonradan eklenebilir.

## Temel başvuru belgeleri

- [Proje durumu ve belge düzeni](README.md)
- [Mimari ve güvenlik kuralları](../CLAUDE.md)
- [Ortak benchmark metrikleri ve kayıt protokolü](../benchmark/README.md)
- [ARCore ortak kamera ve mesafe kararı](adr/0007-arcore-ortak-kamera-ve-mesafe.md)
- [Nesne sınıfları ve model manifesti](../android/perception/src/main/assets/models.json)
- [Sağlayıcı seçimi ve mevcut uygulama bağlantıları](../android/app/src/main/kotlin/com/gormeasistani/AppContainer.kt)
