# PP-MobileSeg-Tiny · Üç model

Üç model de aynı mimariyi kullanıyor. Telefonda denemek istediğiniz **tek bir ZIP** seçin. Her paket bağımsız çalışır.

| Model | Yolu kaldırım sanma ↓ | Kaldırımı bulma ↑ | İndir |
|---|---:|---:|---|
| **PP Vistas 50** | %0,68 | %14,00 | [ZIP](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pp-vistas-v1/vistas50.zip) |
| **PP Vistas 50 + SANPO 9** | %7,83 | %77,20 | [ZIP](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pp-models-v1/pp-vistas50-sanpo09.zip) |
| **PP Vistas 50 + SANPO 9 + Dikey** | %7,48 | %82,69 | [ZIP](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pp-portrait-v1/pp-vistas50-sanpo09-portrait10.zip) |

**Dikey** sürüm, ikinci satırdaki modelden başlayarak 10 ek tur eğitildi. Her turda karelerin yarısı dikey, yarısı yataydı. Dikey eğitimin etkisini görmek için ikinci ve üçüncü satırı karşılaştırın.

Üç model aynı 1.870 SANPO doğrulama karesinde, dikey kadrajın 192 × 256 Android ızgarasında ölçüldü. PP Vistas 50 yolun çok azını kaldırım sanıyor ancak gerçek kaldırımın %86’sını kaçırıyor. Hiçbiri aynı anda en fazla %8 yol hatası ve en az %85 kaldırım yakalama hedefini karşılamadı. Fiziksel telefon ve saha testleri gerekiyor.

[Ek turların dikey ve yatay sonuçları](dikey-yatay.md) · [Üç ZIP için SHA-256 özetleri](SHA256SUMS)

<a id="android"></a>

## Android kurulumu

1. İndirdiğiniz ZIP’in SHA-256 değerini kontrol edin. Örneğin `Get-FileHash .\pp-vistas50-sanpo09.zip -Algorithm SHA256`.
2. Mevcut dosyaları yedekleyin. ZIP içindeki `PP.onnx` dosyasını ZIP adıyla, örneğin `pp-vistas50-sanpo09.onnx` olarak `app/src/main/assets/models/` altına ekleyin. [Surfaces.kt](../../../core/src/main/kotlin/dev/adim/core/Surfaces.kt) içindeki `Model.PP` dosya adını ve uygulamadaki etiketi seçtiğiniz satıra göre güncelleyin.
3. [Engine.kt](../../../app/src/main/java/dev/adim/lab/model/Engine.kt) CPU ve XNNPACK için tam grafiği kullanır. Bu yolu tek başına denemek için PP ayarında `split=false` seçin. İki aşamalı NNAPI için aynı ZIP’ten `PP-1.onnx` ve `PP-2.onnx` dosyalarını birlikte alın.
4. Paketteki `reference/PP.bin` ve `reference/PP_portrait.bin` dosyalarını `app/src/androidTest/assets/reference/` altında güncelleyin. [PackagedModelsTest](../../../app/src/androidTest/java/dev/adim/lab/PackagedModelsTest.kt) ile cihazda kontrol edin.

<details>
<summary>Giriş biçimi, sınıflar ve paket içeriği</summary>

**Uygulama girişi** tüm paketlerde RGB, float32, NCHW `[1,3,288,512]`. Oranı koruyun, boşluğu RGB 114 ile doldurun. Her kanala `(x/255 − mean) / std` uygulayın. Ortalama `[0.485,0.456,0.406]`, standart sapma `[0.229,0.224,0.225]`. Çıkış int32 `[1,288,512]`. 0–7 sırası diğer, taşıt yolu, kaldırım, bordür, yaya geçidi, kaplamalı patika, arazi, merdiven.

**Saf Vistas paketinde** uygulama grafikleri normalizasyonu içeride dönüştürür ve tahminleri `[0,6,1,3,0,2,4,4,0]` ile SANPO'ya eşler. Rampa ve rögar/ızgara diğer sınıfına geçer. Orijinal dokuz sınıf için ayrı `Vistas-480.onnx` dosyası var. Girdisi `[1,3,480,480]`, çıktısı `[1,480,480]`. Bu dosya mevcut PP yuvasına doğrudan uymaz. Özgün sınıf sırası ve normalizasyon değerleri `manifest.json` içindeki `config` alanındadır.

Her ZIP model ağırlıklarını (`model.pt`), ONNX dosyalarını, test maskelerini, lisansı ve `manifest.json` dosyasını içerir. [Paketleme betiği](../../../tools/package_pp_vistas.py) yerel kayıtlarla çalışır. SANPO 9 için `--sanpo09`, dikey sürüm için `--portrait` kullanın.

</details>

Kaynaklar · [Mapillary Vistas](https://www.mapillary.com/dataset/vistas) · [SANPO-Real ve atıf bilgileri](../../../sanpo_colab/KAYNAK.txt) · [PP-MobileSeg-Tiny uyarlaması](../../../sanpo_colab/pp_tiny.py) · [Apache 2.0](../../../sanpo_colab/PP_LICENSE.txt).
