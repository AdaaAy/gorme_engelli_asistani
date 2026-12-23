# G02: Hedef sınıflar ve etiketleme rehberi

Tarih: 28 Kasım 2026. Durum: ekip değerlendirmesine açık taslak.
Bu belge ilk veri toplama ve etiketleme turunu tanımlar. Görüntü örnekleriyle
bağımsız etiketleme karşılaştırması henüz yapılmadı; G02 tamamlanmış değildir.
İlk hedef listesi 28 Kasım 2026'da kullanıcı tarafından seçildi. Sınıf seçimi,
model başarımının veya güvenli kullanımın kanıtı değildir. Etiket kuralları ve
ekip karşılaştırması henüz tamamlanmadı.

## Mevcut sözleşme ve seçilen ilk sınıflar

Kimlikler `ml/vision-prototype/android/app/src/main/assets/models.json`
dosyasındaki etiketlere aittir. Temel model ortak etiket listesini, genişletilmiş
model kendi listesini kullanır. Eşleme `OnnxProviders.kt` içinde etiket metniyle
yapılır; sayı doğrudan `ObstacleClass` sıra numarası değildir. Yeni eğitimde
kimlikler değişebilir; modelle birlikte sürümlü eşleme teslim edilmelidir.

Seçim numarası, kullanıcıya gösterilen 1–97 listesindeki numaradır; mevcut
model kimliği bu numaradan bir eksiktir. Mevcut listeden 31 sınıf seçildi.
Kullanıcının sonraki kararıyla Otobüs durağı hedefi Durak tabelası ve Durak
kabini olarak ayrıldı; eğitim hedefi toplam 32 sınıftır. Aşağıdaki tablo,
yeni eğitim kimliklerini değil mevcut modeldeki karşılıkları gösterir. Girilen çift virgül
boş giriş olarak atlandı; 58 ve 59 sıralaması sınıf seçimini değiştirmez.

| Seçim no | Mevcut model kimliği | Model etiketi / Türkçe ad | Mevcut ortak sınıf |
|---|---|---|---|
| 1 | 0 | person / kişi | PERSON |
| 2 | 1 | bicycle / bisiklet | BICYCLE |
| 3 | 2 | car / araba | CAR |
| 4 | 3 | motorcycle / motosiklet | MOTORCYCLE |
| 6 | 5 | bus / otobüs | BUS |
| 8 | 7 | truck / kamyon | OTHER |
| 10 | 9 | traffic light / trafik ışığı | OTHER |
| 11 | 10 | fire hydrant / yangın musluğu | OTHER |
| 12 | 11 | stop sign / dur levhası | OTHER |
| 15 | 14 | bird / kuş | OTHER |
| 16 | 15 | cat / kedi | OTHER |
| 17 | 16 | dog / köpek | OTHER |
| 29 | 28 | suitcase / valiz | OTHER |
| 57 | 56 | chair / sandalye | CHAIR |
| 58 | 57 | couch / kanepe | OTHER |
| 59 | 58 | potted plant / saksı bitkisi | OTHER |
| 68 | 67 | cell phone / cep telefonu | OTHER |
| 81 | 80 | Direk | POLE |
| 82 | 81 | Yol babası | OTHER |
| 83 | 82 | Çöp kutusu | OTHER |
| 84 | 83 | Bariyer | OTHER |
| 85 | 84 | Trafik konisi | OTHER |
| 86 | 85 | Elektrikli scooter | OTHER |
| 87 | 86 | Merdiven | STAIRS |
| 88 | 87 | Kaldırım kenarı | CURB |
| 89 | 88 | Çukur | HOLE |
| 90 | 89 | Açık rögar | HOLE |
| 91 | 90 | Ağaç | OTHER |
| 94 | 93 | Kapı | OTHER |
| 95 | 94 | Otobüs durağı | OTHER |
| 96 | 95 | Yaya geçidi | OTHER |

Önceki öneride bulunan bank seçilmedi. Hissedilebilir zemin, ağaç dalı ve
tente de seçilen listede yoktur. Bu kayıt yalnız hedef listesini belirler;
uygulamada mevcut tespitler filtrelenmedi, model veya sınıf kimlikleri değişmedi.
Var olan bir enum değeri, modelin o sınıfı güvenilir algıladığını göstermez.
80–96 model kimlikleri yalnız genişletilmiş model listesine aittir.

Kullanıcı, Durak tabelası ve Durak kabininin ayrı sınıflar olmasını kararlaştırdı.
Yeni etiketlemede belirsiz Otobüs durağı sınıfı kullanılmayacak. Mevcut modelin
94 kimliği bu iki sınıfa otomatik olarak ayrılamaz; yeni eğitim kimlikleri ve
ortak uygulama sınıfları henüz atanmadı. Rehberdeki levha/kabin geometri
kuralları bu iki hedef için geçerlidir; görüntülerle doğrulama bekliyor.
Trafik ışığı sınıfının seçilmesi kırmızı/yeşil ayrımı veya güvenli geçiş komutu
uygulandığı anlamına gelmez; yaya geçidi tespiti de geçiş güvenliğini kanıtlamaz.

OTHER, güvenli veya önemsiz anlamına gelmez. Mevcut risk değerlendirici
OTHER tespitlerini de güven ve zamansal tutarlılık koşullarıyla işler.

## Bildirim ve durak kimliği

Mevcut sesli uyarı sınıf adı söylemez. Tüm sınıflar için `Guidance.Warn`,
Türkçe kaynaklardaki yön ve varsa güvenilir mesafe ile genel engel uyarısına
dönüşür. Kritik riskte başına “Dur!” eklenir. Güvenilir mesafe yoksa risk
akışının güvenli varsayılanı StopAndScan'dir. Yeni nesneye özel anonslar bu
taslakla uygulanmış sayılmaz; zamansal tutarlılık ve mesafe doğrulaması gerekir.

Durak tabelası yalnızca görsel bir adaydır. Doğru ESHOT durağına bağlamak için
`app` katmanında konum doğruluğu, statik durak koordinatları, hat/yön ve varsa
okunan durak kodu birlikte değerlendirilmelidir. Çelişki veya birden fazla
adayda kimlik belirsiz kalır; “doğru duraktasınız” teyidi verilmez. Eşikler
rota/veri entegrasyonunda ölçülerek belirlenecek; perception modülü transit
veya navigation modülüne bağımlı yapılmayacak.

## Geometri ve etiket kuralları

- Kutu koordinatları, yönü düzeltilmiş özgün görüntü üzerinde tutulur.
  Görünür bölümün sıkı kutusu çizilir; görünmeyen uzantılar tahmin edilmez.
  Kaynak boyutu, nesne kimliği, sınıf, örtülme ve kesilme bilgisi saklanır.
- Kaldırım alanı yürünebilir yükseltilmiş yüzeydir; poligonla tanımlanır.
  Kaldırım kenarı iki yüzeyin görünür sınırıdır; çizgiyle tanımlanır. Yükseklik
  değişimi yukarı/aşağı/belirsiz niteliğidir; yalnız görüntüden santimetre atanmaz.
  Çizgiden kutu türetilecekse dönüşüm kuralı eğitimden önce sürümlenir.
- Merdiven, basamaklar bütünüdür; her basamak ayrı nesne yapılmaz.
  Çıkış/iniş yönü yalnız açıkça anlaşılabiliyorsa nitelik olarak işaretlenir.
- Çukur, yüzeyde görünen açıklık/çöküntüdür. Açık rögar, kapaksız veya kapağı
  kaymış erişim açıklığıdır. Aynı açıklık iki sınıfla etiketlenmez. Kapalı ve
  yüzeyle aynı seviyedeki kapak, zor negatif örneğidir. Durumu anlaşılmayan
  kapak “kapalı” kabul edilmez; incelemeye ayrılır.
- Scooter ile üzerindeki kişi ayrı nesnelerdir. Dik duran veya yerde yatan
  scooter aynı sınıftadır; duruş niteliği ayrılır. Motosikletle karıştırılmaz.
- Durak tabelasının kutusu levhayı, kabinin kutusu kabin yapısını kapsar.
  Taşıyıcı direk ayrı POLE nesnesi olarak etiketlenir. Bütün durak alanına tek
  nesne kutusu çizilmez; tabela üzerinde durak kodu varsa ayrı metin alanıdır.
- Kısmen görünen nesne, sınıfı ayırt edilebiliyorsa görünür kutu ve örtülme
  niteliğiyle etiketlenir. Ayırt edilemiyorsa sınıf tahmini yapılmaz; inceleme
  bölgesi saklanır ve negatif eğitim örneği olarak kullanılmaz.
- Çok küçük nesnede sabit bir piksel eşiği bu aşamada kabul edilmez. Özgün
  boyutta sınıfı seçilemiyorsa incelemeye ayrılır; seçilebiliyorsa kutusu ve
  küçük nesne niteliği korunur. 320/640 girişte görünürlük ayrıca incelenir.
- Ayna/cam yansıması gerçek ikinci nesne olarak etiketlenmez; yansıma bölgesi
  ayrı tutulur. Camın arkasında doğrudan görünen gerçek nesne ise engelleyici
  yüzey niteliğiyle kaydedilir. Fiziksel geçilebilirlik yalnız kutudan çıkarılmaz.
- Gölge, yol çizgisi ve kapalı kapak çukur diye etiketlenmez. Cam yüzey veya
  tanımsız tehlike, sınıf listesinde yok diye güvenli alan kabul edilmez.

Etiket dosyasında inceleme bölgeleri ve zor negatifler saklanmalı; seçilecek
eğitim biçimi bu alanları desteklemiyorsa inceleme tamamlanana kadar ilgili
görüntü eğitimden çıkarılmalıdır. Bilinmeyen nesneyi sessizce arka plana atma.

## İlk bağımsız etiketleme turu

Önerilen küçük tur: aynı 20 görüntüyü iki kişi birbirinin etiketlerini
görmeden işler. Grup; tabela/kabin, kenar/alan, açık/kapalı rögar, scooter/kişi,
örtülme, küçük nesne ve yansıma örneklerini içermelidir. Görüntüler izinli
kaynaklardan seçilir; ham kişisel veriler depoya eklenmez.

Örnek kararlar: kabin yanında levha iki ayrı durak nesnesidir; yüzeyle aynı
seviyedeki kapak zor negatiftir; kapağı yana kaymış açıklık açık rögardır;
aynada görünen otobüs fiziksel ikinci otobüs değildir. Bunlar metinsel
örneklerdir, etiketlenmiş görüntü örneklerinin yerini tutmaz.

Uyuşmazlık kaydı şu alanları içermelidir: görüntü/nesne kimliği, A ve B
etiketi, geometri farkı, uyuşmazlık nedeni, ortak karar ve değişen kuralın
sürümü. Sınıf, atlanan nesne, kutu/çizgi/poligon ve belirsizlik kararları ayrı
incelenir. Uzlaşma sonrası aynı görüntüler güncel kurallarla tekrar etiketlenir.

Tamamlamak için ekip seçilen sınıfların etiket tanımlarını netleştirmeli, gerçek görüntülü
örnekler eklemeli ve bağımsız turun uyuşmazlık raporunu hazırlamalıdır.
Yeni model kimlikleri, scooter/durak ortak sınıfları ve mevcut OTHER hedefleri
için uygulama eşlemesi bundan sonra ayrı değişiklikle ele alınır.
