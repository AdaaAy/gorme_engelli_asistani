# Bilgisayar karşılaştırma paketinin doğrulaması — 30 Ekim 2026

Hazır modeller: YOLO26n, YOLOE-26n, DEIMv2-N, RF-DETR Nano, PIDNet-S,
SegFormer-B0, Depth Anything V2 Metric Outdoor Small.

`scripts/test_comparison.py` sekiz testten geçti. Gerçek model çalıştırması:
iki fotoğraf (mevcut otobüs örneği, PIDNet deposundaki sokak örneği) ve üretilmiş
kısa test videosundan iki kare. Her model dört kareyi, her kare üç süre ölçümünü
tamamladı: toplam 84 ölçüm çağrısı, ayrıca model başına üç ısınma çağrısı.
Bu örnekler **işlev kontrolüdür**, bağımsız saha doğruluğu veya başarı oranı testi değildir.
Video aynı fotoğrafın tekrarından üretildiği için hareket/takip başarısı ölçülmedi.

Kontroller:

- Yedi modelin ağırlık SHA256'ları ve yerel dosyaları doğrulandı.
- Çevrimdışı ayarla çalışan ayrı model süreçleri, aynı önbelleğe alınmış RGB kareleri kullandı.
- EXIF yönü, video boyunca kare örnekleme, ortak kare hash'leri kontrol edildi.
- Nesne sınıf isimleri/koordinatları, 19 sınıflı maskeler, sonlu ve uygun boyutlu ham derinlik dizileri kontrol edildi.
- Geçersiz girdi, model sürecinin hata vermesi, model arası durdurma ve aktif süreçte durdurma denendi.
- Windows'ta okuyucunun kısa süreli kilitlediği JSON dosyasını atomik değiştirme, yeniden denemeyle doğrulandı.
- Ana ortam ve ayrı karşılaştırma ortamında `pip check` geçti.
- Mevcut masaüstü uygulamasına eklenen karşılaştırma açma düğmesinin devre dışı kalma ve başlatma davranışı kontrol edildi.
- Gerçek arayüzde örnek fotoğraf ekleme, çalıştırma, sonuç gösterme, model değiştirme, piksele tıklayıp mesafe okuma ve gözlem notu kaydetme denendi.
- Masaüstü kısayolu oluşturuldu: `Model Karşılaştırma.lnk`.

Teknik kayıt: `reports/comparison-verified.json`; test günlüğü: `reports/comparison-tests.log`.
Gerçek bütünleşme raporu, doğrulama JSON'undaki `run` alanının gösterdiği klasörde.
Arayüzden oluşturulan örnek sonuçlar `outputs/karsilastirma/` içinde; kullanıcı gözlem notu
kaydetme testi açıkça “Arayüz kontrolü” olarak işaretlendi, gerçek mesafe etiketi girilmedi.

Düzeltilen uyumluluk sorunları:

- TorchScript'in Türkçe klasör yolunda dosya açma sorunu: MobileCLIP dosyası ikili akış olarak yükleniyor.
- YOLOE istemleri modelin özgün yardımcı metin başlığından geçirilerek kullanılıyor.
- DEIM safetensors dosyasındaki paylaşılan parametreler, aynı ağırlık dosyasındaki kopyalarından bağlanıyor;
  eksik parametreler rastgele başlatılmıyor, yükleme kesin anahtar kontrolüyle yapılıyor.
- RF-DETR'nin seyrek COCO sınıf kimlikleri, modelin döndürdüğü sınıf adı eşlemesiyle okunuyor.
- Windows ilerleme dosyası kilidi ve yüksek DPI'da tablo satır yüksekliği düzeltildi.

Sınırlar: masaüstü FP32/PyTorch ölçümü, canlı kamera veya telefon FPS'i değildir. Etiketli
doğruluk puanı henüz yok. Mevcut Android/APK değiştirilmedi. Mesafe tarafında tek model var;
alternatif derinlik, OCR ve sahne anlatımı modelleri henüz bu karşılaştırma paketinde değil.
