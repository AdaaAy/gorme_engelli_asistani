# Adım Lab 0.9.0 · Derinlik ve işlem süresi

Bu sürüm iki soruyu ayrı ölçer. Telefon güncel mesafe verisi üretiyor mu? Model tahmini o veriyle eşleşecek kadar erken hazır oluyor mu? Bu ölçümler engel kaçırma oranını veya bağımsız kullanım güvenliğini belirlemez.

## AR destekli telefonda ilk deneme

[Ayarlar → Geliştirici araçları](screens/tools.png) içinde **AR derinlik testi** başlatın. Bu deneyde model, yönlendirme, GPS, titreşim ve fotoğraf kaydı kapalıdır. Aydınlık bir ortamda, gören gözlemciyle sabit bir yerde 30 saniye ölçün. Zeminde ayrıntı bulunan bir bölgeyi görecek şekilde telefonu yavaşça yana kaydırın. Hareketli trafik, merdiven ve düşme tehlikesinden uzak durun.

Sonuçlar bölümünde **Analizi göster** seçeneği ölçüm özetini açar. **ZIP kaydet** sayısal verileri içerir. Aynı yerde önce **Canlı test ve kayıtlar → Yalnız sensör → ARCore Raw Depth**, sonra PP veya PIDNet ile ikinci bir ölçüm alın. Bu iki ölçümde ek işlenmiş derinlik seçeneğini kapatın. Böylece karşılaştırma modunun ek yükünü ayırabilirsiniz.

| Gözlem | Kontrol |
|---|---|
| Ham kare sayısı sıfır | Takip, ışık, hareket, cihaz desteği, zaman damgaları ve güven karesi uyuşması. |
| Ham kare var, kabul edilen nokta yok | Boş, düşük güvenli, mesafe dışı veya komşusuz örneklerin sayılarına bakın. |
| İşlenmiş kapsama yüksek, ham kapsama düşük | İşlenmiş görüntüde ara değerler bulunabilir. İşlenmiş alanı geçilebilir saymayın. |
| Nokta var, 3B eşleşme sıfır | Modelin açık olduğunu, maske yaşını, görüntü kalitesini ve takibi kontrol edin. Sensör testinde model kapalıdır. |
| 3B eşleşme var, yön yok | Zemin desteği, kamera eğimi, tehlikeler ve art arda bağımsız doğrulama koşullarını inceleyin. |

Normal akış yalnız ham derinliği kullanır. Karşılaştırma modunda [ARCore AUTOMATIC](https://developers.google.com/ar/reference/java/com/google/ar/core/Config.DepthMode) açılır ve iki görüntü ayrı okunur. [Raw Depth](https://developers.google.com/ar/develop/java/depth/raw-depth) her karede yeni veri sağlamayabilir. Aynı veya eski zaman damgaları sayılır. Ham/işlenmiş doğrudan kıyası yalnız aynı AR karesinde ve zaman damgaları birebir eşleştiğinde yapılır. İki görüntüde de orta bölge örneklerinin 0,2–6 m aralığında kalan payı kullanılır. Sonuç eşleşen çiftlerin ortalamasıdır. İşlenmiş derinlik yalnız ölçüm içindir.

Harita ve uyarılar için ham ölçümde ayrıca güven en az 128/255 olmalı ve bir komşunun mesafesi tutarlı olmalıdır. Yüzey tahmini için 300 ms, derinlik değerlendirmesi için 350 ms sınırları korunur. Yetersiz kapsama, kayıp takip ve eskimiş ölçümler ayrı gösterilir. %1 altındaki kapsama artık sıfıra yuvarlanmaz. diagnostics.csv yaklaşık saniyede bir ve kapanışta toplam sayaçları, en son kapsama ölçümünü ve yaşını kaydeder. Analizde toplamlar için son satırı kullanın.

**0.9.1 ölçüm eki.** AR derinlik testi, eski olduğu için veya güven karesiyle eşleşmediği için atılan ham kareleri rejected.csv dosyasına yazar. Her satırda gecikme, sıfır olmayan piksel sayısı ve güven değeri bulunur. Bu kareler yine atılır. Eşikler, uyarılar ve karar zinciri değişmedi.

**0.9.2 eşleştirme denemesi.** ARCore ham derinliği güncel kamera konumuna yeniden yansıtır, zaman damgası ise son yeni derinliğe aittir ([Google açıklaması](https://developers.google.com/ar/develop/java/depth/raw-depth)). SM-X210 kayıtlarında güven görüntüsü güncel kare zamanını taşıdı ve birebir eşitlik koşulu tüm dolu kareleri eledi. Yalnız AR derinlik testi, aynı kareden alınan ve kare zamanına en çok 10 ms uzak güven görüntüsünü kabul eder. 250 ms ve 128/255 sınırları korunur. Bu kareler ölçülür, uyarı zincirine girmez. distance.csv merkezdeki beşte birlik alanın ortanca mesafesini ham ve işlenmiş derinlik için ayrı yazar.

**0.9.3 engel uyarısı denemesi.** Geliştirici araçlarından ayrıca onaylanarak başlar. Görüntünün ortasındaki beşte üçlük alan dokuz hücreye bölünür. Bir hücrenin işlenmiş derinlikte %20'si veya 128 güveni geçen ham derinlikte %10'u 1,5 metreden yakınsa ve bu 0,3 saniye (ham derinlikte 0,5 saniye) içinde en az üç ölçümde, ölçümlerin en az üçte ikisinde görülürse uyarı verir. İşlenmiş derinlik burada yalnız uyarı ekler. Uyarının veya "göremiyorum" durumunun bitmesi için 1,8 metreden yakın bir şey görülmeyen bir saniyelik güncel ölçüm gerekir. 0,6 saniye geçerli işlenmiş derinlik gelmezse "Dur. Önümü göremiyorum" der. Uygulama yol temiz demez, yön veya mesafe söylemez. Sayılar ilk deneme değerleridir. Diğer modlar değişmedi.

**0.9.4 rota ve tarama denemesi.** Geliştirici araçlarında ayrı bir sayfadan, onayla başlar. Üç parçası vardır.

- **Rota tarifi:** GPS, rota ve pusuladan gelir, derinlik gerektirmez. Engel uyarısı sürerken ve herhangi bir uyarıdan sonraki 3 saniyede rota konuşmaz. Kesilen cümle sonra yeniden söylenir. Rota hatası engel uyarısını durdurmaz. Rota açıkken "Önümü göremiyorum" 8 saniyede bir yinelenir.
- **Engel uyarısı:** 0.9.3 ile aynıdır ve her zaman önce gelir.
- **Dur ve tara:** Uyarı gelince o anki bakış yönüne göre sol, orta ve sağ geçiş ayrı değerlendirilir. Bir tarafın açık sayılması için 0,9–2,1 metre arasında, seçilen omuz genişliği ve paylar boyunca ham derinlikle ölçülmüş zemin gerekir. Aynı koridorda engel olmamalıdır. İşlenmiş derinlik yalnız engel ekler, yüzey modeli yalnız iptal eder. Kullanıcının hemen önündeki 0,9 metrede zemin denetlenmez, yalnız engel aranır. Sonuç sesle, tonla veya TalkBack ile verilmez, ekranda gözlemciye gösterilir ve kaydedilir.

ADR 0012 kaçınma yönünü fiziksel doğrulamaya kadar kapalı tutar. Tarama sonucunun ekranda gösterilmesi bu karardan bilinçli ve sınırlı bir sapmadır, amacı doğrulama verisi toplamaktır. Sesli yön için gözlemcili deneme sonuçları gerekir. `PrototypeSafety` kapısı saha ve yönlendirme modlarında değişmeden çalışır, bu denemeler ondan ayrıdır.

**0.9.5.** İlk tarama denemesinde tablet zemine eğilince uyarı engel kalktıktan sonra da sürdü ve üç taraf da kapalı göründü. Zemin, ham derinlikten ardışık ölçümlerle doğrulanırsa ±15 cm bandı yakın engel sayılmaz. Doğrulanamazsa eski davranış sürer. Bu bant içindeki alçak engeller için uyarı verilmez. Taramada tek tük gürültü noktası bir tarafı kapatmaz, engelin o hücreyi gören karelerin yeterli bölümünde görülmesi gerekir. Yüzey maskesi 0.9.4'te 300 ms sınırını aştığı için hiç kullanılmamıştı, tarama artık 1,5 saniyeye kadar eski maskeyi yalnız iptal için kullanır. Taramanın derinlik noktaları görüntüsüz olarak tablette `scan/` klasörüne yazılır ve ZIP raporuna girmez.

**0.9.6.** İkinci tarama denemesinde (kayıt7) tablet 40–60 derece aşağı bakıyordu. Altı uyarının dördü zemin kaydı yokken başladı ve zemin geri gelince ölçüm hemen normale döndü. Zemin kaydı artık aynı yerde (1,5 m içinde) en çok 10 saniye korunur, yeni ölçüm onunla çelişirse hemen silinir. Zemin bilindiğinde uyarı yalnız vücut genişliği artı pay kadar koridora (varsayılan 84 cm) ve kamera ekseni yerine **yatay** mesafeye bakar. Eski kuralla 45 derece eğik tablet, göz hizasındaki cisme yaklaşık 2,1 metreden uyarıyordu. Zemin bilinmiyorsa 0.9.5 kuralı sürer. **Bilinen bedel:** İşlenmiş derinlik zeminin 30 cm'den az altındaki noktaları tek başına engel saymaz, ham derinlik 15 cm'den itibaren sayar. Koridorun dışındaki cisim için uyarı gelmez. `near.csv` içindeki `cell` artık 5 × 5 ızgaradaki sıradır (0–24). Kaydı yeni kuralla karşılaştırmak için `ScanReplayTest` kullanılır.

**0.9.7.** Parlak zemindeki denemede (kayıt8) ham derinlik neredeyse hiç güvenilir nokta vermedi. İşlenmiş derinlik yine de her pikseli doldurdu. "Ölçüm başladı" denen sürenin %56'sında görüntünün ortası 6 metreden uzak görünüyordu, bu yüzden duvar ve sandalye uyarısı geç geldi. İşlenmiş derinlik artık yalnız son 3 saniyede ham ölçümle desteklenirse (orta alanın en az %2'si) ve 6 metrenin içindeyse görüyor sayılır. Yoksa "Dur. Önümü göremiyorum" denir. Beş kayıtta yeniden oynatıldı: hiçbir engel uyarısı "Ölçüm başladı"ya dönmedi, kayıt8'de göremiyorum süresi 1 saniyeden 71 saniyeye çıktı. **Bilinen bedel:** Tablet hareketsizken yeni ham kare gelmediği için 3 saniye sonra da "göremiyorum" denir. Uyarının erken gelmesini sağlamaz, görmediğini söyler. Kaydı `ADIM_NEAR` ile `ScanReplayTest.guard` yeniden oynatır.

**0.9.8.** Mat zemindeki denemede (kayıt9) ARCore zemini ölçtü, masayı ölçmedi ve uyarı 89 cm'de geldi. İki değişiklik yapıldı.

- **İki kademeli uyarı:** 1,5 metreden yakın engelde yaklaştıkça sıklaşan kısa tık sesi ve titreşim verilir. Yaklaşık 1 metreden yakınsa "Dur. Önünde engel var" denir. Zemin bilinmiyorsa veya zeminde boşluk görülürse "Dur" eskisi gibi 1,5 metrede gelir. Derinlik kesilirse yine "göremiyorum" denir. Rota, tık sırasında yeni cümle söylemez. Yan tarama "Dur" ile başlar. 1,5 metre [Mobilio kodundaki](https://github.com/Harvard-Slade-Lab/Mobilio/blob/main/scripts/DepthImage.cs) uyarı mesafesiyle aynıdır, 1 metre ilk deneme değeridir. **Bilinen bedel:** Doğrulama yaklaşık 0,3 saniye sürdüğü için yürürken "Dur" 1 metreden daha yakında duyulur.
- **Derinlik karşılaştırması:** Ayrı ve onaylı bir ölçümdür. İki Depth Anything V2 modeli saniyede yaklaşık bir kare çalışır, uyarıya girmez. Ölçek ARCore özellik noktalarıyla ve ham derinlikle ayrı ayrı aranır. Metrik modelin ARCore'suz verdiği metre de yazılır (`NONE`). Gözlemci metreyle ölçülen yeri işaretler. Sonuç `pair.csv` dosyasındadır, `review.py` yöntemleri yan yana gösterir. Derinlik noktaları baştan sona `scan/` klasörüne yazılır, görüntü kaydedilmez.

**0.9.9.** Tablet bir saniye boyunca 50 dereceden fazla aşağı bakarsa engel uyarısı denemelerinde "Tableti biraz kaldır" denir, 45 derecenin altında biter. Eşik görüş alanından hesaplandı: kamera 1,3 metredeyken 70 cm'lik masa 50 derecede 2 metreden, 60 derecede ancak 1,2 metreden kareye girer. Cümle engel görülürken söylenmez, sessizliği bekler, 8 saniyede bir yinelenir ve her uyarı onu keser. Uyarı kuralı değişmedi. Eski kayıtlarda bakış açısı ile ham derinliğin doluluğu arasında düzenli bir ilişki bulunmadı, bu cümle ölçüm kalitesini artırma iddiası taşımaz. Açı `near.csv` dosyasında `tilt` sütununa yazılır.

Masa ölçümünde (kayıt10, 0.9.8) tık yaklaşık 1,5 metrede, "Dur" 1,0 metrede geldi. Depth Anything'in göreli modeli ARCore'a yakın sonuç verdi, ama ölçeği ARCore ham derinliğinden aldığı için ARCore'un ölçemediği karelerde sonuç üretmedi ve ortanca yaşı 1,3 saniyeydi. Metrik dış mekân modeli ölçeksiz kullanıldığında 1–2,5 metredeki sahneye 5–6 metre dedi. İkisi de uyarıya bağlanmadı.

**0.9.10.** Tık sesi park sensörü gibi çalışır: 1,5 metrede 0,7 saniyede bir, 0,6 metrede ve daha yakında 0,15 saniyede bir bip verilir. Bip "Dur"dan sonra da sürer, yalnız cümle konuşulurken susar. Cümle 4 saniyede bir yinelenir. "Dur" kuralı ve mesafeleri değişmedi. İlk gerçek ölçüme kadar "Önümü göremiyorum" yerine "Bekle. Tableti yavaşça yana kaydır" denir. Ölçüm bir kez başladıktan sonra kaybolursa eski uyarı gelir. Engel uyarısı denemesi de derinlik noktalarını `scan/` klasörüne yazar. Büyük ekranlı Android sürümleri dikey kilidi yok saydığı için tablet yan çevrilince ekran yeniden kuruluyor ve deneme kesiliyordu. Artık dönme oturumu kapatmaz.

0.9.8 ve 0.9.9 denemelerinde üç duvar ve üç masa yaklaşmasında "Dur" yaklaşık 1–1,4 metrede geldi, kaçırılan olmadı. Bir masa denemesi baştan yanlış uyarı verdiği için sayılmadı. Parlak zeminli koridorda yanlış "Dur" gelmedi, ama ölçüm başladıktan sonraki sürenin yaklaşık yarısında uygulama göremiyordu. Bu yüzden koridor sonucu tek başına düşük yanlış alarm kanıtı değildir.

**0.9.11.** 0.9.10'da iki duvar denemesinde bip duyulmadı: yaklaşma başlar başlamaz uzun "Dur. Önünde engel var" cümlesi geldi ve bipi susturdu. Kayıtlardaki noktalar bunun iki nedenini gösterdi. Parlak zeminde yumuşatılmış derinlik, ham ölçümün zemini gördüğü yerde 0,2–0,5 metre aşağıya çöküyor ve çukur sanılıyordu. Zemin bilinmediğinde de "Dur" 1,5 metrede söyleniyordu.

- Uyarı artık önce biptir: 1,5 metrede 0,5 saniyede bir, 0,6 metre ve daha yakında 0,12 saniyede bir. "Dur" tek kelimedir ve yaklaşık 1 metrede bir kez söylenir. Bip, "Dur" dışındaki her cümleyi keser.
- "Ölçüm başladı. Engelleri kaçırabilirim" cümlesi söylenmez, ekranda kalır. Ölçümün başladığı kısa bir tonla bildirilir. İlk "Bekle" cümlesi ses hazır olur olmaz söylenir.
- Yumuşatılmış derinlikteki bir çukur, oraya giden bakış çizgisi son 5 saniyede ham ölçümle görülmüş zeminden geçiyorsa sayılmaz. Doğrulanamayan çukur yavaş bip verir ve 1 metrede "Dur" dedirtir. Ham ölçümün gördüğü çukur eskisi gibi 1,5 metrede "Dur" dedirtir.
- Zemin bilinmiyorsa "Dur" 1,5 yerine 1,2 metrede gelir, bip yine 1,5 metrede başlar.

Yalnız yumuşatılmış derinliğin gördüğü gerçek bir çukurda "Dur" yarım metre geç gelir. Merdiven ve kaldırım kenarı henüz denenmedi.

**0.9.12.** Dört tarama kaydındaki 803 kararda uygulama hiçbir tarafa "açık" demedi. Gözlemcinin açık işaretlediği 11 tarafın 8'i kapalı, 3'ü belirsiz sayıldı. Kapalı bir taraf önerilmedi, ama hiç öneri olmadığı için bu bir güvenlik kanıtı değildir. Nedenler: yalnız 25–50 dereceye bakılması, tabletin az çevrilmesi ve 2,1 metre kesintisiz zemin istenmesi. Yakındaki bir sandalye bu açılarda beden genişliğindeki her yolu kapatır.

Tarama artık her yanda 90 dereceye kadar bakar, en küçük açık açıyı ekranda gösterir ve 1,5 metre ölçülmüş zemin ister. Görülenler 20 saniye tutulur. Yeterince çevrilmeyen taraf belirsiz kalır ve gözlemciye "Daha çok sola çevir" ya da "Daha çok sağa çevir" yazılır. `scan.csv` açıları ve dönüşü de yazar. Sonuç yalnız gözlemciye gösterilir, sesle söylenmez. Eski işaretli kayıtlarda yeni kural da açık taraf bulmadı, çünkü o kayıtlarda yana yeterince dönülmemişti. Geniş taramanın doğruluğu yeni işaretli kayıtlarla ölçülmelidir.

**0.9.13.** Vistas ile ön eğitilmiş PP (50 Vistas, 7 SANPO turu) model karşılaştırmasına, araştırma testine ve hız testine beşinci model olarak eklendi. Uyarı, tarama ve yönlendirme ekranları değişmedi; canlı model YOLO 7'dir. Eklenme nedeni, eğitimde kullanılmayan 27 SANPO oturumundan 120 karelik ölçümdür (512 × 288, ONNX, dikey kırpma):

| Model | Taşıt yolu → kaldırım ↓ | Kaldırım yakalama ↑ |
|---|---:|---:|
| YOLO 7 | %13,6 | %78,7 |
| PIDNet 5 | %11,9 | %79,4 |
| SwiftNet 10 | %4,2 | %70,9 |
| PP 3 | %15,9 | %78,3 |
| PP Vistas 50 + SANPO 7 | %2,1 | %65,0 |

Kareler baş kamerasından ve bilerek seçilmiş sahnelerdendir; oranlar sahadaki hata oranı değil, sıralama içindir. Dikeyde aynı yol hatasında PP Vistas 6–9 puan daha çok kaldırım buldu, ama oturum yeniden örneklemesinde %95 aralığı sıfırı içeriyor. Bu 120 kare eğitimde veya eşik seçiminde kullanılmamalıdır.

**Göğüs kamerasında bu üstünlük görülmedi.** SANPO-Real resmî test bölümünde, eğitimde ve doğrulamada bulunmayan 30 oturumdan eşit aralıklı 240 elle etiketli kare aynı dikey kırpmayla ölçüldü:

| Model | Taşıt yolu → kaldırım ↓ | Kaldırım yakalama ↑ | Kaldırım kesinliği ↑ |
|---|---:|---:|---:|
| YOLO 7 | %6,4 | %78,6 | %79,2 |
| PIDNet 5 | %6,1 | %78,0 | %75,6 |
| SwiftNet 10 | %4,9 | %75,0 | %81,5 |
| PP 3 | %12,1 | %79,3 | %75,4 |
| PP Vistas 50 + SANPO 7 | %6,2 | %69,6 | %82,2 |

PP Vistas ile YOLO 7 arasındaki yol hatası farkı -0,2 puan (oturum yeniden örneklemesi %95: -2,9 ile +1,8), kaldırım yakalama farkı -9,1 puandır (-16,5 ile -1,3). Tablet göğüs hizasında tutulduğu için bu ölçüm daha uygundur; canlı model YOLO 7 kalır. Kareler yalnız sınav içindir, eğitimde veya eşik seçiminde kullanılmamalıdır.

**0.9.14.** Ekibin kendi sokak görüntülerinde YOLO 7 yola 58 noktanın 28'inde, PP Vistas 1'inde kaldırım dedi. Canlı model PP Vistas oldu; YOLO 7 karşılaştırmada kalır. Zayıf yan: asfalt kaldırımların yarısı tanınmıyor. Uyarı kuralları ve güvenlik kapısı değişmedi. Ayrıntı: [ADR 0014](adr/0014-canli-zemin-modeli-pp-vistas.md).

**0.9.15.** "Yönlendirmeyi başlat" ve "Hedefe git" artık deneme ekranındaki bip ve "Dur" sistemini kullanır. Önceki iki iç mekân kaydında ana ekran, derinlik ve güven damgaları eşleşmediği için yalnız "Veri güvenilir değil" demişti. Eşikler ve güvenlik kapısı değişmedi; tarama sonucu yalnız deneme ekranındadır. Ayrıntı: [ADR 0015](adr/0015-ana-dugmede-bip-ve-dur.md).

**0.9.16.** Zemin cümleleri ("Taşıt yolu olasılığı" gibi) artık bip ile aynı derinlik çiftlerini ve 1 saniyeye kadar eski maskeyi kullanır. Ana düğmede model XNNPACK ile çalışır. Asfalt kaldırımda yanlış "taşıt yolu" uyarısı artabilir. Bip ve "Dur" kuralları değişmedi. Ayrıntı: [ADR 0016](adr/0016-zemin-uyarisi-ayni-derinlik.md).

**0.9.17.** "Taşıt yolu olasılığı" artık kaldırımdan 30 cm'ye kadar alçaktaki zemini de sayar ve 4 metreye kadar bakar. Öteki zemin cümleleri, bip ve "Dur" değişmedi. Asfalt kaldırımda ve yola paralel yürürken gereksiz uyarı artabilir. Ayrıntı: ADR 0016, "Ek: 0.9.17".

**0.9.18.** Oturum Durdur düğmesi dışında bir nedenle biterse üç alçalan ton, titreşim ve "Uyarılar durdu" cümlesi gelir. Bip ve "Dur" değişmedi. Ayrıntı: [ADR 0017](adr/0017-uyarilar-durdu-isareti.md).

**0.9.19.** Ana sayfaya "İnsan ve araç tanıma" gösterim ekranı eklendi. Uyarılara bağlı değildir, mesafe söylemez, kayıt tutmaz. Ayrıntı: [ADR 0018](adr/0018-insan-arac-gosterim-ekrani.md).

**0.9.20.** Canlı zemin modeli PP Vistas 50 + SANPO 9 + Dikey 10 oldu; karşılaştırmadaki YOLO da Vistas 62 + SANPO 7 + Dikey 10 ile yenilendi. Ayrıntı: [ADR 0019](adr/0019-yeni-zemin-modelleri.md).

**0.9.21.** Karanlıkta ve zemin modeli durduğunda cümle, ses kısıkken başlangıç uyarısı, Türkçe ses yokken ayırt edilen tonlar eklendi. Bip ve "Dur" değişmedi. Ayrıntı: [ADR 0020](adr/0020-gorememe-ve-ses-uyarilari.md).

**0.9.22.** İnsan ve araç tanıma ekranı cihaz yan tutulduğunda da görüntüyü modele dik verir. Yan görüntüde insan bulunmuyordu.

**0.10.0.** Kullanıcı ekranları yeniden yapıldı: ana ekranda yalnız "Yürü", "Hedefe git" ve "Ayarlar" var. Araştırma ekranları **Ayarlar → Geliştirici araçları** altındadır. Bu belgede "ana sayfada" denen araştırma adımlarını orada arayın. Gözlemci işaretleri için **Gözlemci ekranı** seçeneğini açın. Uyarı kuralları değişmedi. Ayrıntı: [ADR 0021](adr/0021-kilavuz-tasi-arayuzu.md).

## Model hızını ölçmek

1. Ana sayfada modeli seçin. **Telefon hız testi** kamerayı açmadan iki sabit yapay girdiyle CPU4, XNNPACK, NNAPI ve NNAPI FP16 seçeneklerini sırayla dener. SwiftNet için iki giriş boyutunu da çalıştırır.
2. Her seçenekte üç ısınma ve 12 ölçüm yapılır. Önişleme, çıkarım ve son işlem süreleri dahildir. 12 örneğin P95 değeri bu kısa testin en yavaş örneğidir. Aynı giriş boyutundaki CPU sonucu ile en düşük piksel uyumu %99 altında kalan, işlemciye geri dönen veya aşırı ısınan seçenekler öneriden çıkarılır. Yüksek ısıda test durur. bench.csv kullanılan yolu ve sonucu saklar.
3. Sonuç otomatik uygulanmaz. **Canlı test ve kayıtlar** bölümünde işlem motorunu seçin. İki aşamalı PP ve YOLO seçeneği NNAPI ile kullanılır. SwiftNet için ana sayfada 256 × 256 seçilebilir. İlk ayar tam boyut ve CPU4'tür. Dört modelin kayıttan tekrarında her zaman 512 × 288 ve CPU4 kullanılır. [NNAPI](https://onnxruntime.ai/docs/execution-providers/NNAPI-ExecutionProvider.html) ve [XNNPACK](https://onnxruntime.ai/docs/execution-providers/Xnnpack-ExecutionProvider.html) işlemciyle birlikte çalışabilir. Donanımın gerçek iş dağılımı bu testte ölçülmez.
4. Sabit düzenekte motor seçeneklerini aynı koşullarda sınayın. Test sırasını tersine çevirip tekrarlayın. 15–30 dakika boyunca hız, ısı, bellek ve eşleşmeyi ayrıca ölçün. Telefonda kısa özet, ilk üç örneği hariç tutarak ilk ve son sonuç arasındaki hızı ve yukarı yuvarlanmış P95 maske yaşını kullanır. USB raporunda hız, health.csv ölçüm aralığından hesaplanır. Canlı hedef en az 5 tahmin/sn ve P95 yaş en çok 300 ms. Kamera saati bilinmiyorsa gecikme hedefi doğrulanmaz.

CameraX önizlemesi ayrı bir akıştır. Gecikmiş maske yalnız ait olduğu karenin üzerinde çizilir. Küçük kareye dokunarak büyütün. Cihaz eşzamanlı CameraX akışını kabul etmezse uygulama analiz görüntüsüne döner. AR canlı testinde aynı AR oturumunun görüntüleri model işçisini beklemeden önizlenir. AR ve normal kamera aynı anda açılmaz. Isı ve son işlem süreleri model örnekleme hızını sınırlar.

## SwiftNet E10 ölçümleri

Aynı ağırlıklar ve üç ölçek korunur. Standart yol 512 × 288 girişe ek düşey dolgu uygular. Kare giriş 256 × 256 olduğu için ek dolgu gerekmez. Konvolüsyon maliyeti yaklaşık 17,16 GMAC'ten 5,74 GMAC'e indi. Bilgisayarda ONNX Runtime CPU, 4 iş parçacığı, iki sabit referans, üç ısınma ve 20 ölçümle ortanca çıkarım 91,82 ms ve 34,44 ms bulundu. Bu süreler yalnızca bu bilgisayardaki model çalışmasını kapsar.

Aşağıdaki deneyde her SANPO görüntüsü ve etiketi ortadan 216 × 288 oranına kırpıldı. Kare model 192 × 256 içerik ve yan dolgu kullandı. Her iki tahmin aynı 216 × 288 etikette ölçüldü. Bu nedenle tam görüntü eğitim sonuçlarıyla doğrudan karşılaştırılmamalı.

| Veri | Giriş | mIoU ↑ | Taşıt yolu → kaldırım ↓ |
|---|---|---:|---:|
| 1.870 doğrulama | 512 × 288 | %49,15 | %10,83 |
| 1.870 doğrulama | 256 × 256 | %48,51 | %4,42 |
| 419 stres | 512 × 288 | %18,44 | %5,09 |
| 419 stres | 256 × 256 | %19,59 | %1,90 |

[Model aktarımı](../tools/swift_mobile.py) sekiz girdi üzerinde PyTorch ve ONNX çıktılarını karşılaştırır. Yerel SANPO önbelleğiyle --evaluate seçeneği yukarıdaki dikey kırpma deneyini yeniler. Stres kümesinde az sayıda oturum bulunduğundan bu sonuç gerçek saha güvenilirliğini belirlemez.

[INT8 ön denemesinde](../tools/swift_int8_probe.py) 48 eğitim karesiyle kalibrasyon, 64 doğrulama ve 64 stres karesiyle ölçüm yapıldı. Stres grubunda FP32 ile ortalama piksel uyumu %93,16, en düşük uyum %72,49 bulundu. Aynı alt kümede taşıt yolunun kaldırım olarak etiketlenmesi %2,11'den %2,50'ye yükseldi. Bu aday APK'ya eklenmedi.

## Tekrar üretme

[Kurulum](../ADIM_LAB.md#yeniden-üretme) sonrası test APK'sındaki SpeedTest iki sabit SANPO karesinde 20 ölçüm yapar. Yalnız test cihazında çalıştırın. Cihaz seçimi için gerekirse adb komutlarına -s ile seri numarası ekleyin.

~~~powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class dev.adim.lab.SpeedTest dev.adim.lab.test/androidx.test.runner.AndroidJUnitRunner
adb logcat -d -s AdimBench:I
~~~

Android üzerinde AR, uzun süreli ısınma ve cihaz hızlandırıcısı ayrı fiziksel doğrulama gerektirir. Bu sürüm bir gözetimli deney aracıdır.
