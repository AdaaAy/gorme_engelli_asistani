# Adım Lab 0.1 · Mobilio ile karşılaştırma

> Bu belge 0.1 tesliminin tarihçesidir. Güncel özellikler, izinler ve kapsam için [0.2 saha notlarına](SAHA-02.md) bakın.

## Doğrudan alınanlar

Harvard'ın [Mobilio deposu](https://github.com/Harvard-Slade-Lab/Mobilio/tree/9dd54b80e95a48a95bde9d405ce6e632d66fbff9) tasarım ve kaynak incelemesinde referanstır. Bu projeye kopyalanmış C# kodu, Unity sahnesi, eğitim kodu veya Harvard model ağırlığı yoktur. [Çalışmanın](https://arxiv.org/abs/2605.29120v1) deneyinde kullanılan model ile Adım'ın PP modeli farklı eğitimlerden gelir. Makaledeki kullanıcı sonuçları bu APK'ya aktarılamaz.

| Parça | Mobilio yaklaşımı | Adım Lab'de mevcut karşılık |
|---|---|---|
| Algılama | Göğüs hizası, ayrı yüzey ve fiziksel engel analizi | Aynı ayrım, Android kamera ve çıkarım işçileri. Birikmiş kare kuyruğu yok. |
| [Vision.cs](https://github.com/Harvard-Slade-Lab/Mobilio/blob/9dd54b80e95a48a95bde9d405ce6e632d66fbff9/scripts/Vision.cs) | Mapillary ile özelleştirilmiş PP-MobileSeg-Tiny, Unity Sentis, merkezi kare kırpma | Üç yayımlanmış ağ, en-boy oranı korunmuş dolgu, ortak yol ve kaldırım görünümü. Bütün kamera alanı korunur. Dolgunun özellikle dik görüntülerde doğruluk maliyeti cihazda kontrol edilecek. |
| [DepthImage.cs](https://github.com/Harvard-Slade-Lab/Mobilio/blob/9dd54b80e95a48a95bde9d405ce6e632d66fbff9/scripts/DepthImage.cs) | Derinlikten 3B nokta, doluluk ve alternatif yön arama | Android ham derinliği ile güven eşiği, artan zaman damgası, yerçekimine göre yönelim ve sabit ileri koridor deneyi. Tam dünya doluluk haritası, alternatif yön arama henüz yok. |
| Karar ve bildirim | Yüzey yönü, güzergâh takibi ve sesli geri bildirim | Şu an geliştirici ekranı ve ölçüm. GPS, sağa/sola komut, titreşim, sesli yönlendirme ve engelden kaçınma henüz yok. |
| Kıyas | Makale belirli bir donanım ve kullanıcı deneyini raporluyor | Aynı RGB karelerini yeniden çalıştırma, ortak etiketler, cihaz günlüğü, yan yana hata analizi ve bilgisayar ile telefonun çıkarımını denetleyen test paketi. |

## Modellerin kökeni

| Model | Kaynak | İşleme ve uyarlama |
|---|---|---|
| PIDNet-S | [LiteRT Community, Cityscapes](https://huggingface.co/litert-community/PIDNet-S-Cityscapes-LiteRT) | Yayımlanan TFLite dosyası olduğu gibi kullanılır. 1024² RGB, ImageNet normalizasyonu. 19×128×128 skorlarına piksel bazında argmax. CPU veya isteğe bağlı GPU. |
| YOLO26n-sem | [Ultralytics varlıkları](https://github.com/ultralytics/assets/releases/tag/v8.4.0) ve [görev dokümanı](https://docs.ultralytics.com/tasks/semantic/) | Yayımlanan Cityscapes ONNX dosyası olduğu gibi kullanılır. 1024², RGB 0–1. Çıktı uint8 sınıf indeksi. ONNX Runtime CPU. Dosyadaki lisans alanı AGPL-3.0. |
| PP-MobileSeg-Tiny | [PaddleSeg resmi ADE20K paketi](https://github.com/PaddlePaddle/PaddleSeg/blob/release/2.10/configs/pp_mobileseg/README.md) | Yayımlanan Paddle ağırlıkları korunur. 512², paketteki deploy.yaml ile ImageNet normalizasyonu. ONNX opset 13'e dönüştürüldü. VIM son eşlemesi düzeltildi. ONNX Runtime CPU. |

Üçü de FP32 girdi alır. Çözünürlük ve çalışma motorları farklı olduğundan test, seçilen hazır paketlerin telefondaki davranışını kıyaslar. Saf ağ mimarisi hız karşılaştırması iddiası yoktur. Ortak görünümde Cityscapes yol 0 ve kaldırım 1, ADE20K sıfır tabanlı yol 6 ve kaldırım 11 kullanılır. Diğer sınıflar için geçiş kararı çıkmaz. Model kaynakları, lisansları, veri seti koşulları ve dağıtım gereklilikleri paylaşım öncesi ayrıca incelenmeli. Model dosyaları Git üzerinden dağıtılmıyor.

### PP dönüşümünde giderilen hata

Paddle2ONNX 1.3.1, son döngüdeki indeksli atamayı kaybetti. İlk dönüşümün tüm çıktısı sıfırdı. [PaddleSeg'in VIM kodundaki](https://github.com/PaddlePaddle/PaddleSeg/blob/release/2.10/paddleseg/models/pp_mobileseg.py#L69-L85) pred_retrieve[pred == i] = labelset[i] eşlemesi için ONNX Gather(labelset, pred) ve Cast kullanıldı. Öğrenilmiş katman değiştirilmedi.

Windows Paddle 2.6.2 varsayılan çıkarım optimizasyonu ile referans çıktı önemli ölçüde farklıydı. Statik yürütücüyle ilk karede yaklaşık %99,99 uyum görüldü. Dört kare için sabit referans olarak IR optimizasyonu kapatılmış Paddle çıkarımı kullanıldı. ONNX ile sınıf kimliği eşleşmesi %99,9989–100. Bu oran iki yürütücünün teknik tutarlılığıdır. Sahne doğruluğunu veya Android uyumunu kanıtlamaz. Windows optimizasyonu farkının tekil sebebi yalıtılmadı.

## Dört kareden öğrenilenler

[Google SANPO](https://google-research-datasets.github.io/sanpo_dataset/) gerçek eğitim bölümünde, insan etiketi ve yol/kaldırım pikselleri bulunan dört oturumun ilk göğüs-sol kareleri kullanıldı. [Ham sınıf kimlikleri](https://github.com/google-research-datasets/sanpo_dataset/blob/main/sanpo_dataset/lib/labelmap.json) kırmızı kanaldan alındı. Resmî test bölümü kullanılmadı. Bu oturumlar ileride nihai doğrulamaya ayrılmamalı.

- 0001 merkezinde yaya geçidi var. Üç ağın bu bölgeyi aynı sınıfa sokması doğruluk kanıtı sayılmaz.
- 0002 merkezinin tamamı SANPO sınıfı 6, kaplamalı yaya yolu. Kaldırım sınıfı 3 tüm görüntünün yaklaşık %0,49'u. Burada üç modelin düşük kaldırım yakalama oranı ön plandaki geniş alanın gerçek etiketini açıklamaz. Yaya yolu ve kaldırım ayrı tutulmalı.
- 0003 kar bulunan sahnede gerçek kaldırım görüntünün yaklaşık %53,3'ü. PIDNet ve YOLO bunun sırasıyla %2,85 ve %2,77'sini yakaladı. PP %43,82'sini buldu ancak kenardaki karı da kaldırıma katıyor.
- 0004'te üç modelin kaldırım yakalama oranları %53,55–93,39 arasında. Küçük testin toplam puanları sahne seçimine çok duyarlı. İlk eğitim kararı ertelendi.

[Sonuçlar](results/sanpo/sonuc.md) · Yerel galeri · `reports/sanpo/masks/gallery.html`

## Engelleri değerlendirirken sınırlar

[ARCore Raw Depth](https://developers.google.com/ar/develop/java/depth/raw-depth) seyrek olabilir. Koridor filtresi aynı zaman damgalı ölçümü yeniden saymaz. Geçerli güven eşiği 128/255, optik Z aralığı 0,2–8 m. Kamera pozuyla dünya düşeyi hesaplanır. Öne izdüşüm 0,25–2,5 m ve yatayda ±0,40 m ile sınırlıdır. Varsayılan göğüs yüksekliği 1,35 m. Kameraya göre −1,02 ile +0,75 m arası incelenir. 10 cm mesafe diliminde en az altı nokta ve art arda iki yeni örnekte yakın sonuç aranır. Bunlar ilk deney parametreleridir. Saha kalibrasyonu yapılmadı.

Bu tasarım eğim, yanlış montaj yüksekliği, alçak engel, çukur, bordür, uzak veya hareketli hedef, ince dal ve parlak yüzeylerde hata verebilir. Kamera yönü yürüyüş doğrultusuyla örtüşmeyebilir. İzlenen piksel sayısı ve kapsama, güvenli geçişi kanıtlamaz. Takip kaybı eski kanıtı sıfırlar. Yalnız sensör koşulu ile her modelin aynı cihazdaki yükü ayrıca ölçülür. Hedef hareket doğrultusu, zemin uyarlaması, zamansal doluluk ve fiziksel bildirim ölçümü sonraki mühendislik adımlarıdır.

## İlk teslimin doğrulama sınırı

JVM üstünde dokuz çekirdek testi, Robolectric üzerinde bir Compose etkileşim testi ve dört Python rapor testi geçti. İmzalı debug APK oluşturuldu. Android Lint ilk tam kontrolde 0 hata ve 19 uyarı bildirdi. Bunlar sürüm önerileri, sabit dik ekran, izin kaldırma beyanları, yedekleme yapılandırması ve KTX tavsiyesini içeriyor. Son APK'nın sistem izinlerinde yalnız kamera var. Android cihaz testi paketi derlendi. Bağlı telefon olmadığı için iki cihaz testi, canlı ARCore, kamera, GPU ve sürdürülebilir hız kontrolleri çalıştırılmadı.
