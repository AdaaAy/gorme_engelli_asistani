# Adım ESHOT • İzmir yolculuk deneyi

**Durum** Yalnız `deney/adim-eshot` dalı. Taban `29027c5`. Bu dal [ADR 0013](0013-eshot-kapsam-disi.md) ile kapsam dışına alınan otobüs işlevini ayrı bir deneme için açar. Ana ürünün kapsamı değişmedi. Uygulama kimliği `dev.adim.lab.eshot` olduğundan eski uygulamanın verilerine erişmez.

## Sunumda prova

1. ARCore olmayan telefonda **GPS ve otobüs**, destekli cihazda **Hedefe git** ekranını aç.
2. **Örnek yolculuk • Buca Heykel → Konak** düğmesine dokun. Prova için konum, kamera ve internet gerekmez. Biniş, iniş ve durak ilerlemesi kullanıcı tarafından canlandırılır.
3. 28 Aralık 2026 Pazartesi 08.00 için paketli tarifedeki **104** seçeneği Buca Sosyal Güvenlik Kurumu (40022) durağından Konak (10036) durağına gider. O günün tarifesi bir canlı araç garantisi vermez.
4. **Duraktayım**, **Otobüse bindim** ve **Evet, onaylıyorum** seçenekleriyle ilerle. **Sonraki örnek durak** ile üç durak, hazırlık ve hedefe yakınlık bildirimlerini göster. **Otobüsten indim** onayından sonra son yürüyüş ve bitirme ekranını göster.

## Gerçek kullanım akışı

- Hedefi söyle veya yaz, doğru adresi seç. Yerel durak aramasında ad veya durak kodu kullanılabilir. Arama ve ses tanıma cihazın servislerine bağlıdır. Türkçe çevrimdışı tanıma yoksa cihaz sesini kendi sağlayıcısına gönderebilir.
- Yürüyüş yolu **500 metreyi geçtiğinde** ses ve düğmeyle otobüs seçeneği sunulur. Yol alınamazsa yalnız kuş uçuşu mesafe 500 metreyi geçtiğinde, rota alınamadığı belirtilerek otobüs aranabilir. Sesli soru için Ayarlar altında konuşma ve açılışta sesle sorma açık olmalıdır. Belirsiz cevapla yolculuk başlamaz. Hayır denirse mevcut yaya yolu korunur.
- Saatler Türkiye saatine göre değerlendirilir. Planlayıcı en fazla 950 m kuş uçuşu mesafedeki duraklarda, her biniş için en fazla iki saat beklemeli, en fazla dört saatlik yolculukları arar. Doğrudan hat ve aynı fiziksel durak kodunda tek aktarma desteklenir. Aktarmaya dört dakika ayrılır. En çok dört alternatif gösterilir. Otobüs dışındaki ulaşım türleri, geçici değişiklikler, kaldırım erişilebilirliği ve araç rampası doğrulanmaz.
- İlk ve son yaya yolu [FOSSGIS](https://routing.openstreetmap.de/about.html) üzerinden hesaplanır. Yaya sorgusu başlangıç ve hedef koordinatlarını sunucuya gönderir. Yürüyüş tahminleri ile gerçek rota uzunlukları farklı olabilir. Son yürüyüşte harita sonu hedefe 25–60 metre uzaksa aradaki mesafe söylenir ve yalnız haritanın sonuna kadar tarif yapılır. Daha büyük farkta yönlendirme başlatılmaz. Normal yürüyüşün sınırı değişmedi.
- ARCore destekli cihazda **Engel uyarısıyla yürü** eski PP Vistas ve derinlik akışını açar. Durağa varınca **Bitir** düğmesine iki kez dokunarak yolculuğa dön. **Yalnız GPS ile izle** seçeneğinde kamera ve engel uyarısı yoktur. Ekranı açık tut.
- Durak yakınında biniş öncesi [belediye servisine](https://acikveri.bizizmir.com/dataset/duraga-yaklasan-otobusler) yalnız durak kodu gönderilir. Uygulama hat, yön, durak ve GPS zamanını kontrol eder. Servis çalışmazsa tarife korunur. İsteğe bağlı kamera kontrolü bir otobüs kutusunda aynı numarayı iki ardışık okumada arar. Görüntü kaydedilmez. Numara tahmini yönü ve doğru aracı garanti etmez. Sürücüden teyit al.
- Biniş onayından sonra kullanıcıya görünür bildirimli konum servisi açılır. Durak için iki ayrı taze konum ve en az iki saniyelik doğrulama aranır. GPS sapması, işletim sisteminin arka plan kısıtlaması veya durağın atlanması uyarıları geciktirebilir veya engelleyebilir. İnme komutu verilmez. İnişi kullanıcı doğrular. Takibi bildirimden veya uygulamadan bitirebilirsin. Uygulama sonlandırıldığında takip geri yüklenmez.
- **Bu prototip tek başına yolculuk için doğrulanmadı.** Önce gören bir refakatçiyle kontrollü deneme yap. Gerçek araçtaki yön, ekran kilitli takip, Türkçe sesli yanıt, TalkBack, tabela okuma ve iniş zamanlaması ayrıca sınanmalı. Ana uygulamanın engel algılama sınırları geçerlidir.

## Deneme sonuçları

28 Aralık 2026 için 08.00, 12.00 ve 17.00 sorgularında Buca Heykel yakınından Konak’a tek araçlı seçenekler bulundu. Yapay GPS akışında gerçek durakların koordinatları sırayla verildi. Son iki durakta hazırlık ve yakınlık durumları görüldü. Arayüz provasında onay, durak ilerleme, iniş ve dönüş ekranları geçti. Bu kontroller gerçek kullanıcı testi değildir.

Örnek 104 hattında FOSSGIS yaya sorgusu ilk yürüyüş için 152 m, son yürüyüş için 391 m döndürdü. Son yolun bitişi Saat Kulesi örnek koordinatından yaklaşık 36 m uzaktaydı. Bu nedenle son bölüm için eksik tarif uyarısı var. Buca Heykel (40025) için belediye servisi yanıt verdi. Tek yanıt, her durakta canlı takibin doğrulandığı anlamına gelmez.

## Veri ve yeniden üretme

[İzmir Büyükşehir Belediyesi Açık Veri Portalı](https://acikveri.bizizmir.com/dataset/toplu-ulasim-gtfs-verileri) üzerinden ESHOT otobüs GTFS arşivi kullanılır. 7 Aralık 2026 sürümü 439 hat, 11.894 durak ve 65.457 sefer kaydı içerir. Hafta içi hizmeti 7 Şubat 2027, cumartesi 12 Şubat, pazar 13 Şubat tarihine kadar tanımlı. Uygulama her günün hizmet takvimini ayrı kontrol eder. Resmî tatil ve ani değişiklikler için işletmecinin duyurularına başvur.

Tarife ve model dosyaları Git dışında kalır. Proje kökünde standart Python 3 ile çalıştırılır.

```powershell
New-Item -ItemType Directory -Force reports | Out-Null
Invoke-WebRequest -Uri "https://www.eshot.gov.tr/gtfs/bus-eshot-gtfs.zip" -OutFile reports/bus.zip
python tools/eshot_feed.py reports/bus.zip
```

Ürün `app/src/main/assets/eshot.gtfs` içindeki sıkıştırılmış özel tarife dosyasını okur. Otomatik tarife güncellemesi yoktur. Dosya eksik veya tarih dışındaysa mevcut yaya akışı kullanılabilir. Prova tarihi ve hattı sabit olduğundan tarife değişince prova da yeniden doğrulanmalıdır. Kaynak arşivin bu denemedeki SHA-256 özeti `62be6744842bedc3a8f12e2fbea130b592410b1e8dbfa98047fa57c9faa2a69e`.

Testler Android klasöründen çalıştırılır. Model hazırlığı için [mevcut rehbere](../MIMARI.md#sanpo-modelleri) bak.

```powershell
..\gradlew.bat -p .. :core:test :app:testDebugUnitTest :app:lintDebug -PsanpoHost
```
