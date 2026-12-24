# Görme Asistanı için model karşılaştırması

Araştırma tarihi: 29 Ekim 2026. Öncelik: dış ortam, Android, POCO X6 Pro, çevrimdışı temel işlevler.

**Karar önerisi:** Projeyi tek bir nesne tanıma modeline bağlamayalım. Hızlı engel algılama, zemin/geometri, yazı okuma ve isteğe bağlı sahne anlatımını ayrı değerlendirelim. Nesne tarafında YOLOE-26n, DEIMv2-N ve RF-DETR Nano'yu karşılaştıralım; zemin için PIDNet-S/DDRNet-23-slim, sahne anlatımı için Gemma 4 E2B/Qwen3.5 küçük sürümleri ilk adaylar olsun. Aşağıdaki sıralama deney önceliğidir; telefonda kanıtlanmış bir kazanan ilanı değildir.

Bu çalışma **38 model ailesi veya yaklaşım satırını** resmî depolar, model kartları ve araştırma kaynakları üzerinden inceler. Dünyadaki bütün modellerin eksiksiz envanteri değildir. Yeni adaylar bu çalışma sırasında indirilmedi, eğitilmedi veya telefonda karşılaştırmalı çalıştırılmadı. Yayımlanmış başarılar, kendi telefonumuzdaki ölçümler ve mühendislik önerileri birbirinden ayrılmıştır.

## 1. Kullanıcının dışarıda gerçekten ihtiyaç duyduğu bilgi

İhtiyaçları görme engelli bir yayayı merkeze alarak tasarlamak gerekir; bu tasarım varsayımları, görme engelli katılımcıların geri bildirimleriyle doğrulanmalıdır. Nesnenin adını söylemek, yolculuk sırasında verilecek kararın sadece bir parçasıdır.

| Durum | Kullanıcıya yararlı bilgi | Gerekli algı | Başlıca hata riski |
| --- | --- | --- | --- |
| Direk, bariyer, çöp kutusu, kaldırıma bırakılmış scooter | Yürüyüş doğrultusunda mı, sağda mı, ne kadar yakın? | Nesne/maskesi + derinlik + yürüyüş doğrultusu | Sınıfı bilinmeyen engeli yok saymak |
| Merdiven, kaldırım inişi, çukur, açık rögar | Zeminde seviye değişimi var mı, nerede başlıyor? | Zemin bölütleme + geometri + hedefe özel örnekler | Çukuru sıradan koyu bir alan, gölgeyi çukur sanmak |
| Alçak dal, tente, dışarı taşan levha | Baş/gövde hizasında çarpışma ihtimali | Görüş alanı + 3B konum/yükseklik | Sadece yere bakarken üst engeli görememek |
| Park etmiş araçla daralmış kaldırım | Önündeki geçiş alanı daralıyor mu? | Zemin ve nesne maskeleri + geometri | “Kaldırım” etiketini “geçiş güvenli” sanmak |
| Yaklaşan bisiklet, scooter, araç, kalabalık | Hareket yönü ve yakınlaşma; tekrarsız öncelikli uyarı | Takip + kamera hareketini ayırma + zaman içindeki geometri | Telefon sallanmasını nesne hareketi sanmak |
| Yaya geçidi, ışık, kavşak | Geçit/ışık görülüyor mu; ilgili yaya ışığının durumu | Hedef tespiti + küçük bölge sınıflandırma + sahne bağlamı | Yanlış ışığa bakmak; yeşili tek başına geçiş izni saymak |
| Otobüs durağı ve gelen otobüs | Hat numarası, yön, yaklaşan otobüsün hangisi olduğu | Otobüs takibi + yüksek çözünürlüklü OCR + hat verisi | LED titremesi veya başka araçtaki numarayı okumak |
| Sokak tabelası, kapı numarası, giriş | Yazıyı okumak ve konumuyla ilişkilendirmek | OCR + konumlandırma; gerekirse sahne anlatımı | Uzaktaki yazıyı düşük çözünürlükte uydurmak |
| “Önümde nasıl bir ortam var?” | Kısa, yön belirten, işe yarar açıklama | Görsel dil modeli + doğrulanmış algı sonuçları | Akıcı ama görüntüyle desteklenmeyen açıklama |
| Karanlık, bulanıklık, lens kapanması, cam/yansıma | Algının yetersiz olduğunu belirtmek | Görüntü kalitesi + belirsizlik/ölçüm geçerliliği | Sonuç gelmemesini “önüm boş” olarak yorumlamak |

İlk hedef sınıf listesi: insan, bisiklet, motosiklet, araç, otobüs; direk/baba, bariyer, çöp kutusu, park edilmiş scooter, bank, saksı; merdiven, kaldırım inişi, çukur/açık rögar; alçak dal/tente; geçit, yaya ışığı, durak ve giriş. Bunların hepsi aynı modelin kutu sınıfı olmak zorunda değil. Örneğin geçiş genişliği ve seviye farkı geometrik hesap ister.

COCO'nun hazır 80 sınıfı bu listenin tamamını kapsamaz. Daha büyük bir COCO modeli de kendiliğinden yeni sınıf kazanmaz. Aynı sınıftaki nesneyi kaçırma ile sınıfın eğitimde hiç bulunmaması ayrı sorunlardır. [COCO sınıfları](https://docs.ultralytics.com/datasets/detect/coco/)

## 2. Nesne algılama: YOLO dışındaki seçenekler dahil

“Telefon adayı” ifadesi bu cihazda hız garantisi anlamına gelmez. “Bilgisayar referansı”, daha küçük modele etiket önerisi/karşılaştırma sağlayabilecek modeli ifade eder; onun çıktısı da insan doğrulaması gerektirir.

| # | Model / aile | Projeye sağlayabileceği katkı | Sınırlama ve karar | Birincil kaynak |
| --- | --- | --- | --- | --- |
| 01 | YOLO26n/s | Mevcut sisteme yakın, küçük nesne tespit tabanı | Hazır COCO kapsamı sınırlı. n mevcut ölçüm referansı; s sadece daha çok sınıf için çözüm değil | [Ultralytics](https://docs.ultralytics.com/models/yolo26/) |
| 02 | YOLOE-26n/26s | Metinle seçilmiş nesneleri bulma ve maskeleme; hazır kapsamı genişletme adayı | İstenen sınıf adı güvenilir tespit garantisi değil. Sabit sınıflarla mobil export ve maske çıktısı uyarlanmalı. **İlk üç adaydan biri** | [YOLOE](https://docs.ultralytics.com/models/yoloe/) |
| 03 | YOLO-World v2/v2.1 | Açık sözlüklü nesne arama; “şunu bul” türü görevler | Önceden hazırlanmış metin temsilleri avantajlı. İlk deneyde YOLOE ile işlev çakışması var; ikinci sıra | [Tencent deposu](https://github.com/AILab-CVC/YOLO-World) |
| 04 | RF-DETR Nano/Small, Seg Nano | Transformer tabanlı tespit; özel engel verisine uyarlama, maske alternatifi | Nano tespit sürümü bile 30,5 milyon parametre. Telefonda ucuz olduğu varsayılamaz; hazır COCO ağırlığı yeni engelleri kendiliğinden eklemez. **İlk üç adaydan biri** | [Roboflow deposu](https://github.com/roboflow/rf-detr) |
| 05 | RT-DETR / RT-DETRv2-S | YOLO'dan bağımsız, eğitim ve export örnekleri bulunan DETR alternatifi | v2-S yaklaşık 20 milyon parametre. GPU makale hızı telefona taşınamaz; ilk turda RF-DETR/DEIM ile öncelik çakışıyor | [Resmî depo](https://github.com/lyuwenyu/RT-DETR) |
| 06 | DEIMv2-N/Pico | Küçük DETR ailesi; hedef engeller için eğitim adayı | N 3,6 milyon parametre; COCO modeli. Android operatörleri ve gerçek gecikme doğrulanmalı. Güncel lisansı ticari olmayan kullanımla sınırlı. **İlk üç adaydan biri** | [Model tablosu](https://github.com/Intellindust-AI-Lab/DEIMv2), [lisans](https://github.com/Intellindust-AI-Lab/DEIMv2/blob/main/LICENSE.md) |
| 07 | EdgeCrafter | Kompakt görsel transformer; tespit, maske ve poz görevleri için yeni alternatif | İkinci tur araştırma adayı. İsimdeki “edge” POCO ölçümü değil; güncel lisans ticari olmayan kullanım koşullu | [Resmî depo](https://github.com/Intellindust-AI-Lab/EdgeCrafter), [lisans](https://github.com/Intellindust-AI-Lab/EdgeCrafter/blob/main/LICENSE.md) |
| 08 | NanoDet-Plus | Çok küçük modeller, NCNN tabanlı Android örneği | Kapsamı eğitim belirler; düşük işlem maliyeti için karşılaştırma tabanı, en geniş algı için ilk tercih değil | [Resmî depo](https://github.com/RangiLyu/nanodet) |
| 09 | EfficientDet-Lite / SSD MobileNet | Android/MediaPipe dağıtımı pratik küçük modeller | Hazır sınıf kapsamı sorununu çözmez. Güç tüketimi ve dağıtım kolaylığı odaklı yedek taban | [Google görev kılavuzu](https://google-ai-edge.github.io/mediapipe/solutions/object_detection) |
| 10 | Grounding DINO | Metinle tarif edilen engelleri arama; kendi verimiz için etiket önerisi | Bilgisayarda kapsam referansı olarak güçlü aday. Telefonun sürekli kritik döngüsünde hız kanıtı yok | [IDEA Research](https://github.com/IDEA-Research/GroundingDINO) |
| 11 | OWLv2 | Metin veya örnek görüntüyle arama; açık sözlük karşılaştırması | Yayımlanan B/16 checkpoint yaklaşık 590 MiB. İlk kullanım bilgisayarda kapsam testi | [Google Research](https://github.com/google-research/scenic/tree/main/scenic/projects/owl_vit) |
| 12 | Detic | 21 bin sınıflı eğitim üzerinden geniş nesne sözlüğü | Çok sayıda ad bilmek çukur/merdiven uyarısında başarı kanıtı değil. Bilgisayar üzerinde uzun kuyruk nesne referansı | [Meta deposu](https://github.com/facebookresearch/Detic) |

**Kapsamı büyütmenin iki farklı yolu var:** YOLOE/Grounding DINO/OWLv2 gibi metinle sınıf arayan modelleri doğrudan denemek; DEIMv2/RF-DETR gibi sabit sınıflı modelleri kendi hedef engellerimizle eğitmek. RF-DETR'ye geçip aynı COCO ağırlığını kullanmak, tek başına “merdiven ve çukur öğrendik” anlamına gelmez.

## 3. Yol, kaldırım ve nesne sınırları

Bölütleme, görüntüde hangi piksellerin yol, kaldırım veya nesneye ait olduğunu çıkarır. Nesne mesafesini kutunun arkasındaki duvarla karıştırmayı azaltabilir; metre ölçeğini tek başına düzeltmez.

| # | Model / aile | Projeye katkı | Sınırlama ve öncelik | Birincil kaynak |
| --- | --- | --- | --- | --- |
| 13 | PIDNet-S | Yol/kaldırım bölgeleri ve sınırlar; gerçek zaman hedefli mimari | **İlk zemin adayı.** Cityscapes başarısı telefonun yaya bakış açısını garanti etmez; yayımlanan FPS RTX 3090 ölçümüdür | [Resmî depo](https://github.com/XuJiacong/PIDNet) |
| 14 | DDRNet-23-slim | Ayrıntı ve genel bağlamı birlikte kullanan hafif yol sahnesi bölütleme | **PIDNet'in ilk rakibi.** Küçük kaldırım kenarlarının düşük çözünürlükte kaybı ölçülmeli | [Resmî depo](https://github.com/ydhongHIT/DDRNet) |
| 15 | SegFormer-B0/B1 | Hafif transformer ve basit maske başlığı; kullanışlı araştırma tabanı | Hazır Cityscapes B0 ağırlığında 19 sınıf var; merdiven/çukur yok. Model kartının bağladığı NVIDIA lisansı araştırma/değerlendirme koşullu | [Model kartı](https://huggingface.co/nvidia/segformer-b0-finetuned-cityscapes-1024-1024), [lisans](https://github.com/NVlabs/SegFormer/blob/master/LICENSE) |
| 16 | BiSeNet V2 | Ayrıntı ve anlam için iki yol kullanan hızlı bölütleme | İkinci tur hafif alternatif; ilk turda PIDNet/DDRNet yeterli karşılaştırma sağlar | [Araştırma makalesi](https://arxiv.org/abs/2004.02147) |
| 17 | Mask2Former | Sahne bölgeleri ve tekil nesneleri birlikte maskeleme; farklı veri kümeleri | Önce bilgisayarda kaliteli maske/etiket referansı; Android kritik döngüsüne ilk tercih değil | [Meta deposu](https://github.com/facebookresearch/Mask2Former) |
| 18 | SAM 2 / 2.1 | İşaretlenmiş nesneyi görüntü/video boyunca maskeleme | Veri etiketleme ve maske takibi için yararlı. Tek başına “kaldırım güvenli” veya nesnenin anlamını vermez | [Meta deposu](https://github.com/facebookresearch/sam2) |
| 19 | SAM 3 | Metin/görsel istemle nesne bulma, maskeleme ve video takibi | SAM 2'den farklı olarak metinle kavram arayabilir. Öncelik bilgisayarda hedef engel maskeleri; özel SAM lisansı var | [Meta model sayfası](https://ai.meta.com/sam3/), [lisans](https://github.com/facebookresearch/sam3/blob/main/LICENSE) |
| 20 | MobileSAM / MobileSAMv2 | SAM'in daha küçük görüntü kodlayıcısı; ONNX export | “Mobile” adı telefon FPS garantisi değil. Sınıf/geçilebilirlik için başka algı gerekir; maske iyileştirme yedeği | [Resmî depo](https://github.com/ChaoningZhang/MobileSAM) |

Şehir sahnesi etiketleri başlangıç sağlar. Merdiven iniş-çıkışı, rögar, ince tel, baş hizasındaki çıkıntı ve geçirgen yüzeyler için ayrı veri gerekir. Zemin geometrisinde bilinmeyen bir çıkıntı bulunduğunda sistem nesnenin adını bilmese de “önde engel” diyebilmelidir. **Algılanan nesne olmaması, geçiş alanının boş olduğunun kanıtı değildir.**

## 4. Mesafe ve geometri

| # | Model / yöntem | Ne sağlar? | Bizim için karar | Birincil kaynak |
| --- | --- | --- | --- | --- |
| 21 | Depth Anything V2 Small; özellikle Metric Outdoor | Göreli derinlik ailesi ve ayrı metrik iç/dış ortam ağırlıkları | Kurulu metrik dış ortam sürümü ölçüm tabanı. Önce ön işleme ve saha hatası incelenmeli. Göreli sürümün değerleri doğrudan metre değildir | [Metrik modeller](https://github.com/DepthAnything/Depth-Anything-V2/tree/main/metric_depth), [kurulu model kartı](https://huggingface.co/depth-anything/Depth-Anything-V2-Metric-Outdoor-Small-hf) |
| 22 | Depth Anything 3; DA3METRIC-LARGE | Çoklu/göreli geometri ailesi içinde ayrı metrik sürüm | DA3METRIC-LARGE yaklaşık 350 milyon parametre: önce bilgisayar referansı. DA3-SMALL'a geçmek otomatik metrik mesafe sağlamaz | [Model tablosu](https://github.com/ByteDance-Seed/Depth-Anything-3) |
| 23 | Metric3Dv2 | Metrik derinlik ve yüzey normalleri | Kamera bilgisi ve yeniden ölçekleme doğru uygulanarak bilgisayarda geometri karşılaştırması; mobil maliyet henüz bilinmiyor | [Resmî depo](https://github.com/YvanYin/Metric3D) |
| 24 | UniDepthV2, özellikle ViT-S | Metrik derinlik, kamera tahmini ve güven çıktısı; ONNX desteği | **İlk alternatif derinlik deneyi.** ViT-S adı düşük toplam maliyeti kanıtlamaz. CC BY-NC 4.0 kısıtı var | [Resmî depo](https://github.com/lpiccinelli-eth/UniDepth) |
| 25 | Depth Pro | Ayrıntılı metrik derinlik, odak uzunluğu tahmini | Kenar ve mesafe karşılaştırması için bilgisayar referansı. Makaledeki 0,3 saniye standart GPU ölçümü; telefon süresi değil | [Apple deposu](https://github.com/apple/ml-depth-pro) |
| 26 | ARCore Depth / Raw Depth | Kamera hareketi ve mevcut sensörlerden geometri; indirilen tek bir model değil | Destekli cihazda değerli alternatif. **POCO X6 Pro adı resmî listede doğrulanamadı; mevcut çözümün temeli yapılamaz.** Cihazda ARCore erişimi ve Depth desteği ayrıca sorgulanmalı | [Cihaz listesi](https://developers.google.com/ar/devices), [Depth açıklaması](https://developers.google.com/ar/develop/depth), [destek sorgusu](https://developers.google.com/ar/develop/java/depth/developer-guide) |

ARCore'da en iyi doğruluk için belirtilen yaklaşık 0,5–5 m aralığı ve hareket ihtiyacı projemize uygun bir araştırma nedenidir; kesin ölçüm garantisi değildir. KameraX ile mevcut akışa eklenmesi de sadece ağırlık dosyası değiştirmek kadar basit olmaz.

Mevcut yanlış metre değerlerini yalnızca “dış ortam modeli içeride kullanıldı” diye açıklamayalım. Mobil hat şu anda görüntüyü 252×336 boyutuna bilinear esnetiyor. Oran, kamera kırpması, modelin eğitim alanı, çözünürlük ve kutu içindeki arka plan birlikte incelenmeli. PyTorch–ONNX sayısal uyumu, gerçek metre doğruluğu testi değildir. Aynı sahnede ölçülmüş mesafeyle karşılaştırmadan model değişikliğinin iyileştirdiği söylenemez. [Mevcut export kodu](../scripts/export_mobile.py)

Maske kullanmak örnekleme bölgesini düzeltir. Ayrıca ince direğin ön yüzeyi, geniş nesnenin merkezi ve “yürüyüş koridorundaki en yakın yüzey” farklı ölçülerdir. Uyarı için gereken mesafe tanımı açıkça seçilmeli; tek minimum piksel yerine gürültüye dayanıklı yakın yüzey ölçüsü ve belirsizlik kullanılmalıdır.

## 5. Çevreyi cümleyle açıklayan görsel dil modelleri

Bu modeller “fotoğrafta neler var, olay nasıl görünüyor?” sorularına yanıt üretir. Genel sahne açıklamasını güçlendirebilirler. Akıcı yanıtları, gerçek zamanlı engel algısının veya doğrulanmış geometrinin yerini tutmaz. Türkçe anlatım kalitesi ve görüntüde olmayan ayrıntı üretme oranı ayrıca ölçülmelidir.

| # | Model / aile | Güçlü kullanım | Telefon kararı | Birincil kaynak |
| --- | --- | --- | --- | --- |
| 27 | Gemma 4 E2B/E4B | Çok dilli görüntü/video açıklama ve soru-cevap | **Android sahne anlatımında ilk aday E2B.** LiteRT-LM desteği var; yayımlanan E2B paketi 2,58 GB. E2B ifadesi tüm modelin yalnızca 2 milyar parametre olduğu anlamına gelmez. POCO ölçümü yok | [Model kartı](https://ai.google.dev/gemma/docs/core/model_card_4), [LiteRT-LM](https://developers.google.com/edge/litert-lm/models/gemma-4) |
| 28 | Qwen3.5-0.8B / 2B / 4B | Görsel bağlam ve çok dilli anlatım; boyut seçenekleri | **Gemma'nın ilk rakibi 2B; küçük bütçe deneyi 0.8B.** Uygun mobil runtime/export ayrıca doğrulanmalı. Bu küçük sürümler prototip/uyarlama amaçlı sunuluyor | [2B model kartı](https://huggingface.co/Qwen/Qwen3.5-2B), [0.8B](https://huggingface.co/Qwen/Qwen3.5-0.8B) |
| 29 | SmolVLM2 256M/500M/2.2B | Küçük boyutta görüntü ve video açıklama | 500M düşük bellek karşılaştırması; Türkçe ve karmaşık tehlike anlatımı daha büyük modellerle aynı kabul edilemez | [Geliştirici açıklaması](https://huggingface.co/blog/smolvlm2), [500M kartı](https://huggingface.co/HuggingFaceTB/SmolVLM2-500M-Video-Instruct) |
| 30 | Gemma 3n E2B/E4B | Yerel çok kipli mobil uygulamalar | Olgunlaşmış mobil alternatif; yeni deneyde Gemma 4 varken ilk tercih değil, runtime uyumsuzluğunda yedek | [Google DeepMind](https://deepmind.google/models/gemma/gemma-3n/) |
| 31 | FastVLM 0.5B/1.5B | Verimli görsel kodlama, cihaz üzerinde görsel soru-cevap | Resmî uygulama Apple cihazlarına odaklı. Android'e taşıma maliyeti nedeniyle POCO için ilk tercih değil | [Apple deposu](https://github.com/apple-aiml-research/ml-fastvlm) |
| 32 | Florence-2 Base/Large | Görüntü açıklama, kutu, OCR ve bölge görevleri; Base 230M | Bilgisayarda çok görevli referans; görev istemli yapı genel sohbet modeliyle aynı değil. Mobil çıktı üretme gecikmesi ölçülmeli | [Microsoft model kartı](https://huggingface.co/microsoft/Florence-2-base) |
| 33 | Moondream 2 | Açıklama, görsel soru, nesne bulma ve işaretleme | İkinci tur referans. Kartı daha yeni Moondream 3 Preview'a yönlendiriyor; Preview bu raporda ayrıntılı doğrulanmadı ve seçilmedi | [Geliştirici model kartı](https://huggingface.co/vikhyatk/moondream2) |

Önerilen kullanım: kullanıcı “çevreyi anlat” dediğinde kısa açıklama üretmek; gerektiğinde otobüs durağı/giriş gibi bir hedefi tarif etmek. Yürüyüş uyarıları, eldeki algıdan oluşturulan kısa Türkçe kalıplarla da verilebilir; bunun için sürekli bir dil modeli çalıştırmak gerekmez. “Önünde engel var” uyarısı açıklama modelinin yanıtını beklememeli.

Bulut modeli ayrı bir seçenek olarak daha ayrıntılı soru-cevap sunabilir. İnternet gidiş-dönüşü, kullanım maliyeti ve görüntü aktarımı nedeniyle çevrimdışı engel döngüsünün yerine geçmemeli. Mevcut ihtiyaç için önce yerel küçük modellerin katkısını ölçmek daha somut seçimdir.

## 6. Yazılar ve hareket

| # | Model / yöntem | Projeye katkı | Karar | Birincil kaynak |
| --- | --- | --- | --- | --- |
| 34 | ML Kit Text Recognition v2, Latin | Tabela, kapı/hat numarası; Android'e doğrudan entegrasyon | **İlk OCR seçimi.** Paketlenmiş sürüm ilk kullanımda model indirmesi beklemez. LED, hareket ve Türkçe karakter doğruluğu sahada sınanmalı | [Google kılavuzu](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) |
| 35 | PP-OCRv6 Tiny/Small | Küçük/orta OCR hattı ve birleşik dil kapsamı | **ML Kit'in ilk rakibi.** Güncel model ailesi; Android dönüşümü ve Türkçe tabela testi gerekli | [Resmî belge](https://github.com/PaddlePaddle/PaddleOCR/blob/main/docs/version3.x/algorithm/PP-OCRv6/PP-OCRv6.en.md) |
| 36 | PP-OCRv5 Mobile + Latin recognizer | Türkçe dahil Latin dilleri için ayrı tanıyıcı | v6 entegrasyonu sorunluysa alternatif; bütün dil paketlerini yüklemek gerekmez | [Resmî dil tablosu](https://www.paddleocr.ai/latest/en/version3.x/algorithm/PP-OCRv5/PP-OCRv5_multi_languages.html) |
| 37 | ByteTrack | Kareler arasında nesne takibi; aynı engeli tekrar tekrar söylemeyi azaltma | **İlk takip adayı.** Dedektörden gelen kutuları ilişkilendirir; yeni sınıf öğrenmez ve tek başına fiziksel hız ölçmez | [Resmî depo](https://github.com/FoundationVision/ByteTrack) |
| 38 | BoT-SORT | Kamera hareketi telafisi ve isteğe bağlı görünüş özellikleriyle takip | Telefon sallanmasının etkisi nedeniyle ikinci karşılaştırma. Ek maliyet ve kimlik karışması ölçülmeli | [Resmî depo](https://github.com/NirAharon/BoT-SORT) |

OCR'ye bütün kameranın 320×320 görüntüsünü vermek yerine otobüsün/tabelanın orijinal çözünürlüklü bölgesi hazırlanmalı. Birkaç karede aynı hat numarasının okunması ve hat/yön verisiyle kontrol edilmesi, tek karede çıkan rakama güvenmekten daha güçlü kanıt sağlar.

Takipte aynı nesne kimliğini korumak ile “bana yaklaşıyor” demek farklıdır. Kamera dönmesi/yürüme, zaman damgaları, derinlik belirsizliği ve görüntü akışı birlikte değerlendirilmelidir. Mevcut 0.3.0 basit kutu eşlemesi ByteTrack veya tam hareket analizi değildir.

## 7. Yayımlanan sayıların nasıl okunacağı

Aşağıdaki sayılar model geliştiricilerinin raporlarıdır; aynı test protokolünde tarafımızdan üretilmiş karşılaştırma değildir. AP, genel nesne test puanıdır; görme engelli bir kullanıcının engel kaçırma oranı değildir. Çözünürlük ve çıktı başlığı farklıyken doğrudan “bu daha güvenli” sonucu çıkarılamaz.

| Model | Kaynakta parametre | Kaynakta COCO kutu AP | Bizim POCO'da ölçüm |
| --- | --- | --- | --- |
| YOLO26n | 2,4M; kaynakta birleştirilmiş çıkarım modeli | 640 girişte standart 40,9; e2e 40,1 | Bizim 320 girişli APK ölçümleri aşağıda; telefonda COCO AP ölçülmedi |
| DEIMv2-N | 3,6M | 43,0; kendi yayımlanan protokolü | Yok |
| RF-DETR Nano | 30,5M | 384 girişte 48,4 | Yok |
| RT-DETRv2-S | 20M | 640 girişte 48,1 | Yok |

Kaynaklar: [YOLO26](https://docs.ultralytics.com/models/yolo26/), [DEIMv2](https://github.com/Intellindust-AI-Lab/DEIMv2), [RF-DETR](https://github.com/roboflow/rf-detr), [RT-DETR](https://github.com/lyuwenyu/RT-DETR).

RF-DETR'nin Nano adı, bizim YOLO26n ile aynı büyüklükte olduğunu göstermiyor. Parametre sayısı da tek başına hız değildir; işlem türleri, giriş çözünürlüğü, bellek erişimi ve Android yürütücüsü sonucu değiştirir.

## 8. Telefonumuzda bilinenler

POCO X6 Pro, MediaTek Dimensity 8300-Ultra/Mali-G615 kullanır. Snapdragon/QNN için yayımlanan hızlar bu cihaza doğrudan uygulanamaz. Mevcut APK ONNX Runtime CPU, model başına iki iş parçacığı kullanıyor; GPU/NPU etkin değil. [Üretici özellikleri](https://www.mi.com/global/product/poco-x6-pro/)

| Sürüm ve işleyiş | Yerel raporda ölçülen | Sınırı |
| --- | --- | --- |
| 0.1.0: hızlı nesne, ayrı merkez derinliği | Yaklaşık 10,6 yeni nesne sonucu/sn; nesne işlemi 65 ms; derinlik 561 ms | Nesne başına mesafe yoktu; yeni akışla aynı iş değil |
| 0.2.0: nesne + derinlik birlikte bekleniyor | 1,30 analiz/sn; nesne 70,7 ms; derinlik 530,7 ms; analiz girişinden arayüze ortalama 593 ms, P95 684 ms | Yaklaşık 29 saniyelik test; sensörün önceki gecikmesini kapsamaz |
| 0.3.0: hızlı nesne, gecikmiş mesafeyi koşullu eşleme | Derleme/birim testleri tamam; telefon ölçümü henüz yok | Eski 10,6 veya 1,30 analiz/sn sonucu yeni sürümün ölçümü sayılamaz |

Yerel kanıt: [0.1.0 kamera raporu](../reports/android-live/reports/live-1793273964618.json), [0.2.0 kamera raporu](../reports/android-live/reports/live-1793274768825.json), [mobil çalışma notları](mobil.md).

0.2.0 oda denemesinde TV 19,2 m, koltuk 7,5 m tahmin edilmişti; kullanıcının bildirdiği oda boyutu en fazla 5 m. Tek tek gerçek mesafeler kayıtlı olmadığından bununla MAE hesaplayamayız; ancak mesafenin güvenilirliğinin kanıtlanmadığı açıktır. Dış ortamda iyi olduğu da henüz ölçülmüş değil.

## 9. Seçim: hangi modeli hangi sırada denemeli?

| İş | İlk karşılaştırma | Seçim gerekçesi | Başarı kararı |
| --- | --- | --- | --- |
| Nesne kapsamı ve kritik engeller | YOLOE-26n, DEIMv2-N, RF-DETR Nano; mevcut YOLO26n referans | Açık sözlük, küçük özel eğitim ve daha büyük transformer seçeneklerini ayrı sınar | Hedef engellerde kaçırma/yanlış alarm + POCO P95 gecikme |
| Zemin sınırları | PIDNet-S ↔ DDRNet-23-slim | Yürüyüş alanı için sınıf adından daha faydalı piksel bilgisi | Kaldırım kenarı ve geçiş alanında hata; ek işlem maliyeti |
| Mesafe | Düzeltilmiş/karşılaştırılmış DA V2 ön işleme ↔ UniDepthV2 ViT-S; gerekirse Metric3D/DA3Metric bilgisayar referansı | Mevcut hatayı önce ayrıştırır, yeni modelin katkısını ölçer | Ölçülmüş 0,5–5 m mesafeler, hata dağılımı ve ölçüm verememe oranı |
| Sahne anlatımı | Gemma 4 E2B ↔ Qwen3.5-2B; bütçe için 0.8B/SmolVLM2-500M | Android dağıtım yolu ve küçük çok dilli seçenekleri karşılaştırır | Türkçe doğruluk, görüntüye dayanmayan ifade, ilk yararlı cümleye süre |
| Tabela/otobüs | ML Kit ↔ PP-OCRv6 Tiny/Small | Basit Android entegrasyonunu güncel açık modelle karşılaştırır | Hat numarası tam eşleşmesi, yanlış hat okuma, gecikme |
| Zamansal kararlılık | ByteTrack; gerekirse BoT-SORT | Aynı nesneye ait mesafe/uyarıyı tutarlı ilişkilendirme | Kimlik karışması, uyarı tekrarı, kamera hareketi etkisi |

**Bütçe çok sınırlıysa önce zemin ve hedef engel algısını tamamlayalım.** Sahne anlatımı, bu temel işlerin ardından isteğe bağlı mod olarak gelsin. Aşağıdaki yapı öneridir; bütün parçalar APK'da varmış gibi okunmamalıdır:

    Kamera + hareket/zaman bilgisi
        → hızlı nesne/engel algısı ─┐
        → zemin + derinlik ────────┼→ geçerlilik, konum, risk önceliği → kısa ses/titreşim
        → takip ──────────────────┘
        → seçilmiş yazı bölgesi → OCR → istenen yazıyı okuma
        → kullanıcı isterse seçilmiş kareler → sahne anlatımı

Modeller aynı anda her karede çalıştırılmamalı. Kritik döngüye öncelik verilip derinlik/zemin uygun sıklıkta, OCR hedef bulunduğunda, anlatım kullanıcı istediğinde çalıştırılabilir. Frekanslar ölçümle seçilmeli. Eski sonuç zaman aşımına uğradığında veya eşleme güvenilmez olduğunda tekrar kullanılmamalı.

## 10. Hazır modelleri nasıl geliştirebiliriz?

Hazır ağırlığı güncelleyebilir, farklı aileyle değiştirebilir, hedef sınıflarla yeniden eğitebilir ve izin verilen koşullarda küçültüp hızlandırabiliriz. Yeni sürüme geçmek kontrollü bir model değişikliğidir: ağırlık, ön işleme, sınıf listesi, çıktı biçimi ve eşikler birlikte sürümlenir. Model güncellemesi uygulama çalışırken kendiliğinden öğrenme anlamına gelmez.

Kendi veri kümesinin hedefi daha çok sıradan fotoğraf biriktirmek değil, uygulamanın kaçırdığı durumları kapsamak olmalı: farklı telefon tutuşları, hareket bulanıklığı, ters ışık, yağmur, dar kaldırımlar, ince direkler, iniş merdivenleri, çukurlar ve üst engeller. Bir engelin yolumuzu kesip kesmediği de etiketlenmeli.

[SideGuide](https://ytaek-oh.github.io/sideguide) kaldırım engelleri için kullanıcı görüşmeleriyle oluşturulmuş veri ve stereo/maske etiketleri sunduğundan özellikle ilgili bir başlangıç kaynağıdır. Bunun bakış açısı/coğrafyası bizim kullanımımızla aynı sayılmaz; indirme erişimi ve veri kullanım koşulları ayrıca kontrol edilir.

[VizWiz](https://vizwiz.cs.colorado.edu/) görme engelli kullanıcıların gerçekten çektiği görüntüler ve sorular üzerinden sahne açıklaması, kötü kadraj ve cevaplanamayan soruları değerlendirmeye yardım eder; bir yürüyüşte çarpışmayı önleme testi yerine geçmez. Cityscapes/Mapillary türü sokak verisi de telefonla yürüyen kullanıcıya doğrudan eşdeğer değildir.

Büyük modeller bilgisayarda kutu/maske/etiket önerebilir. İnsan kontrolünden geçirilen örneklerle küçük modeli eğitmek veya öğretmen–öğrenci eğitimi yapmak mümkündür. Büyük modelin yanlışlarını otomatik doğru etiket kabul etmek, hatayı küçük modele taşır. FP16/INT8 hızlandırma sonrasında özellikle ince/küçük engeller ve derinlik ölçeği tekrar ölçülmelidir.

## 11. Karşılaştırmayı gerçek kanıta dönüştürme planı

1. **Aynı test setini sabitle:** başlangıç için farklı dış ortam durumlarından 200–300 etiketli fotoğraf ve 20–30 kısa video, mümkünse ölçülmüş yakın mesafeler. Bu sayılar pilot önerisidir; güvenlik kanıtı veya yeterli eğitim verisi sayılmaz.
2. **Rota bazında ayır:** aynı videonun komşu karelerini eğitim ve teste dağıtma. Farklı gün, konum, ışık ve telefon tutuşuyla ayrı test yap.
3. **Hazır kapsamı dürüst karşılaştır:** mevcut sınıflarda bütün modelleri; yeni sınıflarda açık sözlük modellerini önce doğrudan ölç. Sabit sınıflı yeni modelleri hedef veriyle uyarlamadan yeni sınıf başarısı iddia etme.
4. **Kullanıcıya yararlı başarıyı ölç:** kritik engel kaçırma, tehlikeli alanı boş/geçilebilir sanma, yanlış alarm/dakika, ilk doğru uyarıya süre; sınıf başına ayrı rapor. Ortalama AP tek başına seçim ölçütü olmasın.
5. **Mesafeyi ayrı ölç:** gerçek mesafe, model tahmini, belirsiz sonuç ve hata dağılımı; ince engel/arka plan karışması ve telefon hareketi ayrı senaryolar olsun.
6. **POCO'da en iyi iki adayı sınırla:** kamera alma, dönüştürme, model, birleştirme ve kullanıcıya bildirim sürelerini ayrı kaydet. P50/P95, bellek ve en az 15 dakikalık ısıl/pil davranışını ölç. Modelin tek başına hızı ile bütün uygulama hızı farklıdır.
7. **Anlatımı ayrı puanla:** kritik ayrıntıyı atlama, olmayan ayrıntı üretme, sağ/sol karışıklığı, Türkçe anlaşılırlık, yanıt süresi ve sesli bilgi yükü. Yanlış ama akıcı açıklamayı başarı sayma.
8. **Kontrollü kullanıcı denemesi:** önce kaydedilmiş görüntü ve gözetimli kontrollü alan; kullanıcıyla ses sıklığı, kısa uyarı biçimi, titreşim ve belirsizlik bildirimi değerlendirilir. Bu aşamada uygulama bağımsız güvenli yol geçişi kararı veren bir sistem olarak sunulmaz.

## 12. Lisans ve dağıtımda karar değiştiren ayrıntılar

Bu bölüm, araştırmada doğrulanan farkların kısa kaydıdır. Seçilecek tam ağırlık revizyonu, beraberindeki lisans ve bağımlılıklar ayrıca kaydedilmelidir; bir depodaki kod lisansı bütün ağırlıkların aynı lisanslı olduğunu göstermez.

- RF-DETR'nin güncel Nano/Small/Medium/Large tespit modelleri Apache-2.0; bazı diğer boyutları farklı platform lisansındadır. Bütün RF-DETR sürümlerini tek lisanslı saymayalım. [Üreticinin güncel tablosu](https://roboflow.com/model-licenses/rf-detr)
- DEIMv2 ve EdgeCrafter'ın incelenen güncel lisansları ticari olmayan kullanımı esas alıyor. Bitirme araştırması ile daha sonra ticari ürün çıkarma farklı değerlendirilmelidir. [DEIMv2](https://github.com/Intellindust-AI-Lab/DEIMv2/blob/main/LICENSE.md), [EdgeCrafter](https://github.com/Intellindust-AI-Lab/EdgeCrafter/blob/main/LICENSE.md)
- SegFormer model kartı NVIDIA'nın araştırma/değerlendirme amaçlı lisansına bağlanıyor; Apache varsayılmamalı. [Lisans](https://github.com/NVlabs/SegFormer/blob/master/LICENSE)
- DA V2 Small için ana depo Apache-2.0 bildiriyor; büyük sürümler farklı. DA3'te de sürüme göre fark var: DA3METRIC-LARGE Apache-2.0 iken bazı büyük çoklu görüntü sürümleri CC BY-NC. [DA V2](https://github.com/DepthAnything/Depth-Anything-V2), [DA3 tablosu](https://github.com/ByteDance-Seed/Depth-Anything-3)
- SAM 3 özel SAM lisansına sahip; SAM 2'nin lisansını doğrudan ona taşımayalım. [SAM 3](https://github.com/facebookresearch/sam3/blob/main/LICENSE), [SAM 2](https://github.com/facebookresearch/sam2)
- Gemma 4 ve incelenen Qwen3.5 küçük kartları Apache-2.0 bildiriyor. Apple FastVLM kod ve ağırlık lisanslarını ayrı sunuyor. [Gemma 4](https://ai.google.dev/gemma/docs/core/model_card_4), [Qwen3.5](https://huggingface.co/Qwen/Qwen3.5-2B), [FastVLM](https://github.com/apple-aiml-research/ml-fastvlm)

Bu araştırma APK'nın modellerini değiştirmedi. Mevcut APK hâlâ YOLO26n + Depth Anything V2 Metric Outdoor Small kullanıyor. Önceki dar model yol haritasının yerini bu daha geniş karşılaştırma ve deney sırası alır.
