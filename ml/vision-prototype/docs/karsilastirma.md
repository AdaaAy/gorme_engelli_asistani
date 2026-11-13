# Model karşılaştırma: nasıl kullanacağım?

Masaüstündeki **Model Karşılaştırma** kısayoluna çift tıkla. VS Code açman gerekmiyor.
Proje klasöründeki **Karsilastirma Ac.vbs** de aynı pencereyi açar.
Mevcut Görme Asistanı penceresinde sağ üstte **Modelleri karşılaştır…** düğmesi bulunur.

## 1. Dosyaları ekle, karşılaştırmayı başlat

1. **Dosya ekle…** ile birden fazla fotoğraf veya video seç. **Klasör ekle…** alt klasörleri de tarar.
2. İlk denemede işaretli dört nesne modeli kalsın. Yol/kaldırım için PIDNet ve SegFormer'ı, mesafe için Depth Anything'i ayrıca işaretleyebilirsin.
3. **Karşılaştırmayı başlat** düğmesine bas. İlk açılışta modellerin yüklenmesini bekle; ilerleme altta görünür.
4. Sonuç ekranında soldan bir görüntü seç. **Sonuç A** ve **Sonuç B** listelerinden karşılaştıracağın iki modeli seç.
5. **A için not ekle** ile A'daki modelin kaçırdığı nesneleri ve yanlış tespitlerini yaz. Bu kayıt o görüntüye ve o modele bağlanır.
6. **Raporu aç** ile sonuçların tamamını tarayıcıda incele. Bu rapor yerel bir dosyadır; internete görüntü göndermez.

**Örnek fotoğraf ekle** düğmesiyle kendi fotoğrafların gelmeden deneyebilirsin.
Her çalıştırma ayrı klasöre kaydolur. Sonradan **Önceki sonucu aç…** ile bu klasörü seçebilirsin.
Bir model hata verirse diğerleri çalışmaya devam eder. Hatalı satıra çift tıklayınca hata açıklaması görünür.
**Durdur** veya pencereyi kapatma, devam eden işi durdurur; tamamlanmış sonuçlar korunur.

## 2. Hangi model neyi karşılaştırıyor?

| Model | Bakacağımız konu | Sınırı |
|---|---|---|
| YOLO26n | Şu anki nesne modelimiz; başlangıç referansı | 80 COCO sınıfı |
| YOLOE-26n | Daha geniş nesne/engel isimleriyle tespit | Yazılan bir ismi gerçekten tanıdığını test etmeliyiz |
| DEIMv2-N | YOLO dışındaki küçük nesne modeli | 80 COCO sınıfı |
| RF-DETR Nano | Transformer tabanlı nesne modeli | 80 COCO sınıfı; “Nano” adı modellerin aynı büyüklükte olduğu anlamına gelmez |
| PIDNet-S | Yol, kaldırım, direk, araç gibi alanların boyanması | Cityscapes 19 sınıfı; merdiven ve çukur sınıfı yok |
| SegFormer-B0 | Aynı alanları farklı bir mimariyle boyama | Cityscapes 19 sınıfı; merdiven ve çukur sınıfı yok |
| Depth Anything V2 Metric Outdoor Small | Mevcut dış ortam mesafe tahmininin kontrolü | Tek kameradan tahmin; gerçek metreyle karşılaştırılmalı |

YOLOE için COCO sınıflarına ek olarak **direk, yol babası, çöp kutusu, bariyer, trafik konisi,
elektrikli scooter, merdiven, kaldırım kenarı, çukur, açık rögar, ağaç, ağaç dalı, tente, kapı,
otobüs durağı, yaya geçidi, hissedilebilir zemin** istemleri tanımlı. İngilizce model istemleri
`scripts/comparison_catalog.py` içindeki `EXTRA_PROMPTS` alanındadır. İstem listesini değiştirmek
yeni eğitim değildir; sonuçları iyileştirebilir veya kötüleştirebilir. Kullanılan liste rapora kaydedilir.

Bu paket ilk eleme içindir. Nesne kutularını, zemin haritasını ve mesafeyi tek bir başarı puanında
karıştırmıyoruz. Mesafe tarafında şu an **bir** model var; alternatif derinlik modeli karşılaştırması henüz eklenmedi.
Görsel dil modeliyle serbest sahne anlatımı, OCR ve telefona yeni model aktarımı bu paketin parçası değil.

## 3. Sonuçları nasıl okuyacağım?

- **Kutular:** Nesnenin adı ve modelin güven puanı görünür. Çok kutu olması daha iyi olduğu anlamına gelmez.
- **Zemin:** Renkli alana tıklayınca modelin orayı hangi sınıf olarak gördüğünü okuyabilirsin. Alan yüzdesi doğruluk yüzdesi değildir.
- **Mesafe:** Derinlik görüntüsünde nesnenin bulunduğu noktaya tıkla. O piksel için tahmini metre görünür. Bu ekranda nesne kutusu ile otomatik eşleştirme yapılmaz.
- **ms:** Analiz süresi; düşük olması daha hızlıdır. 100 ms = 0,1 saniye. Seçilen karenin süresi resmin altında, tüm deneyin ortalaması tabloda görünür.
- **p95:** Ölçümlerin %95'inin altında kaldığı süre. Az sayıda karede yaklaşık bir özet verir.

**Bu bilgisayarın RTX GPU süresini telefon FPS'i olarak kullanmayacağız.** Buradaki kısa listeyi
seçtikten sonra dönüştürülebilen modelleri telefonda ayrıca ölçeceğiz. Bu testte model açılışı,
dosya okuma, çizim ve kayıt süre ortalamasına dahil değildir; dolayısıyla 1000/ms değeri uygulamanın
uçtan uca kamera FPS'i değildir. Hız ölçerken diğer ağır GPU işlerini kapat; bilgisayarı prize tak.

Varsayılan güven eşiği 0,25. Aynı eşik modeller arasında aynı güvenilirlik anlamına gelmez.
İlk sonuçta kaçırma fazlaysa ikinci deneyde 0,15 eşiğini de inceleyebiliriz. Eşik ve kullanılan
modeller her raporda saklanır. Hiç nesne olmayan görüntüleri de incelemek yanlış alarmları görmeyi sağlar.

## 4. Yarın ne çekeyim?

İlk tur için **20–30 farklı fotoğraf ve 3–5 adet 5–10 saniyelik kısa video** yeterli.

| Sahne | Örnekler |
|---|---|
| Yürüme yolu | Açık kaldırım, dar kaldırım, kaldırıma park etmiş araç/scooter |
| Küçük engeller | Direk, yol babası, çöp kutusu, koni, bariyer |
| Seviye değişimi | Merdiven, kaldırım kenarı, rampa, görülebilen çukur |
| İnsan ve trafik | İnsan, bisiklet, araba, motosiklet, otobüs |
| Baş hizasındaki engeller | Dal, tabela, tente |
| Zor görüntü | Gölge, ters ışık, uzaktaki küçük nesne, kısmen kapanmış nesne |
| Kontrol görüntüsü | Boş ve engelsiz görünen birkaç yol/kaldırım |

Aynı nesnenin yakın/orta/uzak görüntülerini al; yalnız kolay ve merkezdeki nesneleri çekme.
Telefonu gerçek kullanımda tutmayı düşündüğün yükseklik ve açıya yakın tut. Videoda yavaşça yön değiştir;
kamerayı çok hızlı sallamak ayrı bir bulanıklık testi olur. Tehlikeli bir noktaya yaklaşmadan görüntü al.

**Mesafe için 5–10 fotoğrafta**, mümkünse kamera ile nesnenin görünen yüzeyi arasındaki gerçek mesafeyi
metreyle ölç: örneğin 1 m, 2 m, 3 m, 5 m. Nesnenin adı ve fotoğraf adıyla birlikte not al:

`IMG_1234.jpg — çöp kutusu, ön yüzey — 2,0 m — gölge`

Ölçmediğin değere “yaklaşık” yaz. Odanın/yolun toplam uzunluğu, belirli pikselin gerçek mesafesi yerine geçmez.
Orijinal JPG/PNG ve MP4/MOV dosyalarını USB ile aktar; mesajlaşma uygulamasının sıkıştırdığı kopyaları kullanma.
HEIC bu arayüzde desteklenmiyor; mümkünse kameranın JPG/uyumlu fotoğraf biçimini seç.
Fotoğrafları yeniden adlandırmak zorunda değilsin; uygulama kaynak adı ve dosya özetiyle kayıt tutar.

## 5. Sonra neye göre karar vereceğiz?

Önce aynı görüntüde **kaçırılan önemli engel**, **yanlış alarm**, **nesnenin doğru adı/konumu** ve
**işleme süresini** inceleyeceğiz. Hedefler farklı: kutu modellerinde nesne ve konum; zemin modellerinde
kaldırım/yol sınırı; mesafede gerçek değere göre hata.

Bu arayüz henüz otomatik precision/recall/mAP/IoU üretmez. Bunlar için fotoğraflardaki gerçek kutu/alanları
etiketlemek gerekir. Gözlem notları ilk eleme için saklanır. Sonraki adım: öncelikli engel listesini ve
etiketleri çıkarıp eğitim gereksinimini belirlemek, aday modeli ayrı bir test grubunda değerlendirmek ve
telefonda gecikme/ısınma ölçmek. Eğitimde kullandığımız görüntülerle son başarıyı ölçmeyeceğiz.

## Teknik kayıt ve tekrar kurulum

- Sonuçlar: `outputs/karsilastirma/<tarih>/`. Tam klasörü sakla; rapor görselleri yan dosyalara bağlıdır.
- `manifest.json`: kaynak dosya SHA256'ları, ortak kareler, model sürümleri/hashi, ayarlar, süre özetleri.
- `inputs/`: bütün modellerin okuduğu aynı RGB PNG kareleri. EXIF yönü uygulanır; uzun kenar en çok 1280 piksele küçültülür.
- `results/<model>/`: görselleştirme, kare başına JSON ve ms ölçümleri, ham maske/derinlik, `summary.json`, `worker.log`.
- `sureler.csv`: Excel'de açılabilir süre tablosu. `rapor.html`: çevrimdışı rapor. `reviews.json`: kaydedilen gözlem notları.
- Varsayılan: model başına 3 ısınma; her karede 3 ölçüm tekrarı; FP32, batch 1, CPU 4 iş parçacığı, CUDA varsa kullanılır.
- Süre kapsamı: modelin kendi ön işlemesi + ileri geçiş + son işleme + CPU'ya sonuç aktarımı. CUDA ölçüm sınırlarında senkronize edilir.
- Modeller sırayla ayrı süreçlerde çalışır. Girişleri aynı kaynak kareden gelir; kendi çözünürlük/ön işlemeleri farklıdır. Bunlar tabloda/katalogda kayıtlıdır.
- Videoda varsayılan 1 sn aralık, en fazla 30 kare. Sınır aşılırsa videonun tamamına yayılan eşit aralıklı kareler seçilir.
  Zamanlar bildirilen FPS'e göre yaklaşık hesaplanır; değişken FPS videoda kesin zaman damgası sayılmaz. Canlı akış ve takip testi değildir.
- YOLOE-seg modeli maske hesabı da yapar; bu ilk karşılaştırma kutuları kullanır. Bu ek maliyet ölçüme dahildir.
- RF-DETR eager PyTorch ile ölçülür; TensorRT/FP16/derleme optimizasyonu yoktur. Sonuç en hızlı ulaşılabilecek sürümünü temsil etmez.
- PIDNet uzun kenar ≤1024 ve 64 katına dolgu; SegFormer 512×512; DEIM 640×640; YOLO 640 letterbox; derinlik özgün işlemcisiyle çalışır.
- Derinlik renkleri 0–20 m sabit ölçekte çizilir; daha uzak değerler aynı renge sıkışır. `.npy` dosyası kırpılmamış tahmini metre değerlerini içerir.

Yeni bağımlılıklar `.venv-comparison` içindedir. Ana `.venv` ve Android modelleri korunmuştur.
Karşılaştırma ortamı ana ortamın CUDA/Pillow/OpenCV paketlerini salt okunur biçimde kullanır;
RF-DETR için gereken Transformers 5 yalnız karşılaştırma ortamındadır. Depth Anything işçisi eski
Transformers 4 API'siyle ana ortamda çalışır. Kurulum yolu taşınırsa `.pth` yolunu yeniden üretmek gerekir.

Ana ortam kurulmuş bir bilgisayarda tekrar kurmak için:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/setup_comparison.ps1
.venv\Scripts\python.exe scripts/test_comparison.py
```

`requirements-comparison.txt` doğrudan paketleri, `requirements-comparison-lock.txt` kurulu ek paket
sürümlerini, `comparison-models.lock.json` ağırlık kaynaklarını ve SHA256'ları sabitler.
`vendor/DEIMv2` ve `vendor/PIDNet` kaynak commit'leri de sabitlenmiştir. Çalıştırma sırasında model dosyaları
doğrulanır; model indirmeleri yalnız hazırlık betiğinde yapılır. İnceleme işçileri çevrimdışı ayarla çalışır.

Model lisansları aynı değil: Ultralytics AGPL/ticari koşulları, DEIMv2 ticari olmayan araştırma,
SegFormer NVIDIA araştırma/değerlendirme koşulları gibi farklar vardır. Bu çalışma araştırma karşılaştırmasıdır.
Kaynaklar ve geniş aday listesi: [Model araştırması](model-arastirmasi-2026-10-29.md).

Resmî kaynaklar: [Ultralytics](https://github.com/ultralytics/ultralytics),
[DEIMv2](https://github.com/Intellindust-AI-Lab/DEIMv2),
[RF-DETR](https://github.com/roboflow/rf-detr), [PIDNet](https://github.com/XuJiacong/PIDNet),
[SegFormer model kartı](https://huggingface.co/nvidia/segformer-b0-finetuned-cityscapes-1024-1024),
[Depth Anything V2](https://github.com/DepthAnything/Depth-Anything-V2).
PIDNet ağırlığı Qualcomm'un özgün PIDNet-S doğrulama ağırlıklarını dağıttığı
[açık model paketinden](https://github.com/qualcomm/ai-hub-models/blob/main/src/qai_hub_models/models/pidnet/model.py) alınmıştır.
