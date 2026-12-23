# Mobilio makalesi: proje karşılaştırması ve B planı

İnceleme: 23 Aralık 2026. **Durum: araştırma önerisi; entegrasyon kararı veya cihaz sonucu değildir.**

Kaynak: Liu ve Slade, *Improving outdoor navigation for people with blindness using an AI-driven smartphone application and personalized audio guidance*, [arXiv:2605.29120v1](https://arxiv.org/pdf/2605.29120v1), 27 Mayıs 2026. PDF'nin ana metni, yöntemleri ve ek deney açıklamaları incelendi; Şekil 2 görsel olarak kontrol edildi. Bölüm/sayfa numaraları PDF sırasıdır.

## Kısaca ne yapıyor?

Mobilio, göğse takılan telefonda kamera, görsel-ataletsel odometri (VIO), GPS,
derinlik ve kişiselleştirilmiş yön seslerini birleştiriyor. Üç işi birlikte
yapıyor: rota dönüşleri, yürünebilir yüzey boyunca yönlendirme ve engelden
kaçınma. Hesaplama cihaz üzerinde; beyaz bastonu tamamlıyor (s. 3–4).

112 kişilik ihtiyaç anketi ve 14 görme engelli/az gören katılımcıyla deney var.
150 metrelik dış rotada Google Maps + bastona göre süre %13 ± 3 azalmış.
**Ayrı koridor deneyinde**, yalnız bastona göre baston/vücut çevre temasları
%41 ± 5 azalırken süre %17 ± 5 artmış. Bu iki sonucu aynı deneymiş gibi
birleştirmemek gerekir. İnsan rehberine benzerlik düzeltme sayısıyla sınırlı;
rehberle yürüyüş daha hızlı. Bütün kullanıcı deneyleri LiDAR'lı iPhone 12 Pro
ile yapılmış; Android'de eşdeğer başarı gösterilmiyor (s. 9–11, 16).

## Kullanılabilecek yöntemler ve mevcut eksikler

| Yöntem | Projemize katkısı ve eksik kalan iş |
|---|---|
| **PP-MobileSeg-Tiny ile yüzey segmentasyonu** | Yaklaşık 1,5 milyon parametre; Mapillary Vistas üzerinde sekiz yüzey sınıfına odaklanıyor. 480×480 girişle deney telefonunda 6 Hz. Bizim nesne kutularına kaldırım/yol bilgisini ekleyebilir. Ana `AppContainer` akışında segmentasyon bağlı değil; yerel yaya görüntülerinde etiket, sınıf bazlı IoU ve cihaz maliyeti ölçümü gerekiyor (s. 18–19). |
| **Derinlik + VIO ile zamansal doluluk haritası** | Görüşten çıkan engelleri kısa süreli hatırlıyor; sınıfı tanınmayan nesneleri geometriyle yakalayabilir. Bizde ONNX tespiti, isteğe bağlı ARCore ve zamansal risk değerlendirmesi var; incelenen ana akışta bu haritalama bağlı değil. Poz/derinlik eşleşmesi, izleme kaybı ve hareketli nesnelerin eskimesi ele alınmalı (s. 19–21). |
| **DAv2 derinliğini AR özellik noktalarıyla kalibre etme** | Ölçek/kayma RANSAC ile düzeltiliyor; yeterli nokta ve tutarlılık şartı aranıyor. DAv2 yaklaşık 3 Hz; bildirilen ortalama mesafe hatası %14,6, LiDAR'da %5,7. Bu sonuç ham DAv2'nin metre doğruluğu değildir. Bizde ONNX derinliği yön kararına kapalı, ARCore mesafe doğrulaması bekliyor. Kalibrasyon ayrı deney olabilir; AR takibi yoksa bu yöntem de çalışmaz (s. 21–22). |
| **Kişiye göre yön sesi** | Ses hızı, perde aralığı ve yön kazancı CMA-ES ile ayarlanmış; yaklaşık 22 dakikalık süreç sonunda yön hatası %19 ± 3 azalmış. Bizde kritik kısa ses + TTS ve tekrar filtresi var. Önce basit kullanıcı tercihleri ve TalkBack/ses çakışması denenebilir; tam optimizasyon daha sonraki iş (s. 6–8, 17). |
| **Kontrollü karşılaştırmalı değerlendirme** | Bastonlu temel koşul, karşılaştırma sırasını dengeleme, müdahale/temas/süre, SUS ve NASA-TLX ölçümleri örnek alınabilir. Bizde etiketli sahnelerde false-safe rate, uçtan uca uyarı P95'i ve gerçek yolculuk doğrulamaları hâlâ eksik. Makalenin ölçümleri bunların yerine geçmez. |

Proje karşılaştırmasının dayanağı: [güncel durum](README.md),
[sağlayıcı bağlantıları](../android/app/src/main/kotlin/com/gormeasistani/AppContainer.kt),
[kapsam kararı](adr/0004-kapsam-toplu-tasima-asistani.md) ve [güvenlik kuralları](../CLAUDE.md).
Bu inceleme bütün deponun kod denetimi değildir.

## B planı olarak uygun mu?

**Durağa yürüyüş için kısmen uygun; hazır Android yedeği veya tüm projenin alternatifi değil.**
ESHOT tabela OCR'si, durak sırası ve iniş bildirimini çözmüyor. Unity/C#
uygulamasını Kotlin/Compose projesine taşımak büyük ek iş olur.
[Yazar deposu](https://github.com/Harvard-Slade-Lab/Mobilio) MIT lisanslı
algoritma örnekleri ve deney verileri sunuyor; hazır Kotlin entegrasyonu veya
eğitilmiş model teslimi varsayılmamalı. Veri/model lisansları ayrıca incelenmeli.

Önerilen sınırlı B planı:

1. **32 sınıflı nesne modeli hazırlığı uzarsa**, hafif yüzey segmentasyonunu ayrı, yön komutu üretmeyen bir pilotta dene. Bu, nesne sınıflarının yerini doldurmaz; yüzey bilgisi katkısını sınar.
2. Mevcut akış ve segmentasyon eklenen akışı aynı etiketli sahnelerde karşılaştır: false-safe rate, uyarı P95'i, sonuç yaşı, sınıf bazlı IoU, ısınma ve pil. Destekleyen/desteklemeyen cihazları ayrı raporla. Makaledeki 6 Hz/3 Hz değerleri bizim 250 ms uyarı hedefinin sağlandığını göstermez.
3. Fayda ve kaynak bütçesi doğrulanırsa pozla birleştirilmiş haritalamayı ayrıca değerlendir. Risk kararına bağlamadan önce ADR yaz. `perception → app → audio` bağımsızlığı ve cihaz içi çalışma korunmalı.

**Doğrudan alınmayacak kurallar:** Makale, yüzey haritasındaki küçük boşlukları
atlayabiliyor; uygun yol bulunamazsa GPS'e dönüyor; engelden kaçınmada iki metre
açık ışın bulunamazsa en uzun ışını seçiyor (s. 21, 23). Bunlar bizim için
güvenli geçiş kanıtı değildir. Bilinmeyen alan boş sayılmamalı; tek kare,
güvenilmez mesafe, eski sonuç veya takip kaybında `Guidance.StopAndScan`
korunmalı. Yaya geçidi segmentasyonu karşıya geçme izni anlamına gelmez.

Sınır: kaldırım rampası IoU'su yalnız %13,52; kötü hava, silik çizgiler ve
yola benzeyen kaldırımlarda hata var (Şekil 2). Beyaz baston, gözetimli
deney ve yerel doğrulama ihtiyacı sürüyor. Bu notla kod/model değiştirilmedi;
Android testi veya cihaz deneyi yapılmadı.
