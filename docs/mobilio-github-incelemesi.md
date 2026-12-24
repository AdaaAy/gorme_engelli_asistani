# Mobilio GitHub deposu: projemize katkıları

İnceleme: 23 Aralık 2026. Durum: kaynak kodu ve belge incelemesi; entegrasyon
kararı veya cihaz ölçümü değildir. İncelenen sürüm:
[`9dd54b8`](https://github.com/Harvard-Slade-Lab/Mobilio/tree/9dd54b80e95a48a95bde9d405ce6e632d66fbff9)
(30 Haziran 2025). [Makale değerlendirmesini](mobilio-makale-ve-b-plani.md)
tamamlar; makalede anlatılan her bileşenin bu depoda yayımlandığı varsayılmaz.

## Sonuç

Mobilio, **durağa yürüyüş aşamasına yöntem kaynağı olarak yararlı**. Öncelikli
aday, 32 sınıflı nesne tespitini tamamlayan kaldırım/yol segmentasyonu;
ardından kişiye uygun yön sesleri ve pozla birleştirilmiş engel hafızasıdır.
ESHOT hat numarası OCR'si, otobüs içi nesneler, sıralı durak takibi ve iniş
bildirimine bu depoda bir çözüm bulunmuyor. Hazır Android yedeği sayılmamalı.

## Depoda gerçekten neler var?

- [Kök README](https://github.com/Harvard-Slade-Lab/Mobilio/blob/9dd54b80e95a48a95bde9d405ce6e632d66fbff9/README.md): Unity 2023.2.13f1, ARFoundation/ARKit/ARCore 5.1.2, Sentis 1.6.0-pre1 ve UniTask 2.5.5 tabanını bildiriyor. Bunlar bizim projeye bağımlılık ekleme önerisi değildir.
- [`scripts/`](https://github.com/Harvard-Slade-Lab/Mobilio/tree/9dd54b80e95a48a95bde9d405ce6e632d66fbff9/scripts): dört C# dosyası ve açıklama. Tam Unity projesi, sahneler, model ağırlığı, Android Gradle projesi veya APK teslimi yok. Dosyalarda kullanılan `TTS`, `SensorData`, `WebClient`, `TextureResizer`, `VisionUtils` ve `MagDec` gibi yardımcıların uygulamaları bu dört dosyada sağlanmıyor. `GPSData.cs` içindeki `geospatial = false` atamasının bildirimi de dosyada görünmüyor. Bu nedenle dosyaları kopyalayınca çalışan bir uygulama beklenmemeli; derleme denenmedi.
- [`data/README.md`](https://github.com/Harvard-Slade-Lab/Mobilio/blob/9dd54b80e95a48a95bde9d405ce6e632d66fbff9/data/README.md): 14 katılımcının yön, konum, hedef yön, ses parametreleri ve elle kaydedilen deney sonuçlarını açıklıyor. Bu, 32 sınıfımız için etiketlenmiş görüntü/segmentasyon eğitim seti değildir.
- [`LICENSE`](https://github.com/Harvard-Slade-Lab/Mobilio/blob/9dd54b80e95a48a95bde9d405ce6e632d66fbff9/LICENSE): MIT; kodun veya önemli parçalarının yeniden kullanımında telif ve lisans bildirimi korunmalı. Dış model, veri ve bağımlılıkların koşulları ayrıca kontrol edilmeli.

## Dosya bazında yararlı taraflar

| Kaynak | Kodda görülen yöntem | Bizde kullanım ve öncelik |
|---|---|---|
| [`Vision.cs`](https://github.com/Harvard-Slade-Lab/Mobilio/blob/9dd54b80e95a48a95bde9d405ce6e632d66fbff9/scripts/Vision.cs) | Sentis segmentasyon çıktısını yüzey sınıflarına ayırıyor; kamera pozu ile 20 cm hücreli zemin haritasına yansıtıyor. Işın taramasıyla yol/dönüş adayları arıyor. Çıkarımı katmanlara bölerek kareler arasına yayıyor. | **İlk pilot adayı.** Kutu tespitine kaldırım, yol, bordür ve geçit bağlamı ekleyebilir. Katmanlara bölme yerine bizim çalışma zamanında seyrek çalıştırma ve kaynak bütçesi ölçülmeli. İlk aşama yalnız çıktı kaydı olmalı; yön üretmemeli. |
| [`DepthImage.cs`](https://github.com/Harvard-Slade-Lab/Mobilio/blob/9dd54b80e95a48a95bde9d405ce6e632d66fbff9/scripts/DepthImage.cs) | AR derinliği ve güven görüntüsünden dünya koordinatında 10 cm hücreli 3B engel hafızası oluşturuyor. Hücre kanıtını biriktiriyor, görüş alanındaki kanıtı azaltıyor, uzaktaki hücreleri siliyor; duraklamada haritayı temizliyor. Kullanıcı boyu/yarıçapıyla öndeki engelleri süzüyor. | **İkinci aşama araştırma.** Nesne sınıfı bilinmeyen engellere geometrik destek ve kısa süreli hafıza sağlayabilir. Bizdeki sınıf/yön bazlı kare penceresi dünya koordinatlı harita değildir. Poz hatası, dinamik engel, hücre yaşı ve AR takip kaybı çözülmeden eklenmemeli. |
| [`Navigation.cs`](https://github.com/Harvard-Slade-Lab/Mobilio/blob/9dd54b80e95a48a95bde9d405ce6e632d66fbff9/scripts/Navigation.cs) | Rota polylinesini çözüyor; en yakın nokta/rota parçasından ilerlemeyi buluyor, uzaklaşınca yeniden rota istiyor. Görsel yönün yaşı ve GPS yönüyle uyumunu denetliyor. Engel varken rota yön sesini bastırıyor; yön hatasını ses perdesi ve konumuyla kodluyor. | Durağa yürüyüş için rota ilerleme ve ses önceliği senaryolarına örnek. Rota geometrisi `:navigation` içinde, algılama ile birleştirme `:app` içinde kalmalı. Mevcut kritik ses/TTS ve tekrar filtresi yeniden kullanılmalı. GPS yakınlığı tek başına doğru biniş konumunun teyidi değildir. |
| [`GPSData.cs`](https://github.com/Harvard-Slade-Lab/Mobilio/blob/9dd54b80e95a48a95bde9d405ce6e632d66fbff9/scripts/GPSData.cs) | Hareketle ayrılan GPS ve yerel AR noktalarını eşleyip SVD ile yön ofseti hesaplıyor; ilk örnekleri dışarıda bırakıp 20 noktalı uyum kullanıyor. | **Daha sonraki deney.** Pusula sapmasını azaltma fikri yararlı; az hareket, düz/tekrarlı rota, GPS sıçraması ve yeniden yerelleştirmede kalite kapısı gerekir. İstenen GPS doğruluğu olan 0,1 m, elde edilmiş doğruluk değildir. Otobüs içi durak takibine doğrudan taşınmamalı. |

### Makale ile kod arasında dikkat edilecek farklar

`Vision.cs` varsayılanlarında giriş 640×480, çıktı 160×120. Aynı dosyada
480×480 için yorumlar ve ayrı ekran hesabı da var. Makale notundaki 480×480
deney ayarı kodun tüm çalıştırmalarına genellenemez; ağırlık ve ön/son işlem
sözleşmesi ayrıca doğrulanmalı. Kodda arka plan dahil dokuz kimlik var;
makaledeki sekiz hedef yüzey sınıfı ifadesiyle karıştırılmamalı.

Bu dört dosyada DAv2 çıkarımı ve AR özellik noktalarıyla RANSAC ölçek/kayma
kalibrasyonu uygulaması görülmedi. `DepthImage.cs` AR ortam derinliğini
okuyor. Makaledeki kalibrasyonu hazır bir bileşen gibi alamayız. Yön sesi
parametreleri kodda, CMA deney kayıtları veride mevcut; bu, tüm
kişiselleştirme/optimizasyon uygulamasının yayımlandığı anlamına gelmez.

## Doğrudan alınmaması gereken davranışlar

1. `Vision.cs` içinde `roadWalkable = true`; yol sınıfı yürünebilir kabul edilebiliyor. Bordür ve kaplama gibi sınıflar da esnek yürünebilirlik grubunda. Bizde yol veya yaya geçidi etiketi güvenli geçiş izni olamaz.
2. `RaycastGridWalkable` iki hücreye kadar bilinmeyen/yürünemez boşluğu atlayabiliyor. `DepthImage.RunSearch` arama haritasını sıfırlayıp yalnız engel kanıtı olan hücreleri kapatıyor; bilinmeyen alan ayrı bir durum değil. Bizim olası haritamızda bilinmeyen, boş ve dolu ayrılmalı; bilinmeyenden güvenli yön çıkarılmamalı.
3. `BestLineDirection`, tüm ışınlar engelli olsa bile en uzun ışına ait yön döndürüyor. Bizde bunun karşılığı `Guidance.StopAndScan` olmalı.
4. Rota kodu geçerli görsel yön yoksa GPS yönüyle devam edebiliyor. Bu, algılama kesintisinin güvenli olduğunu kanıtlamaz. Rota bilgisi engel uyarısını veya dur/tara kararını geçersiz kılamaz.
5. Harita kanıtı azaltımı zamana bağlı güvenilir bir son kullanma kuralıyla aynı şey değildir. Hareketli yaya/araç, kamera kaybı, eski derinlik ve poz sıfırlaması için açık geçersizleştirme gerekir.

## Bizim projede önerilen sıra

**1. Mevcut ölçümleri tamamla.** [Güncel durumda](README.md) bekleyen
false-safe rate ve P95 doğrulaması sürüyor. `AppContainer` içinde ONNX
tespiti, isteğe bağlı ARCore, zamansal risk ve ses filtresi var;
segmentasyon/pozla haritalama bağlı değil. ONNX metre tahminleri risk kararına
kapalı, ARCore mesafe doğrulaması bekliyor. Mobilio bu açıkları ölçülmüş
sonuçla kapatmıyor.

**2. Segmentasyonu ayrı pilotta değerlendir.** Aynı yerel sahnelerde mevcut
akış ile segmentasyonun açık/seyrek olduğu akışı karşılaştır. Kaldırım-yol
karışması, bordür/rampa, gölge, kalabalık, durak çevresi ve ışık değişimi
örnekleri olsun. Sınıf bazlı IoU yanında mevcut uyarı P95'i, sonuç yaşı,
false-safe rate, ısınma ve pil maliyetini kaydet. Eğitim ağırlığı, sınıf
eşlemesi, lisans ve model dışa aktarımı ayrıca gerekir. Segmentasyon 32
nesne sınıfının veya ESHOT OCR'nin yerini tutmaz.

**3. Ses tercihlerini küçük kapsamda dene.** Önce tempo/perde tercihleri,
öğrenilebilirlik, çevre seslerini duyabilme ve TalkBack çakışmasını gözetimli
oturumda değerlendir. Sürekli yön sesleri yeni bir ses yükü yaratabilir;
kritik uyarı önceliğini ve mevcut tekrar filtresini koru. Tam CMA-ES
kişiselleştirmesi ilk gereksinim değil.

**4. Haritalamayı ancak katkı görülürse ele al.** Poz/derinlik zaman eşleşmesi,
metrik doğruluk, bilinmeyen alan, takip kaybı ve dinamik nesne eskimesini
tanımlayan ADR hazırlanmalı. `:perception` ile `:navigation`/`:transit`
arasında bağımlılık kurulmamalı; `perception → app → audio` cihaz içinde ve
rota servisinden bağımsız kalmalı. ARCore desteklenmeyen cihazda mevcut
CameraX yolu korunmalı.

## Deney verisinden alınabilecekler ve inceleme sınırı

Veri açıklaması katılımcı başına ilk 200 turu ses kişiselleştirmeye,
sonraki 64'ü doğrulamaya, 36'yı dış rota deneyine, 40'ı engelden kaçınmaya
ayırıyor. `manual.txt` koşul sırası, düzeltme ve temas sayılarını;
`points.json` hedef konumlarını açıklıyor. Bu düzen, otomatik olay kaydıyla
gözlemci kaydını eşleştiren kendi protokolümüz için örnek olabilir.
Koşul sırası, güvenlik müdahalesi, temas, süre ve öznel yük ayrıca tutulmalı;
bunlar false-safe rate veya uyarı P95'inin yerine geçmez.

Kaynak dosyaları, depo ağacı, lisans, veri README'si ve bir örnek
`manual.txt` okundu; bütün katılımcı kayıtları yeniden analiz edilmedi.
README'nin sözünü ettiği `validation_dataset` klasörü incelenen depo ağacında
görünmedi. Yayımlanan deney başarı oranları bu incelemede yeniden üretilmedi.
Kod/model aktarılmadı, ağırlık veya veri seti indirilmedi. Unity/Android
derlemesi ve cihaz deneyi yapılmadı. Bu kayıt mimariyi veya özellik durumunu
değiştirmez.
