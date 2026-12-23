# Adım Lab 0.4 · Dış mekânda gözetimli yön deneyi

Bu metin 0.4 sürümünün arşividir. Güncel uygulama ve tamamlanan deneyler [0.5 karşılaştırmasında](YON-05.md) açıklanır.

Bu sürümün amacı, üç hazır modelin aynı karar sistemi üzerinde hangi koşullarda yön önerisi ürettiğini ölçmek. Uygulama bağımsız yürüyüş, araç yoluna çıkma, karşıya geçme veya merdiven kullanma kararı için doğrulanmadı. İki modun sesleri farklıdır. İlk denemeyi gören bir gözlemciyle, trafiğe kapalı ve düz bir alanda sabit durarak yapın.

## Üç kullanım biçimi

| Seçim | Kullanım | Kayıt |
|---|---|---|
| Saha testini başlat | PP-MobileSeg-Tiny, fiziksel tehlikenin geldiği tarafa ağırlık veren tek ton, konuşma ve titreşim | Ölçümler |
| Üç modeli karşılaştır | Aynı 30 saniyelik kaydı üç CPU modelinde sırayla çalıştırma | Onaylı fotoğraf ve 3B kayıt, maskeler ve ölçümler |
| Yön deneyi · GPS ve ses | Üç modelden biriyle deneysel yön oku, merkezde tek uyarı tonu ve ayarlandıysa yönlü çift ton | Ölçümler, rota durumu ve yerel kamera açısı |

**Gelişmiş** bölümünde yalnız sensör deneyi ve engel kontrol aralıkları bulunur. Yön deneyi yüzey bilgisine ihtiyaç duyduğu için yalnız sensör seçimini sunmaz. Karşılaştırma bir rota veya ses deneyi değildir.

## Yön kararı

1. [Navigator](../core/src/main/kotlin/dev/adim/core/Navigator.kt) derinlik, yerel konum ve semantik maskeyi bir araya getirir. Ağ zamanında çalışmazsa fiziksel alarm devam edebilir. Yön önerisi için hem güncel görüntü hem geçerli zemin gerekir.
2. Kalite, hareket doğrultusu, yol kanıtı, olası basamaklar, zemin ve engel çelişkisi, yüksek öncelikli risk ve isteğe bağlı rota durumu kontrol edilir. Mevcut fiziksel tehlike bir GPS isteğiyle geçersiz kılınamaz.
3. Kamera eksenine göre −48° ile +48° arasında altışar derecelik 17 doğrultu taranır. Her aday için 0,65–2,15 m aralığında altı mesafe kesiti ve üç yanal bölgede taze kaldırım kanıtı istenir. Fiziksel engel ve taşıt yolu hücreleri 2,5 m içinde gövde genişliği, 28 cm toplam pay ve yanda ek 8 cm ile kontrol edilir. Hareketli kümelerin sabit hız tahmini 0,2 saniyelik adımlarla 1,6 saniye ileriye taşınır. Bu ayrık örnekler aradaki her noktayı kapsamaz.
4. Geçerli adaylar dönüş miktarı, rota açısına fark, engel açıklığı ve önceki açıya göre puanlanır. Düşük puan tercih edilir. Ön tarafta engel kararı varken düz aday elenir. Uygun doğrultu çıkmazsa ok ve çift ton yoktur. [Kararlılık filtresi](../core/src/main/kotlin/dev/adim/core/Guidance.kt) en az üç derinlik gözlemi, iki farklı maske ve 160 ms uyum ister. Çelişki çıktığında beklemeden yönü kaldırır. Bunlar deney parametreleridir.
5. Kamera yönü gövde doğrultusundan farklı olabilir. Ani dönüş, takip kaybı ve eskimiş ölçümler kararları kesebilir. Tarama alanının dışında kalan bir kavşağı doğrulamak için gözlemci gerekir. Gözlenmeyen yol kesimi veya görünmeyen engel hakkında güvenlik iddiası yoktur.

## GPS, hedef ve veri akışı

- Yerel yön deneyinde konum istenmez. GPS seçildiğinde Android'in [ön plan konum izni](https://developer.android.com/develop/sensors-and-location/location/permissions) kullanılır. Uygulamada arka plan konum takibi yoktur. GPS güncelliği 4 saniye, bildirilen hata sınırı 12 m ve pusula güncelliği 650 ms olarak ayarlandı. Bu hata payı kaldırımı ayırt etmeye yetmeyebilir.
- **GPX dosyası** en fazla 3 MB, 10 bin nokta, 15 m ile 30 km arasında tek bir bağlı trkseg veya rte olmalı. 500 metreden büyük ardışık boşluklar reddedilir. Dosya yerel klasörden seçilirse rota için dış servis gerekmez.
- **Adres / ses** bölümünde telefonun konuşma tanıma arayüzü çağrılır. Çevrimdışı tercih bildirilir. Sistem sağlayıcısı kendi hizmetini kullanabilir. [Android Geocoder](https://developer.android.com/reference/android/location/Geocoder) sonuçları hatalı olabilir. Adres ve şehri kontrol edin. Enlem ve boylamı ondalık nokta ile yazarak adres aramasını atlayabilirsiniz.
- **Rota al** seçilen hedef ve başlangıç konumunu HTTPS ile [FOSSGIS yaya rota hizmetine](https://routing.openstreetmap.de/about.html) gönderir. Hizmet istekleri kaydeder. Bu seçenek küçük ölçekli denemeye ayrıldı. Servis erişimi garanti edilemez. [OSRM](https://project-osrm.org/docs/v5.24.0/api/) rota çizgisi telefonda tutulur. Harita verisi [© OpenStreetMap katkıcıları](https://www.openstreetmap.org/copyright) · [Haritayı düzelt](https://www.openstreetmap.org/fixthemap).
- Başlangıca en fazla 25 m uzaktayken deney açılır. [RouteTracker](../core/src/main/kotlin/dev/adim/core/Route.kt) son eşleşmenin yakınındaki çizgiye izdüşüm alır ve 15 m ilerideki rota noktasını referans seçer. 13 m üzerindeki sapmada öneri durur. Gözlemci eşliğinde 7 m içine geri gelindiğinde tekrar değerlendirir. Hedefin son 10 metresi yaklaşık varış bölgesidir. Rota dışındayken otomatik yeni ağ isteği yoktur. Yeni bir rota gerekiyorsa deneyi bitirip yeniden hedef seçin.
- Doğrudan GPS koordinatları, adres ve ses kaydı uygulamanın ölçüm dosyalarına yazılmaz. Kalan mesafe, sapma, doğruluk tahmini, göreli açı ve zamanlar kaydedilir. Bunlar hareket örüntüsü içerebilir. ZIP dosyasını paylaşmadan önce bunu dikkate alın.

## Ses ve doğrulama

**Sesi ayarla ve dene** ekranında perde, kanal ayrımı, ses düzeyi ve tekrar aralığı seçilir. Sağ, orta, sol örneklerini önce dinleyin. Altı rastgele örneğin tümünü doğru yanıtladıktan sonra profili kaydedin. Ses çıkışı değişince yeniden deneyin. Bu ayarlar kullanıcı tercihine ve kısa bir ayırt etme testine dayanır. Harvard'daki kullanıcıya özgü otomatik optimizasyon deneyini tekrarlamış sayılmayız.

[Tonlar](../app/src/main/java/dev/adim/lab/feedback/Tones.kt) statik PCM tamponlarında hazırlanır. Tek ton yaklaşık 120 ms, artan perdeli çift ton yaklaşık 190 ms sürer. Yakın engeller için tekrar aralığı kısalır. Mesaj konuşulmadan önce titreşim ve ses isteği gönderilir. TTS, cihazın yüklü Türkçe çevrimdışı sesine bağlıdır.

### Önerilen kontrol dizisi

1. Her modelde ayrı oturum açın. Benzer sıcaklık, ışık, tutuş ve yerleşimde boş zemin, sağda engel, solda engel ve geçiş bulunmayan dört sabit düzenek kullanın. Gözlemci önce beklenen yönü kaydetsin. Birden çok doğru yön varsa o sahneyi tek doğru yön gerektiren hesaba katmayın.
2. **Gözlemci kaydı** altında beklenen yönü seçin. Kişi ve düzenek sabitken birkaç saniye ölçün. **Aralığı bitir** ile bitirin. Gözlemci uygulamada görülen ok yerine önceden belirlenen referansı girmeli. Hatalı yön, telefonla yürümeye gerek olmadan incelenebilir.
3. Takip kaybını, kameranın kapanmasını, kesilen veriyi, ses çıkışı değişimini ve GPS kopmasını ayrı ayrı sınayın. Risk sürdüğü halde düz yön, kayıp ölçümde eski ok veya yanlış tarafa çift ton gözlenirse deneyi durdurun.
4. **Durdur ve kaydet** sonrası sayısal ZIP'i veya USB raporunu alın. [Rapor aracı](../tools/review.py) geçerli gözlem aralıklarında hatalı yön örneklerini, yön üretme oranını, ilk uyuşmayı, rota kaybını ve sapmayı raporlar. Yön üretilmeyen kareler hata oranı paydasında yoktur. Geçiş yok aralığındaki bütün öneriler hatadır.
5. En az 12° olan bir çift ton isteğinden sonra aynı AR referansında, ilk 5 saniyede ±7° içine girip 200 ms kalma süresi ayrıca hesaplanır. Bu, telefonun hizalanmasıdır. Kişinin yürüyüş yönü, duyma anı ve fiziksel ses çıkışı ek ölçüm gerektirir.

## Açık işler

- Gerçek cihazda model eşliği, kamera ve pusula eksenleri, stereo ayrımı, ses gecikmesi, sıcaklık ve pil. Gören gözlemciyle kontrollü parkur sonuçları henüz yok.
- Çukur, kaldırım bitişi, cam, ince direk, baş hizası ve hareketli insanlarda kaçırma ve yanlış alarm oranları. Semantik model için etiketli dış mekân örnekleri ve gerekirse eğitim.
- Karmaşık kavşak, yaya geçidi, sinyal, trafik ve uzun süreli rota kaybında yeniden planlama. Bu prototip karşıya geçme komutu vermez.
- Gerçek katılımcı değerlendirmesi, erişilebilirlik ve TalkBack ile ses etkileşimi. Kullanıcıya göre otomatik parametre öğrenimi ölçülmedi.
- Genel bitirme projesindeki çevre betimleme, OCR, ESHOT hat ve yön doğrulaması, durak takibi ve iniş bildirimi bu yürüyüş APK'sında entegre değildir.
