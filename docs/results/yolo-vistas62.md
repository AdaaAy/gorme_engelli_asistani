# YOLO26n-sem · Mapillary 62 ve iki SANPO sürümü

[Üç paketi ve SHA256SUMS dosyasını indir](https://github.com/AdaaAy/gorme_engelli_asistani/releases/tag/yolo-vistas62-v1)

Cityscapes ağırlıklarından başlayarak Mapillary Vistas'ta 62 tur eğitilen modeli ve aynı ağırlıklardan sırayla devam eden iki sürümü sakladık. İlk 7 SANPO turunda da dikey kırpmalar var. Son 10 tur dikey ve yatay örnekleri birlikte kullanıyor. Üçüncü sürüm toplam 17 SANPO turu gördü.

## Dikey karşılaştırma

SANPO doğrulamasında aynı 23 oturumdan 1.870 görüntü kullanıldı. Dikey görünüm, 512×288 görüntünün ortasından alınan 216×288 kırpmanın iki yanına dolgu eklenerek üretildi. Yüzdeler piksel düzeyinde. Son sütun gerçek taşıt yolu piksellerinin ne kadarına yanlışlıkla kaldırım dendiğini gösterir.

| Paket | Gerçek kaldırımın yakalanan kısmı ↑ | Kaldırım tahminlerinin isabeti ↑ | Taşıt yolunu kaldırım sanma ↓ |
|---|---:|---:|---:|
| `yolo-vistas62` | %14,03 | %87,86 | %0,06 |
| `yolo-vistas62-sanpo07` | %77,33 | %80,62 | %4,65 |
| `yolo-vistas62-sanpo07-mixed10` | %80,42 | %83,21 | %6,18 |

Saf Mapillary çoğu kaldırımı kaçırıyor. Telefonda ilk karşılaştırma için +7 ile +7+10'u birlikte deneyin. Ek 10 turla kaldırım yakalama 3,09 yüzde puan artarken yol hatası da 1,53 puan arttı. Dikeyde en az %85 kaldırım yakalama ve en fazla %8 yol hatası hedefini birlikte karşılayan sürüm yok. Gerçek telefon görüntülerinde saha doğrulaması yapılmadı.

Sekiz sınıflı SANPO mIoU değeri +7 için dikeyde %42,29 ve yatayda %47,08, +7+10 için %44,95 ve %48,28. Aynı son aşamada 66 tabanı %44,72 ve %48,23 verdi. 62'yi seçerken dikey yol hatasına öncelik verdik (%6,18 ve %6,42). 66'nın dikey kaldırım yakalama oranı biraz daha yüksek (%80,78) ve yatay yol hatası daha düşük (%3,47 ve %4,06). Farklar küçük ve tek doğrulama kümesinden geliyor.

## Paketleri kullanma

- Her ZIP'i ayrı bir dizine açın. Aynı paket içindeki `YOLO.onnx` tam model, `YOLO-1.onnx` ile `YOLO-2.onnx` sırayla çalıştırılan parçalardır. Aşamalar arasında dosya karıştırmayın. Bu yayın uygulamanın model seçimini değiştirmez.
- Mobil giriş RGB float32, NCHW `[1,3,288,512]`. Oranı koruyarak sığdırın, boşlukları 114 ile doldurun, 255'e bölün ve `manifest.json` içindeki `app.mean` ile `app.std` değerlerini kullanarak normalize edin. Çıktı int32 `[1,288,512]`. Sınıf sırası ve ortak kimlikler manifestte bulunur.
- Saf sürümde dokuz sınıfın en yüksek skorlusu seçildikten sonra SANPO kimliklerine dönüştürülür. Kaplamalı patika ve merdiven üretilmez. Bu pakette ayrıca ham RGB [0,1] alan dokuz sınıflı `Vistas-480.onnx` var. Mapillary doğrulamasındaki %46,54 yüzey mIoU farklı sınıflar ve veri üzerinde hesaplandı.
- `model.pt` eğitimde kaydedilen ağırlık sözlüğü ve deney bilgileridir. Doğrudan Ultralytics CLI yüklemesi için hazırlanmadı. [Paketleme aracında](../../tools/package_yolo_vistas.py) `load_net` sırasıyla 0, 1 ve 2 aşamaları için modeli kurar. Saf modelde dokuz sınıflı ham ağa `.net` üzerinden erişilir.
- `reference/` altında 0003 karesinin yatay ve dikey referans maskeleri var. Her paket için dört kare iki yönde kontrol edildi. CPU üzerinde ONNX Runtime ile tam ve parçalı model çıktıları PyTorch ile tüm piksellerde eşleşti. Bu test yalnızca dönüşümü kontrol eder.
- `SHA256SUMS` arşivleri, her paketteki `manifest.json` iç dosyaları doğrulamak için kullanılır. Ultralytics lisansı her arşivde yer alır. Veri kümelerinin görüntüleri dağıtılmıyor.
