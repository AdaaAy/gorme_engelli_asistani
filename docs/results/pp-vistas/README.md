# PP-MobileSeg-Tiny · Vistas 50 ve SANPO ince ayarı

## Telefonda denemek için tek paket

**[PP Dikey +10 paketini indir](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pp-portrait-v1/pp-vistas50-sanpo09-portrait10.zip)** · [Ölçümler ve dosya özeti](dikey-yatay.md) · [Android kurulumu](#android)

Vistas 50 + SANPO 9 üzerinden 10 ek tur eğitilen bu paket tek başına yeterli. Önceki sürümlerin kurulması gerekmiyor. Dikey simülasyonda yol hatası %7,47, kaldırım yakalama %82,69 oldu. Yakalama hedefi %85. Bu paket cihazda denemek için hazırlandı. Uygulamanın varsayılan modeli değişmedi.

Karşılaştırma için telefondaki mevcut PP ile başlayın. İkinci bir deney paketi gerekiyorsa yatay SANPO mIoU karşılaştırması için SANPO 12’yi kullanın.

<details>
<summary>Önceki beş paket ve karşılaştırma sonuçları</summary>

**25 Aralık 2026 · [Beş ayrı model paketi](https://github.com/AdaaAy/gorme_engelli_asistani/releases/tag/pp-vistas-v1)**
Her satırdaki ZIP tek başına kullanılabilir. Bu deney uygulamanın varsayılan modelini değiştirmez. Karşılaştırma için aynı telefon ve aynı kayıtları kullanın.

| Paket | Vistas 5 mIoU ↑ | SANPO 8 mIoU ↑ | SANPO yol hatası ↓ | Dikey yol hatası ↓ | Dikey kaldırım yakalama ↑ |
|---|---:|---:|---:|---:|---:|
| Uygulamadaki PP · SANPO 3 | %27,09 | %49,73 | %10,59 | %17,98 | %83,26 |
| [Vistas 50](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pp-vistas-v1/vistas50.zip) | **%58,76** | %25,40¹ | %1,66 | %0,68 | %14,00 |
| [Vistas 50 + SANPO 4](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pp-vistas-v1/vistas50-sanpo04.zip) | %50,10 | %48,81 | %3,05 | %2,60 | %60,63 |
| [Vistas 50 + SANPO 7](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pp-vistas-v1/vistas50-sanpo07.zip) | %44,12 | %50,46 | %3,71 | %5,89 | %73,75 |
| [Vistas 50 + SANPO 10](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pp-vistas-v1/vistas50-sanpo10.zip) | %40,72 | %51,00 | %5,33 | %8,23 | %76,95 |
| [Vistas 50 + SANPO 12](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pp-vistas-v1/vistas50-sanpo12.zip) | %42,95 | **%51,35** | %4,88 | %6,75 | %74,80 |

**Yol hatası** taşıt yolu piksellerinin kaldırım sanılan oranıdır. **Yakalama** gerçek kaldırım piksellerinin bulunan oranıdır. Saf Vistas dikey görüntülerde kaldırımın %86'sını kaçırıyor. Düşük yol hatasını tek başına model seçmek için kullanmayın.

¹ Saf Vistas'ın dokuz çıktısı SANPO etiketlerine çevrildi. Kaplamalı patika ve merdiven için ayrı çıkışı yok. Bu iki sınıfta IoU sıfır. Vistas ve SANPO sütunları farklı görüntü ve etiket kümelerini ölçüyor.

## Seçim ve sınırlar

- **Vistas 50** orijinal Vistas doğrulamasında arka plan dışındaki sekiz sınıfta %45,57 mIoU verdi. Tablodaki Vistas 5 ölçümü, 2.000 görüntüde iki mimari düzeninin ortak yüzeylerini kapsıyor. Yol, kaldırım, bordür, yaya geçidi ve arazi puanları ortalandı. İki geçit türü birleştirildi. Diğer sınıflar arka plana eşlendi. Girdi 480 × 480 merkez kırpması.
- **SANPO 7**, en iyi SANPO mIoU değerinin bir yüzde puanı içindeki turlar arasında en düşük yol hatasını verdi. **SANPO 12** en yüksek SANPO mIoU değerine ulaştı. İlk dört turun ardından optimizasyon durumu korunarak sekiz tur daha çalışıldı. Üç tur sabır sınırı dolmadı.
- **SANPO 10**, dikey sonuçları kaydedilen 4–12. turlar içinde en yüksek dikey mIoU değerini verdi (%40,53). Bu ölçüm, SANPO doğrulamasındaki 1.870 karenin ortasından alınan 216 × 288 görüntünün 512 × 288 girişe yerleştirilip 192 × 256 etiket ızgarasına aktarılmasıyla yapıldı. Fiziksel telefon ölçümü yapılmadı.
- **419 stres karesi** tur seçiminden sonra kullanıldı. 7. ve 12. turlarda yol hataları sırasıyla %11,65 ve %11,50, kaldırım kesinlikleri %1,90 ve %2,17. Kaldırım etiketi dört oturumun yalnız birinde bulunuyor. Bu sonuçlar tek başına güvenli yönlendirmeyi doğrulamaz.

</details>

<a id="android"></a>

## Android'e alma

1. Tek bir ZIP indirin. Dosyayı açmadan önce SHA-256 değerini [Dikey +10 özeti](dikey-yatay.md) veya [eski paketlerin özetleri](SHA256SUMS) ile karşılaştırın. PowerShell için örnek komut `Get-FileHash .\pp-vistas50-sanpo09-portrait10.zip -Algorithm SHA256`.
2. Adım Lab'daki `Model.PP` için seçilen paketin `PP.onnx` dosyasını `app/src/main/assets/models/` altına **benzersiz bir adla** koyun. Örneğin `pp-vistas50-sanpo09-portrait10.onnx`. [Surfaces.kt](../../../core/src/main/kotlin/dev/adim/core/Surfaces.kt) içindeki PP dosya adını, turu ve arayüzdeki eğitim etiketini güncelleyin. Eski PP dosyalarını önce yedekleyin. `main` dalındaki canlı model ayarı ayrı bir karardır.
3. [Engine.kt](../../../app/src/main/java/dev/adim/lab/model/Engine.kt) CPU ve XNNPACK için tam grafiği, iki aşamalı NNAPI yolu için `PP-1.onnx` ve `PP-2.onnx` dosyalarını kullanır. İki parçayı da aynı paketten alın. Yalnızca tam grafiği deniyorsanız PP için `split=false` seçin. Farklı turların parçalarını karıştırmayın.
4. Paketle gelen `reference/PP.bin` ve `reference/PP_portrait.bin` dosyaları, projenin mevcut SANPO 0003 yatay ve dikey test görüntülerine aittir. İlgili modeli değiştirirken bunları da `app/src/androidTest/assets/reference/` altında güncelleyin. [PackagedModelsTest](../../../app/src/androidTest/java/dev/adim/lab/PackagedModelsTest.kt) ile cihazda kontrol edin. Ham kareler ve APK pakette bulunmuyor.

**Uygulama girişi** tüm paketlerde RGB, float32, NCHW `[1,3,288,512]`. Oranı koruyun, boşluğu RGB 114 ile doldurun. Her kanala `(x/255 − mean) / std` uygulayın. Ortalama `[0.485,0.456,0.406]`, standart sapma `[0.229,0.224,0.225]`. Çıkış int32 `[1,288,512]`. 0–7 sırası diğer, taşıt yolu, kaldırım, bordür, yaya geçidi, kaplamalı patika, arazi, merdiven.

**Saf Vistas paketinde** uygulama grafikleri normalizasyonu içeride dönüştürür ve tahminleri `[0,6,1,3,0,2,4,4,0]` ile SANPO'ya eşler. Rampa ve rögar/ızgara diğer sınıfına geçer. Orijinal dokuz sınıf için ayrı `Vistas-480.onnx` dosyası var. Girdisi `[1,3,480,480]`, çıktısı `[1,480,480]`. Bu dosya mevcut PP yuvasına doğrudan uymaz. Özgün sınıf sırası ve normalizasyon değerleri `manifest.json` içindeki `config` alanındadır.

## Ölçümler ve doğrulama

CSV oranları 0–1 aralığındadır. [Vistas 1–50](vistas-50.csv) · [SANPO 1–12](sanpo-12.csv) · [Dikey ve Vistas 4–12](dikey-vistas.csv) · [Stres 7 ve 12](stres-7-12.csv) · [Ortak beş sınıfta referanslar](referans.csv) · [ONNX kontrolü](onnx.csv).

`referans.csv` içinde `app` mevcut PP'yi, `vistas` ve `vistas50` saf ağırlıkları, `transfer` ve `transfer_4` dördüncü ince ayar turunu gösterir. `vistas480` dikey örneklerin kare girişle ek ölçümüdür. Tablodaki dikey sonuçlar uygulama boyutuna aittir.

Her ZIP bir PyTorch kaydı (`model.pt`), ONNX grafikleri, test maskeleri, SHA-256 özetleri ve eğitim ayarlarını içerir. [Paketleme betiği](../../../tools/package_pp_vistas.py) yerel eğitim kayıtları ve dört referans görüntüyle proje kökünden çalışır. Yalnızca yeni paketi üretmek için `python tools/package_pp_vistas.py --portrait` komutunu kullanın. Yatay ve dikey sekiz örnekte PyTorch ile ONNX Runtime CPU arasındaki en düşük piksel uyumu %99,998'in üzerinde. Bu değer dönüşüm tutarlılığını ölçer.

Kaynaklar · [Mapillary Vistas](https://www.mapillary.com/dataset/vistas) · [SANPO-Real ve atıf bilgileri](../../../sanpo_colab/KAYNAK.txt) · [PP-MobileSeg-Tiny uyarlaması](../../../sanpo_colab/pp_tiny.py) · [Apache 2.0](../../../sanpo_colab/PP_LICENSE.txt).
