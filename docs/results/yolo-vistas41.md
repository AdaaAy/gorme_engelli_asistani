# YOLO26n-sem · Vistas 41, SANPO +3 ve dikey +7

[Üç paketin GitHub yayını](https://github.com/AdaaAy/gorme_engelli_asistani/releases/tag/yolo-vistas41-v1) · [SHA256SUMS](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/yolo-vistas41-v1/SHA256SUMS)

Her satır tek başına kullanılabilen bir modeldir. Ana eğitim için Mapillary Vistas'ın 41. turunu, SANPO için bu ağırlıklarla başlayan V2 koşusunun 3. turunu seçtik. Son paket bu kayıttan 7 tur daha devam etti ve toplam 10 SANPO turu gördü.

## Dikey karşılaştırma

| Paket (ZIP) | Yolu kaldırım sanma ↓ | Kaldırım kesinliği ↑ | Kaldırım yakalama ↑ | mIoU ↑ |
|---|---:|---:|---:|---:|
| [Ana eğitim · Vistas 41](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/yolo-vistas41-v1/yolo-vistas41.zip) | %4,97 | %82,07 | %36,02 | %21,99 |
| [Vistas 41 + SANPO 3 (V2)](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/yolo-vistas41-v1/yolo-vistas41-sanpo03.zip) | %6,60 | %85,78 | %83,01 | %46,53 |
| [Vistas 41 + SANPO 3 + dikey 7](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/yolo-vistas41-v1/yolo-vistas41-sanpo03-portrait07.zip) | %7,98 | %84,57 | %85,10 | %47,38 |

**İlk telefon denemesi için 41 + 3'ü öneriyoruz.** Dikey +7 kaldırım yakalamayı 2,09 yüzde puan ve mIoU'yu 0,85 puan artırdı. Ancak gerçek taşıt yolu piksellerine kaldırım deme oranı da 1,38 puan arttı. Dikey ince ayar yol hatasını azaltma hedefini karşılamadı.

- Üç model aynı 23 oturumdan 1.870 SANPO doğrulama karesinde ölçüldü. 512×288 görüntünün ortasındaki 216×288 alan korunup iki yanına 114 değerinde dolgu eklendi. Yalnızca kırpmadaki geçerli pikseller sayıldı. mIoU sekiz sınıfın ortalamasıdır.
- İlk üç SANPO turunda dikey kırpma olasılığı %50, ek yedi turda %80. Son aşamada kırpma merkezi yatayda 32 piksele kadar kaydırılabiliyor. Doğrulamada merkez sabit kaldı.
- Bunlar simüle edilmiş dikey görüntülerdeki sonuçlardır. Telefonda saha doğrulaması yapılmadı. SANPO resmî test bölümü kullanılmadı. Bu yayın uygulamadaki modeli değiştirmez.

## Paketleri kullanma

1. İlgili ZIP'i açın. Tam model için `YOLO.onnx` dosyasını kullanın. Parçalı çalıştırma için aynı paketten `YOLO-1.onnx` çıktısını `YOLO-2.onnx` girdisine verin.
2. Görüntüyü oranını koruyarak 512×288 alana sığdırın. Boşlukları 114 ile doldurun. RGB değerlerini 255'e bölün, her kanaldan `manifest.json` içindeki `app.mean` değerini çıkarıp `app.std` değerine bölün. `rgb` girişi float32 NCHW `[1,3,288,512]`, `labels` çıktısı int32 `[1,288,512]`. Çıktıdan dolguyu çıkarın. Sınıflar `app.classes`, ortak kimlikler `app.to_common` alanındadır.
3. Ana model dokuz Vistas sınıfından en yüksek skorluyu seçtikten sonra SANPO kimliğine dönüştürür. Bu model kaplamalı patika ve merdiven üretemez. Ana paketteki ek `Vistas-480.onnx` yalnızca [0,1] aralığındaki RGB değerlerini alır. Girdisi `[1,3,480,480]`, çıktısı dokuz sınıflı `[1,480,480]` maskesidir.
4. `model.pt` özgün PyTorch kaydıdır. [Paketleme aracındaki](../../tools/package_yolo_vistas.py) `load_net(ck, stage)` için aşama sırasıyla 0, 1 veya 2'dir. Ana modelin dokuz sınıflı ağına `.net` üzerinden erişilir. Ortak doğrulama sonuçları `manifest.json` içindeki `validation.portrait` alanındadır.

## Doğrulama

ZIP dosyalarının SHA-256 değerlerini `SHA256SUMS` ile karşılaştırın. Her pakette iç dosyaların özetleri, Ultralytics lisansı ve 0003 karesinin iki referans maskesi bulunur. Veri kümesi görüntüleri dağıtılmıyor.

Dört referans karenin yatay ve dikey sürümlerinde tam ve parçalı ONNX çıktıları CPU üzerinde PyTorch ile karşılaştırıldı. 41 + 3'te tüm pikseller eşleşti. 41 ve 41 + 3 + 7 için sekiz denemeden birinde 147.456 pikselden biri farklıydı. Ek Vistas modelinde tüm pikseller eşleşti. Bu kontrol model dönüşümünü sınar.
