# PIDNet-S · Vistas 57, SANPO +5 ve dikey +7

[Üç paketin GitHub yayını](https://github.com/AdaaAy/gorme_engelli_asistani/releases/tag/pidnet-vistas57-v1) · [SHA256SUMS](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pidnet-vistas57-v1/SHA256SUMS)

Her satır tek başına kullanılabilen bir modeldir. Vistas eğitiminin 57. turundan başlayıp SANPO V2 koşusunun 5. turunu seçtik. Son pakette bu kayıttan devam eden 7 tur daha var. Böylece son model toplam 12 SANPO turu gördü.

## Dikey karşılaştırma

| Paket (ZIP) | Yolu kaldırım sanma ↓ | Kaldırım kesinliği ↑ | Kaldırım yakalama ↑ | mIoU ↑ |
|---|---:|---:|---:|---:|
| [Ana eğitim · Vistas 57](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pidnet-vistas57-v1/pidnet-vistas57.zip) | %1,28 | %81,59 | %30,79 | %20,64 |
| [Vistas 57 + SANPO 5 (V2)](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pidnet-vistas57-v1/pidnet-vistas57-sanpo05.zip) | %3,94 | %89,43 | %90,23 | %51,86 |
| [Vistas 57 + SANPO 5 + dikey 7](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pidnet-vistas57-v1/pidnet-vistas57-sanpo05-portrait07.zip) | %6,87 | %90,41 | %90,73 | %52,79 |

**İlk telefon denemesi için 57 + 5'i öneriyoruz.** Ana model gerçek kaldırım piksellerinin yaklaşık üçte ikisini kaçırıyor. +5 ile kaldırım yakalama %90'ı aşıyor. Son 7 tur mIoU'yu 0,93 yüzde puan artırıyor ancak gerçek taşıt yolu piksellerine kaldırım deme oranını da 2,93 puan artırıyor. Dikey ince ayar bu hatayı azaltma hedefini karşılamadı.

- Üç satır da aynı SANPO doğrulama kümesine dayanıyor (23 oturum, 1.870 kare). 512×288 görüntünün ortasındaki 216×288 alanı tutup iki yanı 114 ile doldurduk. Ölçüme yalnızca kırpmadaki geçerli pikseller girdi. mIoU sekiz sınıfın ortalamasıdır.
- İlk SANPO aşamasında dikey kırpma olasılığı %50, ek 7 turda %80. Son aşamada kırpma merkezi yatayda 32 piksele kadar kaydırılabiliyor. Doğrulama kırpması hep merkezde.
- Bunlar simüle edilmiş dikey görüntülerdeki sonuçlardır. Telefonda saha doğrulaması yapılmadı. SANPO resmî test bölümü kullanılmadı. Bu yayın uygulamadaki modeli değiştirmez.

## Paketleri kullanma

1. İlgili ZIP'i açın. Her paketteki `PID.onnx` tek başına çalışır. Görüntüyü en boy oranını koruyarak 512×288 alana sığdırın. Boşlukları 114 ile doldurun. RGB değerlerini 255'e bölüp her kanaldan `manifest.json` içindeki `app.mean` değerini çıkarın ve `app.std` değerine bölün.
2. `rgb` girişi float32 NCHW `[1,3,288,512]`, `labels` çıktısı int32 `[1,288,512]`. Dolgu alanını çıkartın. SANPO sınıf sırası `app.classes`, ortak kimlikler `app.to_common` alanında.
3. Ana modelde dokuz Vistas sınıfından en yüksek skorlu sınıf seçildikten sonra SANPO kimliğine dönüştürülür. Bu model kaplamalı patika ve merdiven üretemez. Ana paketteki `Vistas-480.onnx` aynı normalizasyonla `[1,3,480,480]` alır ve özgün dokuz sınıfa ait `[1,480,480]` maskesi üretir.
4. `model.pt` her aşamanın özgün PyTorch kaydıdır. [Paketleme aracındaki](../../tools/package_pidnet_vistas.py) `load_net(ck, stage)` için aşama sırasıyla 0, 1 veya 2'dir. `manifest.json` içindeki `metrics` her kaydın kendi eğitim sürecine aittir. Yukarıdaki karşılaştırmayı `validation.portrait` alanında bulabilirsiniz.

## Doğrulama

Arşivin SHA-256 değerini `SHA256SUMS` ile karşılaştırın. İç dosyaların özetleri, PIDNet lisansı ve 0003 karesinin iki referans maskesi her pakette bulunur. Dört referans karenin yatay ve dikey sürümlerinde ONNX Runtime (CPU) ile PyTorch sonuçları tüm piksellerde eşleşti. Bu kontrol model dönüşümünü sınar. Veri kümesi görüntüleri paketlere dahil edilmedi.
