# Çevre Asistanı 0.5 · Sürekli sahne deneyi

## İlk çalıştırma

1. 0.5 APK’yı güncelleme olarak kurun. Geliştirici paneli → Örnek video · Koltuk, minder ve terlik → Yerel zaman çizelgesini oynat. 24 saniyelik sessiz video için anahtar gerekmez. Etiket zamanlarından sabit kareler düğmesi aynı medya zamanlarına yeniden gider.
2. Bulut denemesi için Ayarlar ve API anahtarı bölümünden faturalandırması kapalı proje anahtarını girin. Deney ayarlarında üç REST modelini LOW, 1280 piksel, JPEG 85, hedef 3 saniye ve çıktı sınırı 2048 yapın. İlk tur için önceki gözlem, adaptif gönderim ve kutuları kapalı tutun.
3. Örnek videoyu açın. Model seçicisinden standart ER 2, Flash-Lite ve Flash seçerek her biri için ayrı oynatma başlatın. Aynı modeli birkaç kez deneyin. Cihazın ortak 5/dk sınırı sonraki turu etkileyebilir. Dakika penceresi boşaldıktan sonra başlatın veya projenizin gerçek limitlerine uygun aynı RPM değerini kullanın. İstek sayısı ve kapsanan zaman aralığını karşılaştırmaya dahil edin.
4. Denemeyi değerlendir → ilgili video turu → zaman çizelgesi. Sesli bulgunun karşıladığı olayları elle seçin, yanlış ve gereksiz tekrarları işaretleyin. İncelemeyi tamamla → Ölçümleri JSON olarak kaydet. Dışa aktarma test videosunun nesne adlarını ve model cümlelerini içerir. Son sekiz tur işlem belleğinde kalır.
5. Kendi deneyinizde Video Replay → yerel video seçin. Her olaya başlangıç ms, bitiş ms ve kısa etiket verin. Örneğin `4000|21000|minder`. Yerel oynatmada başlangıç ve bitiş düğmesini kullanıp nesne adını sonradan düzenleyebilirsiniz. Bir sonraki turdaki etiketler kaynak URI özetiyle telefonda tutulur.

## Somut kabul senaryosu

Koltuklar karşılıklı durarak görünen alanın sınırlarını çiziyorsa P2, minder bu alanı kaplıyorsa P1 olabilir. Aynı koltuk ortada kapıyı kapattığında P1, arka planda kaldığında P3 olabilir. P4 dekoratif ayrıntılar normalde çıktıda atlanır. Model görünür ilişkiyi, sayı ve konum ile kısa gerekçeli cümleciği verir. Kamera yönü fotoğraf eksenidir. Derinlik ölçülmez.

Sürekli şema v3, ilk konuşmada bir P2 bağlamını P1 bulgularıyla birleştirir. Bir seferde üç cümleciğe kadar okunur. Diğer önemli bulgu sonraki geçerli karede doğrulanırsa sırasını korur. Manuel açıklama, soru ve kapsamlı konum modları önceki şema v2 üzerinden devam eder. Tek bir değişmez nesne sınıfı listesine göre karar verilmez.

Ad ve görüntü konumu üzerinden bire bir eşleştirme yapılır. Öncelik, alanla ilişki, sayı, konum ve belirsizlik değişimi olay üretebilir. Bir karede bulunamayan nesne için kaybolma ilan edilmez. İki gözlemde eksik nesne panelde işaretlenir. 25 saniyeden eski eşleşmeler unutulur. Eşanlamlı etiketler ve benzer iki nesne eşleşmeyi şaşırtabilir. Sınırlama için kutu veya yerden bağımsız, kararlı bir kimlik iddiası yoktur.

## Gerçek zaman ve karşılaştırma

Video 1× hızda oynar. Bekleyen istek varken kare kuyruğu oluşturulmaz. Son görüntü TextureView üzerinden örneklenir. Zaman damgası MediaPlayer oynatma konumudur. Kodlanmış kareye ait kesin PTS için ölçüm yapılmadı. Gerçek zaman denemelerinde modeller farklı anları görebilir. Sabit görsel kıyası için mevcut aynı-JPEG karşılaştırması kullanılabilir.

Zamanlar video ms, monoton uygulama saati ve yakalama duvar saati olarak raporlanır. Camera2 REALTIME bildirdiğinde sensör zamanı kullanılır, aksi durumda analizciye teslim saati ve ham sensör damgası ayrı kaydedilir. REST ilk HTTP yanıtı, Live ilk mesajı, son mesaj, yerel doğrulama, ses başlangıcı ve sonu birbirinden ayrılır. İstek başlangıcı uygulamanın çağrıyı başlattığı andır. Live kurulum süresi ayrıca ölçülür. Kamera istatistikleri son 100 geçerli yanıtı içerir.

Replay raporunda hedef örnekleme aralıklarından atlananlar, varsa kaynak kare sayısı üzerinden tahmini örneklenmeyen kareler, geç yanıtlar, hata ve iptal sayıları yer alır. Elle doğrulanmış olayın gecikmesi videodaki örnek konumu eksi olay başlangıcı artı örnekten sese geçen gerçek süredir. Sözcük eşleşmeleri yalnız inceleme adayıdır. İncelenen süre içindeki kaçırılmış olaylar, inceleme tamamlanınca hesaplanır. Token kırılımı API bildirdiğinde görünür. Ücret tahmini, kullanıcının onayladığı ücretsiz proje varsayımıyla 0 USD'dir. Hesap bakiyesi veya ücretli tarife sorgulanmaz.

## Deney değişkenleri

Bir seferde bir ayarı değiştirin. Kutu kapalı/açık, önceki kısa REST özeti kapalı/açık, sabit/adaptif, LOW/MEDIUM ve çözünürlük karşılaştırmalarını ayrı yürütün. Önceki özet yalnızca yeni karede gözle doğrulanması gereken bir ipucudur. Eski nesnenin yeni yanıtta tekrar üretilmesini yanlış bildirim olarak etiketleyin. Adaptif REST kadraj benzer kalırken bekler, değişim veya karşılaştırma boşluğunda yeniden örnekler. En geç hedef aralık ile 8 saniyenin büyük olanında yeniden değerlendirilir. Aktif model süresi ve bütçe beklemesi bu süreye eklenebilir.

Kısa çıktı hedefi modelin görüntüyü gerçekten kapsamlı incelediğini garanti etmez. Hazırlanmış videoda dördüncü önemli nesne, yan sınır, ince direk, üst engel, düşük kontrast ve bir karelik kayıp gibi ayrı senaryolarla yanlış/eksik bulguları sayın. Bu sürümün gerçek doğruluk ve gecikme ölçümü için cihaz denemesi gerekir.

## 503 incelemesi

5 Aralık'ta resmî Robotics Live kılavuzu, Google'ın robotics-samples/live-api örneği ve API sorun giderme sayfası incelendi. BidiGenerateContent v1beta, setupComplete, TEXT, JPEG ile birlikte görev içeren clientContent.turnComplete ve azami 1 JPEG/sn standardı kullanılıyor. İstek mevcut görsel için düşünmeyi tetikler. Otomatik oturumda önceki tur kapanmadan sonraki komut gönderilmez. Düşünme metni konuşmaya katılmaz. Live bağlamı oturum boyunca büyüyebilir.

Google 503'ü geçici hizmet kapasitesi veya erişilebilirlik sorunu olarak belgeliyor. Yerel WebSocket testinde 503 kurulum aşamasında üretildi. Bildirilen gerçek olayın aşaması cihaz kaydıyla doğrulanmayı bekliyor. Kamerada yalnız kurulum 503'ünde 2 saniye sonra bir bağlantı denemesi daha var. İstek gönderildikten sonra otomatik tekrar yapılmaz. Replay hatada durup aşama ve kodu rapora yazar. Standart ER 2 seçimi kullanıcıya aittir. Telefonda en küçük ağ deneyi Bağlantıyı örnek görselle dene düğmesidir.

[Robotics Live](https://ai.google.dev/gemini-api/docs/robotics-streaming) · [Google örneği](https://github.com/google-gemini/robotics-samples/tree/main/live-api) · [API sorun giderme](https://ai.google.dev/gemini-api/docs/troubleshooting)
