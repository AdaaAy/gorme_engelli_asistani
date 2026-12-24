# İlk deneyde ne öğreniyoruz?

İlk hedefimiz bir fotoğraftan iki ayrı çıktı almak ve bunların ne anlama geldiğini açıklayabilmek.
İki modelin sonuçları bu aşamada birleştirilmez.

1. **Piksel, çözünürlük, RGB:** `common.load_image` fotoğrafı RGB'ye dönüştürür.
   Çözünürlük genişlik × yüksekliktir. Her pikselde kırmızı, yeşil ve mavi kanal bulunur.
   Model çıktısındaki `(x, y)` fotoğraf koordinatıdır; NumPy'de erişim `[y, x]` sırasındadır.
2. **Tensor:** `depth.py` içindeki `inputs['pixel_values']` modelin okuyabildiği çok boyutlu
   sayı dizisidir. Tipik düzen `[batch, kanal, yükseklik, genişlik]` olur.
3. **Preprocessing:** `processor(...)` fotoğrafı uygun boyuta ve sayısal aralığa getirir.
   YOLO aynı işi `model.predict(...)` içinde yapar. İkisinin giriş boyutlarının aynı olması gerekmez.
4. **Pretrained model ve weights:** İndirdiğimiz `.pt` ve `.safetensors` dosyaları daha önce
   eğitimle bulunmuş parametreleri içerir. Biz bu çalışmada eğitim yapmıyoruz.
5. **Inference:** Hazır modele yeni bir fotoğraf vererek tahmin alma işlemidir.
   `torch.inference_mode()` gradyan hesaplamasını kapatır; `model.eval()` eğitim davranışını kapatır.
6. **Bounding box, class, confidence:** `detect.py` kutunun sol üst ve sağ alt köşesini
   `xyxy`, nesne türünü `class_name`, model skorunu `confidence` olarak kaydeder.
   Confidence değeri doğrudan “yüzde şu kadar güvenli” veya doğruluğu kalibre edilmiş bir olasılık değildir.
7. **NMS:** Aynı nesneye ait çok sayıda kutuyu azaltma yöntemidir. YOLO26'nın NMS gerektirmeyen
   çıkarım yolu da bulunur. Çalışan paketin gerçek `end2end` ayarı `detections.json` içinde kaydedilir;
   her YOLO26 çalıştırmasında ayrıca NMS yapıldığını varsaymayın.
8. **Depth map:** Her piksele bir derinlik değeri karşılık gelir. `depth.py`, modelin ham çıktısını
   `depth_native_m.npy` dosyasında korur; fotoğraf boyutuna hizalanmış değerleri `depth_m.npy` içinde tutar.
9. **Relative ve metric depth:** Göreli derinlik yakınlık/uzaklık ilişkisini verir; metre ölçeği
   garanti değildir. Seçtiğimiz model metre ölçeğini tahmin etmek için eğitilmiştir.
   Bu, yeni bir kamerada veya sahnede ölçümün doğru olduğu anlamına gelmez.
10. **CPU, GPU ve CUDA:** CPU genel işlemleri yürütür. GPU modelin paralel sayısal hesaplamalarını
    yapar. CUDA, bu projede PyTorch'un NVIDIA GPU'yu kullanmasını sağlar. `.to('cuda:0')` veriyi/modeli
    GPU'ya taşır. Kontrol betiği gerçek bir GPU matris çarpımını CPU sonucuyla karşılaştırır.
11. **Latency ve FPS:** Gecikme bir işlemin tamamlanma süresidir. `1000 / milisaniye`, ancak ölçülen
    kapsam için teorik bir saniyelik hız verir. Kamera, ses ve diğer işlemler dahil edilmeden uygulamanın
    FPS değeri olarak kullanılamaz. GPU asenkron çalıştığı için süre sınırlarında senkronizasyon gerekir.

## İlk alıştırma

Önce `detect.py` komutunu çalıştırıp görüntü ile JSON'u yan yana açın. Üç kutu seçip koordinatlarını
fotoğraftaki nesnelerle eşleştirin. Ardından confidence eşiğini `0.25` yerine `0.60` yapın:
hangi kutular kayboldu? Bu, modelin yeniden eğitildiği anlamına gelmez; sonuç filtresi değişmiştir.

Sonra `depth.py` çalıştırın. `depth.json` içindeki üç örnek pikselin fotoğrafta nereye denk geldiğine
bakın. Renkli PNG'deki bir rengin kendisini metre değeri sanmayın; sayıyı `.npy` dosyasından okuyun.
Gökyüzü, parlak yüzey veya nesne sınırı gibi bölgelerde tahminlerin neden belirsiz olabileceğini not edin.

Gerçek uzaklık ölçümü olmadan “%95 doğru” gibi bir sonuç çıkarmayın. Hazır YOLO'nun tanımadığı bir
çukur veya kaldırım kenarı bulunabilir; kutu olmaması yolun açık ya da güvenli olduğunu göstermez.
