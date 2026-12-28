# Adım Rota • isteğe bağlı Google Routes deneyi

Bu çalışma yalnız `deney/adim-google-transit` dalındadır. [Adım ESHOT](0027-eshot-deneyi.md) sürümünden ayrılır.
Uygulama adı **Adım Rota**, kimliği `dev.adim.lab.transit`. Ana ürünün kapsamı değişmez.

## İlk deneme

1. Ana uygulamadaki [model dosyalarını](../MIMARI.md#sanpo-modelleri) kullanarak bu dalın **debug** sürümünü derle. Google Routes denemesi için yerel tarife gerekmez. Yerel ESHOT, otomatik yedek veya Buca provası için [tarifeyi hazırla](0027-eshot-deneyi.md) ve `app/src/main/assets/eshot.gtfs` eklendikten sonra yeniden derle. Modeller ve tarife Git dışında kalır.
2. Kişisel test için [Maps Demo Key](https://developers.google.com/maps/demo-key) kullanılabilir. Canlı sorgu için anahtarın Routes erişimi gerekir. Kaynak dosyaya, sürüm paketine veya komut satırına anahtar ekleme.
3. Windows'ta `Google-Kontrol.cmd` iki halka açık İzmir noktası çiftiyle yaya ve toplu taşıma sorgularını sınar. Ağ isteği için önce `GOOGLE_API_KEY` aranır. Yoksa `Google-Anahtar.cmd` ile mevcut Windows kullanıcısı için şifrelenmiş dosya kullanılabilir. Dosya `%LOCALAPPDATA%\AdimRoutes\demo.dpapi` konumundadır. Deneme bitince dosyayı silebilirsin. Kontrol, yanıt içeriğini yazdırmadan durum kodu ve adım sayılarını verir. Geçerli yanıt Android tarafının saha doğrulaması anlamına gelmez.
4. USB ile tek test telefonu bağlıyken `Google-USB.cmd` çalıştır. USB hata ayıklama izni, Python 3 ve `local.properties` içinde Android SDK konumu gerekir. Araç yalnız bilgisayarın yerel adresini dinler. Her açılışta yeni bir kod üretir. Pencereyi açık tut. Ctrl+C ile durdur. Kesintiyle kapanırsa eski USB bağlantısını temizlemek için telefonu çıkarıp yeniden bağla.
5. Adım Rota'nın debug sürümünde **Ayarlar → Rota sağlayıcısı** bölümünde **Otomatik** veya **Google Routes** seç. 10 haneli USB kodunu girip **Bu oturumda kullan** düğmesine dokun. Bilgisayarsız deneme için yalnız kendi test cihazında demo anahtarını aynı alana girebilirsin. Bu seçenek anahtarı geçici olarak cihaz belleğine alıp doğrudan Google'a gönderir. Testten sonra **Bağlantı bilgisini sil** düğmesine dokun. Sağlayıcı tercihi kaydedilir, kod veya anahtar tercihlere kaydedilmez.
6. Hedefi seç. Yürüyüş 500 metreyi aşarsa toplu taşıma önerisi çıkar. Yürüyüş alınamazsa yalnız kuş uçuşu mesafe 500 metreyi aştığında önerilir. **Hayır, yürü** geçerli yaya rotasını korur. İlk planı sesle veya listeden seçip onayla. Örnek Buca yolculuğu her zaman yerel ESHOT provasını kullanır.

### ARCore cihazında kontrol

- Önce normal yürüyüşü, **Yazı oku** ekranını ve toplu taşımayı reddederek yaya tarifini dene. Kameranın her geçişten sonra tekrar açıldığını kontrol et.
- Refakatçiyle, iki aktarmalı bir Google rotasında ilk, ara ve son yürüyüşlerde **Engel uyarısıyla yürü** seçeneğini dene. **Yalnız GPS ile izle** seçeneğinde kamera ve engel uyarısı yoktur. Kameralı yürüyüşü bitirince doğru yolculuk adımına dönüldüğünü kontrol et.
- Biniş, iniş, peron teyidi ve iptal işlemlerini ayrı ayrı dene. GPS kaybında, eksik istasyon bağlantısında veya ağ kesildiğinde hatalı varış ya da kendi kendine biniş olmamalı. Telefon kilitliyken bildirim ve durdurmayı kontrol et.
- Ana ürüne taşımadan önce deney kimliği, Google erişimi, izinler ve varsayılan rota sağlayıcısını ayrıca değerlendir.

## Çalışma şekli

- **Yerel ESHOT** başlangıç tercihidir. Eski tarife, canlı durak sorgusu, tabela okuma ve konuma dayalı durak takibi bu modda kalır. Adres araması cihazın hizmetini kullanır. Yürüyüş ağı için FOSSGIS bağlantısı gerekir.
- **Otomatik** ilk aramada önce Google'ı dener. Anahtar, ağ, kota veya doğrulama hatasında yaya için FOSSGIS, toplu taşıma için paketli ESHOT denenir. İki seçenek de başarısız olursa hata gösterilir. Kullanıcı bir Google toplu taşıma rotası seçtikten sonra ara yürüyüşleri yenileme ve yolculuğu tekrar planlama istekleri yalnızca Google'a gider. Hata olursa mevcut yolculuk korunur. Yeni sefer ancak kullanıcı seçince devreye girer.
- **Google Routes** tek sağlayıcı kullanır. **Toplu taşıma kapalı** FOSSGIS ile yürüyüşü korur.
- [Compute Routes](https://developers.google.com/maps/documentation/routes/transit-route) çağrısında WALK veya TRANSIT, Türkçe ve GeoJSON kullanılır. Toplu taşımada az aktarma ve varsa alternatif istenir. İlk yürüyüş, araçlar arasındaki yürüyüşler ve son yürüyüş ayrı tutulur. Eksik bağlantı, ters saat aralığı veya bilinmeyen ulaşım türünde o alternatif elenir. Çok kısa, doğrulanamayan yürüyüşlerde kullanıcıya teyit uyarısı verilir. Rota takipçisi GPS, pusula ve varsa ARCore kullanır. Engel ve ses önceliği cihazda kalır. Kamera görüntüsü rota servisine gitmez.
- Google verisi ayrı gösterilir ve [Google Maps kaynak bildirimi](https://developers.google.com/maps/documentation/routes/policies) kullanılır. Dönüşler rota üzerindeki noktalardan ve varsa manevra bilgisinden türetilir. Sokak adı okuma, otomatik araç tanıma veya kesintisiz Google navigasyonu içermez.
- Biniş ve iniş onaylıdır. Google'ın planladığı durak sayısı yalnız özette gösterilir. Ara durak listesi gelmediği için Google yolculuklarında ESHOT araç kimliği, canlı araç sorgusu ve kalan durak sayısı varsayılmaz. Konum bildirimi iniş noktasına yaklaşmayla sınırlıdır. En fazla 25 m bildirilen doğruluk, en fazla 8 saniyelik veri ve en az 2 saniye arayla iki ayrı ölçüm aranır. GPS kaybında araç anonsu ve görevli teyidi gerekir. Kullanıcı onayı otomatik güvenlik kararı vermez.
- Oturum bellektedir. Uygulama süreci sonlanınca geri yüklenmez. Yalnız GPS modunda kamera ve engel uyarıları kapalıdır. Kameralı yürüyüşte durağa varınca yürüyüş ekranını kapatıp yolculuğa dön. Plan, durak tarafı, yolun geçilebilirliği, güncel sefer, metroda sinyal ve iniş anı garanti edilmez. Bu deney gözetimsiz yolculukta kullanılmamalı.

## Yaya yolunun sınırı

İlk yürüyüşün başlangıcında ve ilk binişte Google yaya çizgisi ile ilgili konumun en fazla 25 metre ayrılmasına izin verilir. Son hedefte 25 metreyi aşan ve 60 metreyi geçmeyen fark için Adım eksik bölümü seçimden önce bildirir, çizgiyi uzatmaz ve rota sonunu hedefe varış saymaz. Aktif rotanın kendiliğinden eksik bir yolla değiştirilmesine izin verilmez. Google yanıtından en fazla altı alternatif değerlendirilir. Her alternatif kendi içinde doğrulanır.

İki araç arasında Google'ın kesintisiz bir yaya tarifi varsa, istasyon işareti ile tarifin başı veya sonu arasındaki 25 metreyi aşan fark uyarı gerektirir. Adım bu yüzden tüm alternatifi elemez. Tarifin kendi içinde kopuk adımlar veya birbirinden uzak iki durak arasında eksik yürüyüş varsa alternatif yine elenir.

- İniş noktası ile yürüyüşün başı ayrılıyorsa çıkışın teyit edilmesi istenir. Kullanıcının güncel konumu yürüyüşün başına 25 metre içinde olduğunda tarif başlatılabilir.
- Yürüyüş biniş işaretine ulaşmıyorsa tarifin bittiği yerde yönlendirme biter. Durak veya peron teyidi yalnız beklemeye geçirir. Biniş ayrıca onaylanır. Geçerli konum her iki işaretten de 85 metreden uzaksa bu iki işlem engellenir. GPS alınamıyorsa görevliyle teyit uyarısı ve kullanıcı onayı gerekir. Onay sonraki aktarmaya taşınmaz.

## Doğrulama

Windows'ta proje kökünden aşağıdaki kontroller çalıştırılır.

```powershell
.\gradlew.bat :core:test :app:testDebugUnitTest :app:compileReleaseKotlin
py -3 tools/test_routes_bridge.py
```

Testler yapay yanıtları, araçlar arasındaki farklı durakları, kullanıcı onayını, yön ve engel önceliğini, kota ve erişim hatalarını içerir. Yerel köprü üzerinden yapılan ayrı canlı denemede Konak yaya yolu, Buca–Konak ve Buca–Bornova toplu taşıma yanıtları Android koduyla işlendi. İki ve üç araçlı örneklerde iniş onayı sonrası yürüyüş ve sonraki araca geçiş yazılımda sınandı. GPS, USB üzerinden gerçek cihaz, TalkBack, yer altı ve aktarma süreleri sahada doğrulanmalıdır. Demo anahtarı üretimde kullanılmaz. Yayın için yetkilendirilmiş sunucu ve kullanım koşulları ayrıca değerlendirilmelidir.
