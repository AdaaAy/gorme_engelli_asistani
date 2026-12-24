# TYBS giriş metinleri: 2209-A 2026 çağrısı formatı

> **Nasıl kullanılır.** Bu dosya TYBS'deki alan sırasına göre yazılmıştır (2026 "Araştırma Önerisi Hazırlanırken Dikkat Edilecek Hususlar" notuna göre). Her `##` başlığı TYBS'de ayrı bir metin kutusudur. Başlığı yapıştırma, yalnızca altındaki metni yapıştır. Tablolar markdown'dur, TYBS'de "Tablo" butonuyla elle kurulmalıdır. Madde imlerini "Sırasız liste/Sıralı liste" butonlarıyla ekle. Yapıştırdıktan sonra "Proje Önerisini Önizle" ile kontrol et.
>
> **Proje başlığı (ayrı alan):** Görme Engelli Bireyler için Cihaz Üzerinde Yapay Zekâ Destekli Toplu Taşıma Asistanı
>
> **Kapsam (2026-11-10 kararı):** Proje yalnızca toplu taşıma (şehir içi otobüs) yolculuğuna odaklanır. Yolculuk üç aşamada ele alınır: durağa yürüme (yaya yönlendirmesi ve engel uyarısı), doğru hattı bulma (hat numarası okuma), doğru durakta inme (durak takibi ve iniş teyidi). Genel amaçlı yaya navigasyonu ayrı bir mod değildir, yalnızca durağa ulaşma aşamasının parçasıdır.
>
> **Marka/kurum kuralı (4.1.8):** Metinde kurum, firma, ticari ürün ya da marka adı yoktur. "ESHOT", işletim sistemi, model ve cihaz adları genel ifadelerle yazıldı. Bunları geri ekleme. Bütçe notları ve ADR'lerdeki adlar başvuru metnine taşınmamalı.
>
> `[ONAY]` ve `[DOĞRULA]` işaretleri yapıştırmadan önce kaldırılmalıdır. Bütçe bu metinde değildir, TYBS'de ayrı alanda girilir, bkz. `00-kapsam-ve-acik-maddeler.md`.
>
> **Kaynakça kontrolü (2026-11-10):** 20 kaynağın 19'unun DOI'si Crossref kaydıyla tek tek eşleştirildi (başlık, yazar, dergi, cilt, sayfa). WHO raporu kitaptır, ISBN ile yazıldı. Kaynakçadaki her kayıt metinde en az bir kez atıflıdır. Ayrıntı için dosyanın sonuna bak.

---

## ÖZET (en az 25, en fazla 450 kelime)

Görme engelli bireyler için toplu taşıma yolculuğu üç adımda güçlük çıkarır: durağa güvenle yürümek, yaklaşan otobüsün doğru hat olduğunu anlamak ve doğru durakta inmek. Mevcut çözümler çoğunlukla bu adımlardan yalnızca birini ele alır ve başarımları ortak bir ölçüm düzeniyle karşılaştırılmaz. Bu proje, yolculuğun üç adımını tek bir mobil uygulamada birleştiren ve algılamayı tamamen cihaz üzerinde yapan bir toplu taşıma asistanı prototipi geliştirmeyi ve her adımın başarımını ortak bir ölçüm düzeniyle değerlendirmeyi amaçlar. Proje aynı zamanda bir lisans bitirme projesidir.

Dört araştırma sorusu sorulur: (A) telefon konumu ve rota verisiyle kullanıcı durağa doğru yerde ve zamanda yönlendirilebilir mi, (B) tek kameradan hafif tespit ve tek görüntülü derinlik tahminiyle durağa giden yolda 250 ms altında (P95) engel uyarısı verilebilir mi, (C) yaklaşan otobüsün hat numarası değişen mesafe ve açıda cihaz üzerinde okunabilir mi, (D) telefon konumu ve statik durak verisiyle inilecek durak zamanında bildirilebilir mi?

Yöntem olarak sokak engelleri, mesafe referans sahneleri, hat levhaları, durağa giden yaya rotaları ve gerçek hat konum kayıtlarından oluşan tek bir ortak test seti ve ortak metrik tanımları kullanılır. Ölçümler iki farklı cihazda (tablet ve telefon) ayrı raporlanır. Başarı ölçütleri sayısaldır ve her birinin gerekçesi yöntem bölümünde verilmiştir: hat numarasında tam eşleşme > %90, geç iniş bildirimi < %5, engel uyarısında P95 gecikme < 250 ms ve ≥ 10 kare/sn, 0,5–5 m aralığında ortalama mutlak mesafe hatası ≤ 1,0 m, manevra komutunun doğru noktada (±15 m) verilme oranı ≥ %85. Engel varken "temiz" demek en kritik hata sayılır ve oranı ≤ %5'te tutulur, hiçbir değişiklikte artırılmaz. Oran metrikleri için Wilson aralığı, sürekli metrikler için bootstrap, eşleşik karşılaştırmalar için McNemar ve Wilcoxon kullanılır. Her metrik için yaklaşık 70 bağımsız örnek hedeflenir.

Güvenlik ilkesi gereği sistem emin olmadığında yön önermez, kullanıcıya "dur ve çevreyi tara" bilgisi verir. Canlı toplu taşıma verisi yalnızca tamamlayıcıdır, çünkü ön ölçümde zaman damgası taşımadığı ve araç başına seyrek güncellendiği görülmüştür. Ön ölçüm sonuçları ve yazılım iskeleti başvuruya ek olarak sunulmuştur. Proje 12 ay sürer, yedi iş paketinden oluşur ve iki kişilik ekip tarafından yürütülür. Kullanılabilirlik testi, etik kurul onayına bağlı olarak gözü bağlı gönüllülerle yapılır.

Beklenen çıktılar: dört işlev için tekrarlanabilir bir ölçüm protokolü ve teknik rapor, araç ve durakta donanım değişikliği gerektirmeyen çalışan bir prototip, görme engelli bireylerin toplu taşımayı bağımsız kullanmasına katkı ve ekibin araştırma ile proje yönetimi yetkinliğinin gelişmesi.

---

## 1. ARAŞTIRMA ÖNERİSİNİN BİLİMSEL NİTELİĞİ

## 1.1. Konunun Önemi ve Araştırma Önerisinin Bilimsel Niteliği (en az 350 karakter)

**Konunun kapsamı ve önemi.** Dünya Sağlık Örgütü'nün küresel görme raporu, dünyada en az 2,2 milyar kişinin yakın ya da uzak görme bozukluğu ile yaşadığını bildirmektedir (WHO, 2019) `[DOĞRULA: rakam rapordan teyit edilmeli]`. Görme engelli bireyler için toplu taşıma, çalışma, eğitim ve sosyal yaşama katılımın önkoşuludur. İstanbul'da otobüs kullanan engelli yolcularla yapılan yarı yapılandırılmış bir anket çalışması, yolculuk bilgisine ulaşma ve ulaşım sistemine fiziksel olarak erişme aşamalarında yaşanan engelleri ve bu engellerin pandemi önlemleri döneminde nasıl şekillendiğini incelemiştir (Varer ve Akyıldız Alçura, 2024). Görme engelliler için navigasyon sistemlerine ilişkin kapsamlı bir derleme, bu alanda çok sayıda yaklaşımın geliştirildiğini, ancak bunların kapsamının, donanım gereksiniminin ve gerçek ortamda doğrulanma düzeyinin birbirinden çok farklı olduğunu göstermektedir (Abidi vd., 2024). Akıllı telefona dayalı bilgisayarlı görü yardımcılarına ilişkin sistematik bir derleme de bu alandaki çalışmaları bir araya getirmiştir (Budrionis vd., 2022).

**Toplu taşıma yolculuğunun adımları ve mevcut çalışmalar.** Bir otobüs yolculuğu üç adımdan oluşur ve her adım için ayrı çalışmalar vardır. Durağa ulaşma adımında, görme engelli yolcuların durakları bulmasına yardımcı bir mobil uygulamanın saha değerlendirmesi yayımlanmıştır (Pundlik vd., 2024). Yoldaki engellerin algılanması ve mesafelerinin tahmini için görme engelli bireylere yönelik yöntemler önerilmiştir (Leong ve Ramasamy, 2023). Kalabalık kamusal alanda görme engelli yayayı diğer yayaların yürüyüş davranışını anlayarak yönlendiren bir sistem de bu adımla ilişkilidir (Kayukawa vd., 2020). Doğru otobüsü belirleme adımında, otobüsü ve hat numarasını tanımaya dayalı çok sayıda çalışma vardır: otobüsün ön yüzünü tespit edip görüntü iyileştirme, karakter tanıma ve önceden tanımlı hat listesiyle düzeltmeyi birleştiren bir sistem (Shafique vd., 2025), otobüs tespiti ve hat numarası tanıma için bir elektronik seyahat yardımcısı (Bhatlawande vd., 2023), doğru aracı belirlemek için bir yardımcı sistem (Achirei vd., 2023) ve toplu taşıma bağlamında model doğruluğu ile verimlilik dengesini gözeten bir nesne tespiti çalışması (Arifando vd., 2025). Biniş ve yolculuk adımında görme engelli kullanıcılara yönelik bir otobüs rezervasyon hizmetinin tasarımı yayımlanmıştır (Yu vd., 2020).

**Literatürdeki eksiklik ve önerinin bilimsel niteliği.** İncelenen çalışmaların çoğu yolculuğun tek bir adımına odaklanır. Kullanıcı durağa yürüme, doğru hattı bulma ve doğru durakta inme adımları arasında ayrı çözümlere geçmek zorunda kalır. Bu çözümlerin başarımı ortak bir test seti, aynı metrikler ve aynı cihazlar üzerinde karşılaştırılmaz. Önerilen çalışma bu eksikliği üç yolla giderir:

1. **Tek uygulamada yolculuğun üç adımı, ortak ölçüm düzeni.** Durağa yönlendirme ve engel uyarısı, hat numarası okuma ve iniş takibi kullanıcının yolculuk aşamasına göre devreye girer. Hepsi aynı test setiyle, aynı metrik tanımlarıyla ve iki farklı cihazda ölçülür. Böylece adımların başarımı birbiriyle ve cihazla karşılaştırılabilir.
2. **Güvenlik öncelikli tasarım ve ölçüm.** Sistem emin olmadığında yön önermez. Tek karelik bir tespit doğrudan komuta dönüşmez, engel birkaç kare boyunca tutarlı görülmelidir. Mesafe güvenilir değilse üretilmez. Başarım yalnızca ortalamayla değil kötü durumla (P95 gecikme) ve engel varken "temiz" denmesi oranıyla raporlanır.
3. **Yerel toplu taşıma verisinin ölçülmüş sınırlarıyla kullanımı.** Şehrin açık veri portalındaki canlı konum servisleri üzerinde yapılan ön ölçümde yanıtların zaman damgası taşımadığı, araç başına güncellemenin yaklaşık dakikada bir olduğu ve aynı yanıtta tekrarlı araç kimliği görülebildiği saptanmıştır (ayrıntı için bkz. 2.1 ve Ek-1). Bu nedenle iniş takibi telefon konumu ve statik veriye dayandırılır, canlı veri tamamlayıcı kalır. Kentsel ortamda akıllı telefon konum doğruluğunun iyileştirilmesi başlı başına bir araştırma konusudur (Raghuvanshi ve Bisnath, 2024). Bu nedenle konum güvenilirliği sistemin açık bir girdisi olarak ele alınır.

Derinlik tahmininde tek görüntüden çalışan, farklı model boyutlarına sahip güncel yöntemler (Yang vd., 2024a; Yang vd., 2024b) ve kamera iç parametresi gerektirmeden metrik derinlik tahmin etmeyi hedefleyen yöntemler (Piccinelli vd., 2024) cihaz üzerinde kullanılmaya aday olarak değerlendirilecektir. Nesne tespitinde uçtan uca gerçek zamanlı tespit yöntemleri (Wang vd., 2024) ve mobil cihazlar için tasarlanmış görü modelleri (Qin vd., 2024) aday olarak ele alınacaktır. Bu yöntemlerin farklı cihazlarda gecikme ve doğruluk dengesi bu projede ölçülecektir.

**Ulusal öncelikli alanlarla ilişki.** Proje, tek kameradan nesne tespiti, tek görüntülü derinlik tahmini ve optik karakter tanımayı cihaz üzerinde çalıştırdığı için yapay zekâ alanıyla ilişkilidir. `[DOĞRULA: 12. Kalkınma Planı ve 2030 Sanayi ve Teknoloji Stratejisi'nde yapay zekâ ve/veya engelsiz yaşam/erişilebilirlik ile ilgili hangi madde/başlıkla ilişkilendirilebileceği resmî metinden kontrol edilip yazılmalı. Doğrulanmazsa bu paragraf kısaltılmalı.]` Sonuçlar görme engelli bireylerin toplu taşımayı bağımsız kullanmasına katkı sağlayacaktır.

**Kapsam.** Projede yalnızca açık havada, telefon konumunun kullanılabildiği otobüs yolculuğu senaryoları ele alınır: durağa yürüme, durakta doğru hattı bulma ve otobüste doğru durakta inme. Otobüs içi yönlendirme (kapı ve giriş bulma, boş koltuk, kart okutucu ve dur butonu, inme kapısına yönlendirme) ve bina içi konum sistemleri bu projenin kapsamı dışındadır ve ileri çalışma olarak ele alınmıştır (bkz. 5).

**Araştırma soruları ve hipotezler.**

| Araştırma sorusu | Hipotez | Sınama ölçütü |
|---|---|---|
| A. Durağa yönlendirme: Telefon konumu ve rota verisiyle yönlendirme doğru yerde ve zamanda verilebilir mi? Konum güvenilmez olduğunda sistem bunu fark edebilir mi? | **H1.** Manevra komutu, manevra noktasının ±15 m çevresinde ≥ %85 oranında verilir. Konum güvenilmez olduğunda sistem komut yerine uyarı verir. | Nokta tahmini ≥ eşik. Wilson aralığı ayrıca raporlanır. |
| B. Engel uyarısı: Tek kameradan hafif tespit ve tek görüntülü derinlik tahminiyle durağa yürüyen kullanıcıya gecikmesi düşük ve mesafesi güvenilir uyarı verilebilir mi? | **H2.** Uyarı gecikmesi P95 < 250 ms, kare hızı ≥ 10 kare/sn, 0,5–5 m aralığında ortalama mutlak mesafe hatası ≤ 1,0 m. Her iki cihazda ayrı raporlanır. | P95 ve bootstrap aralığı. |
| C. Hat numarası okuma: Yaklaşan otobüsün hat numarası mesafe ve açı değişince cihaz üzerinde okunabilir mi? | **H3.** Hat numarasında tam eşleşme > %90. | Nokta tahmini ≥ eşik. |
| D. İniş takibi: Telefon konumu ve statik veriyle, canlı veri yalnızca tamamlayıcı olarak, inilecek durak zamanında bildirilebilir mi? | **H4.** İniş durağı en az bir durak önceden bildirilir, geç bildirim < %5. Canlı veri açık ve kapalı ayrı raporlanır. | Nokta tahmini, McNemar (canlı veri açık/kapalı). |

Ayrıca tüm adımlarda **engel varken "temiz" denmesi oranı** (yanlış güvenli oranı) izlenir. Hedef eşik ≤ %5'tir ve hiçbir değişiklikte artmamalıdır. Eşiklerin gerekçesi 2.8'de verilmiştir.

## 1.2. Amaç ve Hedefler (en az 350 karakter)

**Amaç.** Görme engelli bireyler için toplu taşıma yolculuğunun üç adımını (durağa yürüme, doğru hattı bulma, doğru durakta inme) tek mobil uygulamada sunan, algılamayı cihaz üzerinde yapan bir araştırma prototipi geliştirmek ve her adımın başarımını ortak bir ölçüm protokolüyle değerlendirmek. Çalışma aynı zamanda bir lisans bitirme projesidir.

**Hedefler.** Hedefler 12 ay içinde ölçülebilir ve ulaşılabilir olacak biçimde şöyle belirlenmiştir:

1. Dört işlev için ortak test setini, gecikme kayıt düzeneğini ve sonuç şablonlarını ilk 3 ayda oluşturmak; her metrik için yaklaşık 70 bağımsız örneğe ulaşmak.
2. Durağa yönlendirmede manevra komutunun ±15 m içinde verilme oranını ≥ %85 düzeyinde göstermek; konum güvensizliği durumunda sistemin komut yerine uyarı verdiğini senaryolarla doğrulamak.
3. Engel uyarısında P95 gecikmeyi < 250 ms, kare hızını ≥ 10 kare/sn, mesafe hatasını ≤ 1,0 m (0,5–5 m aralığında) düzeyinde, tablet ve telefonda ayrı ayrı göstermek; engel varken "temiz" denmesi oranını ≤ %5'te tutmak.
4. Hat numarası okumada tam eşleşmeyi > %90 düzeyine ulaştırmak.
5. İniş bildiriminde geç bildirim oranını < %5 düzeyinde, canlı veri açıkken ve kapalıyken ayrı raporlayarak göstermek.
6. Yolculuğun üç adımını güvenli varsayılanlarla tek uygulamada birleştirmek; yönlendirme ya da veri servisi kesilse bile engel uyarısının sürdüğünü göstermek.
7. Entegre prototipi gözü bağlı gönüllülerle denemek ve görev tamamlama oranını raporlamak.

---

## 2. YÖNTEM (en az 350 karakter)

### 2.1 Ön çalışma ve fizibilite

Şehrin açık veri portalındaki toplu taşıma verisi incelenmiştir. Statik veri (durak listesi, hat güzergâhı, tarifeler) düzensiz güncellenmektedir. Canlı veri için anonim erişimli üç servis (hat bazlı araç konumu, durağa yaklaşan araçlar, hattın durağa yaklaşan araçları) bulunmaktadır. Bir hat ve tek zaman penceresinde (hafta sonu öğleden sonra, yaklaşık 65 sn) yapılan ölçümde servislerin tümü başarılı yanıt vermiş, yanıt süresi çoğunlukla 0,4–0,6 sn olmuş, ancak yanıtlarda zaman damgası bulunmamış, araç başına güncelleme yaklaşık dakikada bir görülmüş, aynı yanıtta iki araç kimliği farklı konumlarla iki kez yer almış ve koordinatlar virgül ondalıklı metin olarak gelmiştir. Şehir içi otobüsün yaklaşık 10 m/sn ilerlediği varsayılırsa dakikalık gecikme yüzlerce metrelik sapma demektir. Bu ölçüm tek hat ve tek zaman penceresi ile sınırlıdır, genellenemez ve çok hatlı ölçümle genişletilecektir (İP5). Bu nedenle iniş takibi telefon konumu ve cihazda önbelleğe alınmış statik veriye dayandırılmış, canlı veri durakta beklerken tamamlayıcı bilgi (hangi hat yaklaşıyor, kaç durak kaldı) olarak kullanılacak biçimde tasarlanmıştır. Ölçüm sonuçları Ek-1'de verilmiştir. Veri lisansı atıf zorunluluğu içerir, atıf uygulamada belirtilecektir. Veri üst bilgisi ile lisans metni arasında çelişki bulunmaktadır ve veri sağlayıcıya sorulacaktır.

Ayrıca uygulamanın modüler iskeleti hazırdır: arayüz, ses çıktısı, kamera önizleme, kayıttan tekrar oynatılabilir kare kaynağı, zamansal tutarlılık denetimli risk değerlendirmesi, uyarı duyuru mantığı ve gecikme kaydı ile tespit, derinlik, rota ve veri kaynağı arayüzleri bulunmaktadır (Ek-2). Tespit modellerine henüz bağlanmamıştır ve uçtan uca gecikme henüz cihazda ölçülmemiştir. 250 ms hedefi ölçülmüş bir sonuç değil tasarım hedefidir ve gerekçesi 2.8'dedir.

### 2.2 Araştırma tasarımı

Dört alt çalışma (A, B, C, D) tek bir ortak ölçüm düzeni üzerinde yürütülür. Her alt çalışma önce kayıtlı veriyle masaüstünde (kayıttan tekrar oynatma), ardından cihazda ve sahada doğrulanır. Algılama kararları cihaz üzerinde alınır. Harita, rota ve toplu taşıma verisi internet kullanabilir, ancak bağlantı kesilirse engel uyarısı sürer. Metrik tanımları ve gecikme kayıt şeması Ek-3'te verilmiştir.

**Ortak test seti:**

- Durağa giden yollardaki sokak ve kaldırım engelleri (sabit ve hareketli), farklı hava ve ışık koşulları
- Bilinen mesafelerde işaretlenmiş referans sahneler (0,5–5 m)
- Hat numarası levhaları, farklı mesafe ve açıda
- Bilinen manevra noktaları olan, durağa giden gerçek yaya rotaları, telefon konum kayıtlarıyla
- Gerçek hat yolculuğu konum kayıtları (durak koordinatlarına karşı)

Görüntülerde yüz ve plaka bulanıklaştırılır. Kişisel veri içerdiği için test seti paylaşılmaz.

### 2.3 Bağımlı ve bağımsız değişkenler

- **Bağımsız değişkenler:** test cihazı (tablet ve telefon), mesafe, açı, ışık/hava koşulu, hat, saat dilimi, canlı verinin açık/kapalı olması.
- **Bağımlı değişkenler:** manevra komutu doğruluğu, uyarı gecikmesi (P95), kare hızı, mesafe hatası, hat tam eşleşme oranı, erken/geç bildirim sayısı, engel varken "temiz" denmesi oranı, pil tüketimi. Gecikme, kare hızı ve pil tüketimi her cihaz için ayrı raporlanır.

### 2.4 Alt çalışmalar

**A. Durağa yönlendirme.** Ticari bir rota hizmeti (arayüz arkasında değiştirilebilir) ve telefon konumuyla kullanıcının bulunduğu yerden seçilen durağa sesli adım adım yönlendirme verilir. Manevra komutunun verildiği nokta ile gerçek manevra noktası arasındaki sapma, rotadan sapmanın fark edilme süresi ve konum doğruluğunun düşük olduğu durumlardaki davranış ölçülür. Rota hizmeti kesilirse ya da konum alınamazsa kullanıcı bilgilendirilir ve engel uyarısı kesilmez.

**B. Engel uyarısı.** Tek kamera karesinden hafif bir tespit modeli ve tek görüntülü derinlik tahmini kullanılır. Aday modeller ortak test setinde aynı metriklerle karşılaştırılır. Tek karelik tespit komuta dönüşmez, engel birkaç kare boyunca tutarlı görülmelidir. Düşük güven, derinlik yokluğu ya da kamera yokluğunda "dur ve çevreyi tara" üretilir. Kritik uyarıda önceden kaydedilmiş kısa ses önce çalar, ayrıntıyı konuşma sentezi sonra söyler. Gecikme, kamera karesinin alınmasından ses çıkışının başlamasına kadar ölçülür ve kötü durum (P95) raporlanır.

**C. Hat numarası okuma.** Cihaz üzerinde optik karakter tanıma kullanılır. Okunan metin, hatların bilinen listesine göre düzeltilebilir (benzer bir yaklaşım Shafique vd., 2025'te kullanılmıştır). Mesafe ve açıya göre tam eşleşme oranı ölçülür. Canlı veriden gelen "yaklaşan hat" bilgisi okumayı doğrulamak için kullanılabilir, tek başına belirleyici değildir.

**D. Durak takibi ve iniş teyidi.** Telefon konumu, cihazda önbelleğe alınmış durak listesi ve hat güzergâhı ile iniş takibi yapılır. Canlı veri yalnızca durakta beklerken tamamlayıcıdır. İstemci kendi istek zamanını kaydeder, belirlenen süreden eski veriyi güvenilmez sayar, tekrarlı araç kimliğinde en yeni kaydı seçer veya reddeder. Güvenilir iniş bildirimi üretilemezse sistem bunu sesli bildirir. Ölçüm çok hatlı, yoğun ve sakin saatlerde, hafta içi ve hafta sonu yapılır. Telefon konum doğruluğu otobüs içinde, bilinen durak koordinatlarıyla ölçülür. Bağlantı kesilmesi (uçak modu) testi yapılır.

### 2.5 İstatistiksel yöntemler

Oran metrikleri için Wilson güven aralığı, sürekli metrikler için bootstrap, ikili sonuçların eşleşik karşılaştırması için McNemar testi (uyuşmayan çiftler üzerinde tam iki terimli test olarak) ve eşleşik sürekli karşılaştırma için Wilcoxon işaretli sıra testi kullanılır. Hesaplamalar, bu yöntemlerin gerçeklemelerini içeren bilimsel hesaplama kütüphanesiyle yapılır (Virtanen vd., 2020), tüm analiz betikleri ortak depoda sürüm denetimi altında tutulur.

**Örneklem büyüklüğü.** Beklenen oran p = 0,90 ve güven aralığı yarı genişliği d = 0,07 için n = (1,96² × p × (1 − p)) / d² ≈ 71 olduğundan her metrik için yaklaşık 70 bağımsız örnek hedeflenir. **Başarı ölçütü, nokta tahmininin eşiği sağlamasıdır.** Güven aralığı belirsizliği göstermek için raporlanır, birincil kanıt olarak kullanılmaz. Bu, aralığın eşiği sağlamasını şart koşan yaklaşıma göre daha zayıf bir kanıt standardıdır ve sonuçlarda açıkça belirtilecektir.

### 2.6 Etik, kişisel veri ve güvenlik

- İnsan katılımlı testler (İP7) etik kurul onayına bağlıdır. Başvuru İP1 içinde 2.–3. ayda yapılır. Onay gecikirse insan katılımı gerektirmeyen ölçümler öne alınır.
- Gönüllüler önce gözü bağlı gönüllülerdir `[ONAY]`. Görme engelli gönüllülerle test, erişim sağlanabilirse ve etik kurul onayıyla yapılır. Testlerde yanında eşlikçi bulunur, güvenli ve kontrollü rota seçilir, kullanıcıya yalnızca güvenli olduğu doğrulanmış komutlar verilir.
- Sokak ve hat kayıtlarında yüz ve plaka bulanıklaştırılır, ham video yerel depoda tutulur.
- Sesli komutların güvenliği danışman gözetiminde, gönüllülerle yapılan pilot oturumlarla belirlenir. Mümkün olursa bir mobilite eğitmeninin görüşü alınır.

### 2.7 Yöntemin çalışma takvimiyle ilişkisi

İP1 önce tamamlanır, çünkü diğer alt çalışmalar ortak test setine ve ölçüm düzeneğine bağlıdır. A (İP2) ve B (İP3) alt çalışmaları 3. ayda başlar ve paralel yürür. C (İP4) 5. ayda, D (İP5) 6. ayda başlar. Entegrasyon (İP6) ölçüm sonuçlarına, kullanılabilirlik testi (İP7) entegre prototipe ve etik kurul onayına bağlıdır.

### 2.8 Başarı ölçütlerinin gerekçesi

Aşağıdaki eşikler tasarım hedefleridir. Gecikme, kare hızı ve mesafe eşikleri için literatürde tek bir kabul görmüş değer bulunmadığından, eşikler kullanıcının hareketinden ve sistemin çalışma biçiminden türetilmiş, varsayımları açık hesaplarla gerekçelendirilmiştir. Hesaplardaki yürüme hızı (1,0–1,4 m/sn) bir varsayımdır. Yaya yürüme hızını inceleyen sistematik bir derleme, hızın ölçüm yöntemine, ortama ve yayanın durumuna (örneğin telefonla ilgilenme, gürültü) bağlı olarak değiştiğini bildirmektedir (Giannoulaki ve Christoforou, 2024). Bu nedenle tek bir hız değerine güvenilmemiş, hız ölçülecektir. İP1'deki pilot yürüyüşlerde gerçek hız telefon konumundan ölçülecek ve eşikler gerekirse bu değerle yeniden doğrulanacaktır. Eşikleri aşmamak için hedeften sapılmayacak, sapma durumunda risk tablosundaki B planları uygulanacaktır.

| Ölçüt | Eşik | Gerekçe |
|---|---|---|
| Uyarı gecikmesi (P95) | < 250 ms | Kullanıcı 1,4 m/sn hızla yürürken 250 ms'de 0,35 m ilerler (1,0 m/sn için 0,25 m). Tek karelik tespit komuta dönüşmediği için engelin birkaç kare tutarlı görülmesi gerekir. Örneğin 10 kare/sn hızda 3 karelik pencere 0,2 sn sürer. Engel ilk göründüğünden sese kadar toplam süre yaklaşık 0,2 + 0,25 = 0,45 sn, yani 1,4 m/sn'de yaklaşık 0,63 m yol demektir. Bu, uyarının verildiği mesafeye (kritik bölge için ≥ 1,5 m varsayılır) göre yarıdan az bir paydır ve kullanıcıya tepki için pay bırakır. Eşik, ortalamaya değil P95'e bağlanmıştır, çünkü güvenlik kötü durumla belirlenir. Kullanıcının tepki süresi bu hesaba dahil değildir ve kullanılabilirlik testinde (İP7) ayrıca gözlenir. |
| Kare hızı | ≥ 10 kare/sn | 1,4 m/sn'de iki kare arasındaki yol 0,14 m'dir. Kare hızı 10'un altına düşerse karelerin arası büyür ve zamansal tutarlılık penceresi uzar. 3 karelik pencerede gecikme 0,3 sn'yi, yol 0,42 m'yi aşar. Aday hafif modeller gerçek zamanlı çalışma (Wang vd., 2024) ve mobil cihaz kullanımı (Qin vd., 2024) için tasarlanmıştır. 10 kare/sn'nin hedef cihazlarda sağlanıp sağlanmadığı bu projede ölçülecektir, ulaşılabilirliği varsayılmaz. |
| Mesafe hatası (0,5–5 m, ortalama mutlak) | ≤ 1,0 m | Uyarı yalnızca mesafe bantlarına (örneğin kritik, yüksek, orta) göre verilir. Bant genişliğinin 1,5–2 m olduğu varsayıldığında ortalama hatası 1,0 m'yi geçmeyen bir tahmin bantları ayırt etmeye yeterlidir. Tek görüntülü metrik derinlik tahmininin farklı sahne ve kameralara genellenmesi güncel bir araştırma konusudur (Piccinelli vd., 2024), bu nedenle başarım hedef cihazda ölçülecektir. Eşik aşılırsa B planı olarak mutlak mesafe yerine yakınlık sınıfı raporlanır. |
| Yanlış güvenli oranı | ≤ %5 ve artmamalı | Engel varken "temiz" demek, güvenliği doğrudan tehlikeye atan tek hata türüdür. Bu oran için literatürde kabul görmüş bir eşik bulunmadığından ilk prototipte ulaşılabilir bir üst sınır olarak %5 seçilmiştir. Asıl ilke, oranın hiçbir değişiklikte artmamasıdır. Belirsiz durumda sistem "dur ve çevreyi tara" üretir, yani belirsizlik yanlış güvenliğe değil temkinli uyarıya çevrilir. |
| Manevra komutu | ±15 m içinde ≥ %85 | 1,4 m/sn'de 15 m yaklaşık 10,7 sn yürümeye eşittir. Komutun manevradan en fazla bu kadar önce ya da sonra verilmesi kullanıcının sapmayı fark edebileceği bir toleranstır. Telefon konumundaki kentsel hata payı da bu toleransın alt sınırını belirler (Raghuvanshi ve Bisnath, 2024 bu hata payının azaltılmasını inceler). |
| Hat numarası tam eşleşme | > %90 | Yanlış hat okunması kullanıcının yanlış otobüse binmesine yol açar. Hat numarasının bilinen hat listesiyle düzeltilebilmesi nedeniyle (Shafique vd., 2025) yüksek bir doğruluk gerçekçi bir hedeftir. Eşik, örneklem hesabında kullanılan beklenen oranla (p = 0,90) tutarlıdır. |
| Geç iniş bildirimi | < %5 ve ≥ 1 durak önceden | Geç bildirim kullanıcının inecek durağı kaçırması demektir. Bir durak önceden bildirim, kullanıcıya eşyasını toplama ve inme kapısına yönelme süresi tanır. Telefon konumuna dayalı takip için canlı verinin seyrek güncellenmesi (Ek-1) nedeniyle bu eşik canlı veri kapalıyken de sağlanmalıdır. |

---

## 3. PROJE YÖNETİMİ

## 3.1 Çalışma Takvimi

Proje süresi 12 aydır. Alt çalışmalar iki kişilik ekip arasında paylaştırılmıştır. Durağa yönlendirme (İP2), durak takibi ve iniş teyidi (İP5) ve güvenli entegrasyonun (İP6) sorumlusu uygulama geliştiricisi ekip üyesidir. Ortak test altyapısı (İP1), engel uyarısı (İP3) ve hat numarası okumanın (İP4) sorumlusu model araştırma ve ölçüm tarafını yürüten ekip üyesidir. Kullanılabilirlik testini (İP7) iki ekip üyesi birlikte yürütür. Her pakette diğer ekip üyesi destek verir.

| İş paketi | Ad ve ana faaliyetler | Süre (ay) | Başarı ölçütü | Başarıya katkı (%) |
|---|---|---|---|---|
| İP1 | Ortak test altyapısı ve ölçüm düzeneği: etiketli sahneler, gecikme kaydı, sonuç şablonları, pilot yürüyüşlerle yürüme hızı ölçümü, etik kurul başvurusu | 1–3 | Tüm kategorilerde etiketli sahneler hazır, her metrik için yaklaşık 70 bağımsız örnek toplandı, gecikme kaydı çalışıyor, yürüme hızı ölçüldü, etik kurul başvurusu yapıldı | 12 |
| İP2 | Durağa yönlendirme | 3–6 | Manevra komutu ±15 m içinde ≥ %85 oranında verildi, konum güvensizliği senaryolarında uyarı doğrulandı | 20 |
| İP3 | Engel uyarısı | 3–7 | P95 gecikme < 250 ms, ≥ 10 kare/sn, mesafe hatası ≤ 1,0 m, iki cihazda ayrı raporlandı, engel varken "temiz" denmesi ≤ %5 | 20 |
| İP4 | Hat numarası okuma | 5–7 | Tam eşleşme > %90 | 10 |
| İP5 | Durak takibi ve iniş teyidi, çok hatlı canlı veri ölçümü | 6–9 | Geç bildirim < %5, en az bir durak önceden bildirim, canlı veri açık ve kapalı ayrı raporlandı | 10 |
| İP6 | Güvenli entegrasyon ve yolculuk adımları arası geçiş | 9–10 | Yolculuğun üç adımı tek uygulamada güvenli varsayılanlarla çalışıyor, yönlendirme veya veri servisi kesilince engel uyarısı sürüyor | 12 |
| İP7 | Kullanılabilirlik testi (etik kurul onayına bağlı) | 10–12 | Gözü bağlı gönüllülerle görev tamamlama oranı raporlandı, tüm hedef eşikler entegre prototipte doğrulandı | 16 |
| | **Toplam** | | | **100** |

Katkı dağılımı yolculuk adımlarına göre dengelidir: durağa yürüme (yönlendirme ve engel uyarısı) %40, doğru hattı bulma %10, doğru durakta inme %10. Kalan %40 ortak altyapı, entegrasyon ve kullanılabilirlik testidir.

## 3.2. Risk Yönetimi

| Risk | B Planı |
|---|---|
| Derinlik tahmini kalibrasyonu sapar | Mutlak mesafe yerine yakınlık sınıfları (yakın/orta/uzak) raporlanır. Bu bir yöntem değişikliğidir, hedefte mesafe hatası yerine sınıf doğruluğu ölçülür. Güvenilmeyen mesafe hiçbir durumda üretilmez. |
| P95 gecikme hedefi aşılır | Model küçültme, nicemleme ve giriş çözünürlüğünü düşürme uygulanır. Hedeften sapılmaz. |
| Telefon konumu kentte veya otobüste yetersiz kalır | Konum güvensizse yön önerilmez, kullanıcı bilgilendirilir. Önbellekteki rota ve durak verisiyle devam edilir. |
| Canlı toplu taşıma verisi bayat, süreksiz veya tekrarlı | Canlı veri yalnızca tamamlayıcıdır. Bayat veri reddedilir. İniş takibi telefon konumu ve statik veriyle sürer. |
| Rota hizmeti kesilir veya kullanım kotası aşılır | Engel uyarısı etkilenmez. Navigasyon durumu kullanıcıya bildirilir. Rota sağlayıcısı arayüz arkasında değiştirilebilir. |
| Etik kurul onayı gecikir | İnsan katılımı gerektirmeyen ölçümler öne alınır. İP7 takvimin sonuna doğru kayar. |
| Gönüllüye, özellikle görme engelli gönüllüye ulaşılamaz | Gözü bağlı gönüllülerle başlanır. Sonuçlarda sınırlılık olarak belirtilir. |
| 3.–7. aylarda iş yükü yığılır (İP2, İP3, İP4 çakışır) | Aylık gözden geçirme yapılır. Gerekirse İP4 ötelenir. |
| Sesli komutların güvenliği kanıtlanamaz | Gönüllü pilotlar ve danışman gözetimi. Emin olunmayan komut verilmez. |
| Statik toplu taşıma verisi güncel değil | Hat değişikliği tespitinde kullanıcıya belirsizlik bildirilir. Veri sürümü kayıt altına alınır. |
| Gerçek yürüme hızı varsayılan aralığın dışında çıkar | Gecikme ve kare hızı eşiklerinin gerekçesi (2.8) gerçek hızla yeniden hesaplanır, eşikler ve sonuçlardaki yorum buna göre açıkça güncellenir. |

## 3.3. Araştırma Olanakları

Orta seviye bir tablet (geliştirme ve kalibrasyon) ve bir akıllı telefon (yürüyüş ve otobüs yolculuğu testlerinde asıl hedef cihaz), ekip üyelerinin bilgisayarları, ortak sürüm denetim sistemi, ölçüm araçları (mesafe işaretleri, ölçüm şeridi). Gerekirse üniversite altyapısı ya da bulut hesaplama `[ONAY]`. Başvuruya ek olarak sunulan ön çalışma materyalleri (Ek-1, Ek-2, Ek-3) projenin başlangıç noktasını oluşturur.

---

## 4. ARAŞTIRMA ÖNERİSİNİN YAYGIN ETKİSİ

Çıktılar, amaçlara göre dört kategoride sunulmuştur.

| Kategori | Çıktı | Ölçüt |
|---|---|---|
| Bilimsel ve teknik | Durağa yönlendirme, engel uyarısı, hat okuma ve durak takibi için tekrarlanabilir ölçüm protokolü ve teknik rapor. Bulgular ileride bilimsel yayına dönüştürülmeye temel oluşturur. | 1 teknik rapor. Ana metrikler: doğruluk, engel varken "temiz" denmesi oranı, mesafe hatası, P95 gecikme, durak hatası |
| Teknolojik | Türkçe ve erişilebilir arayüzlü, araç ve durakta ek donanım gerektirmeyen, yolculuğun üç adımını kapsayan tek mobil prototip | Hedef eşikleri sağlayan çalışan prototip |
| Toplumsal | Görme engelli bireylerin toplu taşımayı bağımsız kullanmasına katkı. Sonuçlar teknik rapor aracılığıyla ve testlere katılan gönüllülerle paylaşılır. | Kullanılabilirlik testinde görev tamamlama oranı |
| Eğitim | Ekibin literatür, tasarım, ölçüm, istatistik ve raporlama adımlarını baştan sona yürütmesi. Çalışma bir lisans bitirme projesi olarak da değerlendirilir. | Yedi iş paketinin takvimde tamamlanması |

Prototip bir ürün değil araştırma çıktısıdır. Başka şehirlere uyarlanabilirlik (arayüz hazırdır, veri biçimi şehre göre değişebilir) ileri çalışmadır ve bu projede ölçülmeyecektir. Kişisel veri içerdiği için test seti paylaşılmaz.

---

## 5. BELİRTMEK İSTEDİĞİNİZ DİĞER KONULAR

**Bitirme projesi.** Bu çalışma, proje ekibinin lisans bitirme projesidir. Bitirme projesi kapsamında yazılım geliştirme ve model araştırması aynı ekip tarafından, aynı danışman gözetiminde yürütülmektedir. 2209-A desteği, bu çalışmanın ölçüm düzeneği, saha verisi toplama ve kullanılabilirlik testi bölümlerinin yürütülmesini mümkün kılacaktır. `[ONAY: bitirme projesi ile 2209-A çıktılarının ayrımı ve aynı çıktının iki yerde değerlendirilmesinin sakıncası olup olmadığı danışmanla teyit edilmeli, bölüm/kurum adı yazılmamalı]`

**Kapsam dışı ve ileri çalışma.** Otobüs içi yönlendirme (kapı ve giriş bulma, boş koltuk, kart okutucu ve dur butonu, inme kapısına yönlendirme) bu projede ele alınmayacaktır. Bu parçalar için etiketli veri, model ve çekim izni henüz yoktur. Yolcu yüzleri nedeniyle kişisel verilerin korunması ve etik kurul gereksinimleri ile işletmeci izni gerekir. Hareket hâlindeki araçta verilecek sesli komutun güvenliği uzman görüşü ve gönüllü pilotlarla belirlenmelidir. Bu çalışmanın ortak test altyapısı ve ölçüm protokolü, ileride bu işlevlerin ölçülmesi için temel oluşturacak biçimde tasarlanmıştır. Bina içi konum sistemi kullanılmayan navigasyon ve toplu taşıma dışındaki genel amaçlı yaya navigasyonu da kapsam dışıdır.

---

## 6. EKLER

Başvuruya, projenin başlangıç noktasını gösteren üç ön çalışma eki eklenmiştir (PDF olarak yüklenir, bkz. `ekler/`):

- **Ek-1. Canlı toplu taşıma verisi ön ölçümü.** Veri kaynakları, ölçüm koşulları, sonuçlar ve sınırlılıklar. İniş takibinin neden telefon konumu ve statik veriye dayandırıldığını gösterir.
- **Ek-2. Yazılım iskeleti ve güvenlik mimarisi.** Modül sınırları, engel uyarısı yolunun yönlendirmeden bağımsızlığı, güvenli varsayılan davranışlar ve şu anki geliştirme durumu (nelerin hazır, nelerin henüz ölçülmediği).
- **Ek-3. Ölçüm protokolü.** Ortak test seti kategorileri, metrik tanımları, gecikme kayıt şeması ve sonuç şablonları.

---

## KAYNAKLAR

> TYBS'de "Kaynakça" adımına yapıştır. Tüm kaynaklara yukarıdaki metinde atıf vardır (Abidi, Achirei, Arifando, Bhatlawande, Budrionis, Giannoulaki, Kayukawa, Leong, Piccinelli, Pundlik, Qin, Raghuvanshi, Shafique, Varer, Virtanen, Wang, WHO, Yang 2024a, Yang 2024b, Yu). DOI'si olanlarda DOI zorunludur. Biçim: yazarın soyadına göre alfabetik. 19 kaynak 2020 sonrasıdır, biri (WHO, 2019) güncel durumu veren resmî rapordur.

Abidi, M. H., Siddiquee, A. N., Alkhalefah, H. ve Srivastava, V. 2024. "A comprehensive review of navigation systems for visually impaired individuals", Heliyon, 10 (11), e31825. DOI: 10.1016/j.heliyon.2024.e31825

Achirei, E., Aioane, D. ve Alboaie, L. 2023. "V2IP: an assistive system for visually impaired individuals to identify the correct vehicle in public transportation", Procedia Computer Science, 225, 4035–4042. DOI: 10.1016/j.procs.2023.10.399

Arifando, R., Eto, S., Tibyani, T. ve Wada, C. 2025. "Improved YOLOv10 for Visually Impaired: Balancing Model Accuracy and Efficiency in the Case of Public Transportation", Informatics, 12 (1), 7. DOI: 10.3390/informatics12010007

Bhatlawande, S., Agrawal, H., Jagdale, A., Agrawal, A. ve Shilaskar, S. 2023. "Electronic Travel Aid for Bus Detection and Bus-Route Number Recognition for Blind People", Lecture Notes in Electrical Engineering, 71–78. DOI: 10.1007/978-981-99-3656-4_8

Budrionis, A., Plikynas, D., Daniušis, P. ve Indrulionis, A. 2022. "Smartphone-based computer vision travelling aids for blind and visually impaired individuals: A systematic review", Assistive Technology, 34 (2), 178–194. DOI: 10.1080/10400435.2020.1743381

Giannoulaki, M. ve Christoforou, Z. 2024. "Pedestrian Walking Speed Analysis: A Systematic Review", Sustainability, 16 (11), 4813. DOI: 10.3390/su16114813

Kayukawa, S., Ishihara, T., Takagi, H., Morishima, S. ve Asakawa, C. 2020. "Guiding Blind Pedestrians in Public Spaces by Understanding Walking Behavior of Nearby Pedestrians", Proceedings of the ACM on Interactive, Mobile, Wearable and Ubiquitous Technologies, 4 (3), 1–22. DOI: 10.1145/3411825

Leong, X. ve Ramasamy, R. K. 2023. "Obstacle Detection and Distance Estimation for Visually Impaired People", IEEE Access, 11, 136609–136629. DOI: 10.1109/ACCESS.2023.3338154

Piccinelli, L., Yang, Y.-H., Sakaridis, C., Segu, M., Li, S., Van Gool, L. ve Yu, F. 2024. "UniDepth: Universal Monocular Metric Depth Estimation", 2024 IEEE/CVF Conference on Computer Vision and Pattern Recognition (CVPR), 10106–10116. DOI: 10.1109/CVPR52733.2024.00963

Pundlik, S., Shivshanker, P., Traut-Savino, T. ve Luo, G. 2024. "Field Evaluation of a Mobile App for Assisting Blind and Visually Impaired Travelers to Find Bus Stops", Translational Vision Science & Technology, 13 (1), 11. DOI: 10.1167/tvst.13.1.11

Qin, D., Leichner, C., Delakis, M., Fornoni, M., Luo, S., Yang, F., Wang, W., Banbury, C., Ye, C., Akin, B., Aggarwal, V., Zhu, T., Moro, D. ve Howard, A. 2024. "MobileNetV4: Universal Models for the Mobile Ecosystem", Computer Vision – ECCV 2024, Lecture Notes in Computer Science, 78–96. DOI: 10.1007/978-3-031-73661-2_5

Raghuvanshi, A. ve Bisnath, S. 2024. "Improving smartphone positioning accuracy by adapting measurement covariance with t-test on innovations", GPS Solutions, 29 (1), 38. DOI: 10.1007/s10291-024-01795-4

Shafique, S., Bailo, G. L., Gori, M., Sciortino, G. ve Del Bue, A. 2025. "Enhancing Mobility for the Blind: An AI-Powered Bus Route Recognition System", Algorithms, 18 (10), 616. DOI: 10.3390/a18100616

Varer, A. ve Akyıldız Alçura, G. 2024. "Public Bus Transportation Systems During the Pandemic: Barriers For Passengers with Disabilities", İDEALKENT, 16 (43), 153–179. DOI: 10.31198/idealkent.1333521

Virtanen, P., Gommers, R., Oliphant, T. E. vd. 2020. "SciPy 1.0: fundamental algorithms for scientific computing in Python", Nature Methods, 17 (3), 261–272. DOI: 10.1038/s41592-019-0686-2

Wang, A., Chen, H., Liu, L., Chen, K., Lin, Z., Han, J. ve Ding, G. 2024. "YOLOv10: Real-Time End-to-End Object Detection", Advances in Neural Information Processing Systems 37 (NeurIPS 2024), 107984–108011. DOI: 10.52202/079017-3429

WHO. 2019. World report on vision. Geneva: World Health Organization. ISBN: 978-92-4-151657-0. `[URL ve erişim tarihi eklenmeli]`

Yang, L., Kang, B., Huang, Z., Xu, X., Feng, J. ve Zhao, H. 2024a. "Depth Anything: Unleashing the Power of Large-Scale Unlabeled Data", 2024 IEEE/CVF Conference on Computer Vision and Pattern Recognition (CVPR), 10371–10381. DOI: 10.1109/CVPR52733.2024.00987

Yang, L., Kang, B., Huang, Z., Zhao, Z., Xu, X., Feng, J. ve Zhao, H. 2024b. "Depth Anything V2", Advances in Neural Information Processing Systems 37 (NeurIPS 2024), 21875–21911. DOI: 10.52202/079017-0688

Yu, C., Li, Y., Huang, T.-Y., Hsieh, W.-A., Lee, S.-Y., Yeh, I.-H., Lin, G. K., Yu, N.-H., Tang, H.-H. ve Chang, Y.-J. 2020. "BusMyFriend: Designing a Bus Reservation Service for People with Visual Impairments in Taipei", Companion Publication of the 2020 ACM Designing Interactive Systems Conference, 91–96. DOI: 10.1145/3393914.3395879
