# Adım Lab 0.9 geliştirici rehberi

Güncel prototip [ADR 0012](adr/0012-semantik-derinlik-yaya-prototipi.md)
ve [ADR 0014](adr/0014-canli-zemin-modeli-pp-vistas.md)
ile tek canlı PP Vistas modelini kullanır. Mevcut geometrik değerlendirme
sonucu `PrototypeSafety` kapısından geçer; kaçınma yönü ve metre anonsu kapalıdır.
GPS 500 ms zamanlayıcıdan bağımsız ilerler; kritik ses rota konuşmasını keser.
Aşağıdaki koridor/yön hesapları araştırma mantığıdır, kullanıcıya geçiş izni vermez.

Bu dalın araştırma sorusu şu. Kamera görüntüsünden kaldırım tahmin edildiğinde, aynı yerde güncel derinlik ve rota bilgisi bu yönü destekliyor mu? Üç girdinin farklı zamanlarda gelmesi ve hatalı kaldırım tahmini temel riskler. Uygulama kontrollü ölçüm içindir. Sessizlik, ok veya renk geçiş izni anlamına gelmez.

## Ekranlar ve tercihler

[Home](../app/src/main/java/dev/adim/lab/Home.kt) ekranında model seçilir. [Preferences](../app/src/main/java/dev/adim/lab/Preferences.kt) model, omuz genişliği, konuşma ve titreşim ayarlarını cihazda saklar. Kalibrasyon mevcut ses profilini kullanır. GPS rotası ve hızlandırma tercihleri oturumlar arasında aktarılmaz. Bir cihazın ARCore hizmetini yüklemiş olması Raw Depth desteğini garanti etmez. İlk kontrol kamerayı açmaz. Kesin kontrol derinlik oturumunun içindedir.

## Bir kareyi kodda izle

```mermaid
flowchart TD
    UI["Compose • QuickStart / GuidanceSetup"] --> Lab
    Lab --> Sources["Camera2 veya ARCore"]
    Sources -->|RGB| Engine["Engine • ONNX Runtime"]
    Engine -->|maske ve poz| Obs["Observation"]
    Sources -->|3B noktalar ve poz| Obs
    Sources -->|deneysel RGB| Mono["MonoDepth"]
    Mono --> Obs
    GPS["Gps • rota ve hizalama"] --> Obs
    Obs --> Nav["core • Navigator"]
    Nav --> Scene["Scene • risk, yön, rota"]
    Scene --> Signals["Signals • ses ve titreşim"]
    Scene --> Log["SessionLog • ölçümler"]
    Scene --> View["ScenePanel"]
    Log --> Export["Reports • ZIP → review.py"]
```

1. [MainActivity](../app/src/main/java/dev/adim/lab/MainActivity.kt) ve [QuickStart](../app/src/main/java/dev/adim/lab/QuickStart.kt) ile başla. [Lab](../app/src/main/java/dev/adim/lab/Lab.kt) oturumu, işçileri ve kapanışı yönetir. `frame` canlı yolu, `replay` aynı kayıtla model kıyasını gösterir. Tekrar oynatma sürelerine kamera gecikmesini ekleme.
2. [Sources](../app/src/main/java/dev/adim/lab/capture/Sources.kt) görüntüyü ve varsa AR verisini sağlar. [Engine](../app/src/main/java/dev/adim/lab/model/Engine.kt) çıkarımı yapar. [Surfaces](../core/src/main/kotlin/dev/adim/core/Surfaces.kt) model etiketlerini ortak anlama taşır. İşçi doluyken kare atlamak gecikmenin kuyrukta birikmesini önler. Termal durum ve ortalama süre örnekleme aralığını etkiler.
3. `Lab.frame` içinde maskenin karar için kullanılabilmesi lens, görüntü kalitesi ve en çok 300 ms yaş koşullarına bağlı. Sensör saati yoksa uygulamaya varıştan itibaren ölçülür. Bu nedenle ekranda maske görmek, kararda kullanıldığını kanıtlamaz.
4. [Observation.evaluate](../app/src/main/java/dev/adim/lab/Observation.kt) izleme açıkken nokta bulutunu, son semantik bilgiyi ve varsa GPS ipucunu [Navigator](../core/src/main/kotlin/dev/adim/core/Navigator.kt) ile işler. [Fusion](../core/src/main/kotlin/dev/adim/core/Fusion.kt), [LocalMap](../core/src/main/kotlin/dev/adim/core/LocalMap.kt) ve [Guidance](../core/src/main/kotlin/dev/adim/core/Guidance.kt) eşleme, çevre ve yön mantığını ayırır. Derinlik sonucu 350 ms sınırını aşarsa ya da zaman damgası gelecekteyse durum sıfırlanır, `STALE` yayımlanır ve `late_depth` kaydedilir.
5. `Observation.publish` sahneyi ekrana, [Signals](../app/src/main/java/dev/adim/lab/feedback/Signals.kt) bileşenine ve günlüklere iletir. Tek kamera deneyinde yön ve geçiş önerisi bastırılır. Standart saha uyarısında ses tehlikenin tarafını anlatır. Yön deneyinde çift ton önerilen doğrultuyu anlatır. [Deney protokolü](YON-05.md) bu ayrımın nasıl sınanacağını açıklar.

## Kararlar ve sınama yolları

| Karar | Gerekçe | Değişiklikten önce kontrol |
|---|---|---|
| Android bağımlılıklarını `app` içinde tut | Kamera olmadan aynı geometriyi tekrarlayabilmek | `core` testine sabit girdi ve beklenen karar ekle |
| İlk saha ayarında PP ve Raw Depth kullan | Mevcut deney akışını koru. PID 5 doğrulamada daha az yol hatası yaptı | Aynı kayıt, aynı etiket ve aynı sıcaklık koşullarında karşılaştır |
| GPS ile yerel algıyı ayrı tut | Rota, önündeki engeli göstermez | Takip kaybı, sapma ve güncel olmayan konumu [rota testleriyle](../core/src/test/kotlin/dev/adim/core/NavigationTest.kt) incele |
| Model özetini ve etiket sırasını denetle | Giriş, normalizasyon ve sınıf sırası değişiyor | Aşağıdaki eşdeğerlik ve hata incelemesini tamamla |
| Rapor ile ham kaydı ayır | Görüntü ve pozlar kişisel bilgi taşıyabilir | [Reports](../app/src/main/java/dev/adim/lab/data/Reports.kt) ve [review.py](../tools/review.py) alanlarını birlikte kontrol et |

## SANPO modelleri

Android 0.9 varsayılan olarak [eğitimdeki](../sanpo_colab/v2_model.py) 512 × 288 RGB düzenini kullanır. İzinli eğitim klasörlerindeki dört dosyayı aşağıdaki yerel isimlere eşleyin. Ham dosyaları, erişim belirteçlerini veya dışa aktarılan modelleri Git’e eklemeyin.

| Kimlik | SANPO_sonuclar altındaki eğitim dosyası | Yerel dosya | Android |
|---|---|---|---|
| PID | ana_v21/balanced_b8_ilk/epoch_05.pt | .tools/sanpo_mobile/pid05.pt | pidnet-sanpo-e05.onnx |
| PP | pp_tiny_v1/ana_b8_ilk/epoch_03.pt | .tools/sanpo_mobile/pp03.pt | pp-sanpo-e03.onnx, PP-1.onnx ve PP-2.onnx |
| YOLO | `yolo-vistas62-v1` sürümü, yolo-vistas62-sanpo07-mixed10.zip | Dönüştürme gerekmez | YOLO.onnx → yolo-vistas62-sanpo07-mixed10.onnx, YOLO-1.onnx ve YOLO-2.onnx |
| SWIFT | hizli_v1/SwiftNet-R18/epoch_10.pt | .tools/sanpo_mobile/swift10.pt | swift-sanpo-e10.onnx |
| PPV | `pp-models-v1` sürümü, pp-vistas50-sanpo09-portrait10.zip | Dönüştürme gerekmez | PP.onnx → pp-vistas50-sanpo09-portrait10.onnx, PP-1.onnx → PPV-1.onnx, PP-2.onnx → PPV-2.onnx |

PPV, 0.9.14 ile canlı uyarı yolunun modelidir, ağırlığı 0.9.20 ile yenilendi; YOLO karşılaştırma ekranlarında kalır. Üç dosya zipten çıkarılıp yeni adlarıyla `app/src/main/assets/models` klasörüne konur. Zipteki PP-1 ve PP-2 eski PP dosyalarının üzerine yazılmamalıdır. Derleme özetleri denetler. Vistas ağırlığının kullanım koşulları henüz netleşmediği için bu APK dağıtılmaz.

[Dönüştürücü](../tools/export_sanpo.py) dosya özetini, turu, veri listesi özetini, sınıfları, normalizasyonu ve ağ katmanlarını denetler. Kayıtlar weights_only ile açılır. PIDNet-S, 32 başlangıç kanalı ve kapalı yardımcı başlıkla çalışır. PP-MobileSeg-Tiny aynı eğitim modülünden oluşturulur. PyTorch 2.8 CPU ile opset 17’ye aktarılır. Çıktı büyütülürken önce her sınıf skoru çift doğrusal enterpolasyonla 288 × 512 çözünürlüğe getirilir, sonra sınıf seçilir. Tek parça ve iki aşamalı PP ve YOLO aynı örneklerde kontrol edilir. Gradle dokuz segmentasyon grafiğinin SHA-256 özetini doğrular.

Girdi NCHW, 1 × 3 × 288 × 512, float32. Piksel önce 255’e bölünür, ardından ortalama (0,485 / 0,456 / 0,406) ve standart sapma (0,229 / 0,224 / 0,225) kullanılır. Görüntü en-boy oranını korur. Dolgu RGB (114, 114, 114). 3:4 portre görüntüde 216 × 288 piksel içerik ve her yanda 148 piksel dolgu bulunur. Bu, uzaktaki küçük nesnelerde ayrıntı kaybına yol açabilir. Çıkış INT32, 1 × 288 × 512. Dolgu çıkarılır ve maske uzun kenarı 256 piksele getirilir. [Eğitim modülü](../sanpo_colab/sem_models.py) YOLO için normalizasyonu grafiğin içinde geri alır. SwiftNet, normalize edilmiş tensöre üstten ve alttan 48 sıfır satırı ekler ve skor haritasının üst ve altından 12 satır çıkarır. Ölçekler arasında ortak ağırlıkları korumak için SwiftNet aktarımında sabit katlama kapalıdır.

Mimarileri kurmak için kullanılan başlangıç ağırlıkları ve SwiftNet kaynakları `.tools/swift` dizininde SHA-256 ile denetlenir. Dosyalar yoksa eğitim modülü özgün kaynaklardan almaya çalışır. İndirme yapılamazsa aynı dosyaları buraya yerleştirin. Dört eğitim kaydı için parametre adları ve boyutları birebir kontrol edilir.

| Eğitim etiketi | Ortak kimlik | Anlam |
|---|---:|---|
| 0 | 0 | Diğer |
| 1 | 1 | Taşıt yolu |
| 2 | 2 | Kaldırım |
| 3 | 5 | Bordür |
| 4 | 11 | Yaya geçidi, alt tür yok |
| 5 | 10 | Kaplamalı patika |
| 6 | 7 | Arazi |
| 7 | 9 | Merdiven |

Yalnızca 2 olumlu kaldırım kanıtıdır. Yaya geçidi ve merdiven tahminleri engel ve zemin denetimine eklenir. Özel sınıfların eksikliği geçiş onayı sağlamaz. [Karar kodu](../core/src/main/kotlin/dev/adim/core/Navigator.kt) ile [eşleme](../core/src/main/kotlin/dev/adim/core/Surfaces.kt) birlikte sınanır.

Kayıtlardaki kimlikler PID, PP, YOLO, SWIFT ve PPV (0.9.13). PPV ve YOLO kimlikleri 0.9.20 ile yeni ağırlıkları gösterir; eski kayıtlar models.json özetiyle ayrılır. Yeni oturumlarda çalışma motoru SANPO turunu, models.json dosyası ağırlık özetini taşır. Şema 5 tekrarlarında meta.json, beklenen modelleri ve yalnız kamerayla kayıt bilgisini içerir. surfaces.csv her satırda modeli kaydeder. [İnceleme aracı](../tools/review.py) eski üçlü karşılaştırmaları ve WALK8 kayıtlarını da okur. Sekiz sınıftaki uyuşmazlık ile üç sınıflı etiket değerlendirmesi ayrı raporlanır.

[0.9 deneyleri](ADIM-09.md) ayrı bir SwiftNet giriş boyutu ve işlem motoru seçimi ekler. [swift_mobile.py](../tools/swift_mobile.py) aynı E10 ağırlıklarından 256 × 256 grafiğini üretir. Ağın üç ölçeği de korunur. Girdi 128’in katı olduğu için ek satır dolgusu gerekmez. Deney açıldığında maske özgün en boy oranına dönüştürülür ve kullanılan dosyanın özeti kaydedilir. Dört model tekrarında bu deney devre dışıdır.

[Diagnostics](../core/src/main/kotlin/dev/adim/core/Diagnostics.kt) zamanlama, filtre ve eşzamanlı kapsama istatistiklerini tutar. İşlenmiş derinlikten bir nokta bulutu oluşturulmaz. Karar zincirine sadece mevcut filtrelerden geçen ham veriler gider. Varsayılan Raw Depth ve ayrıca seçilen tek kamera deneyinin yolları ayrıdır. ZIP ve USB raporları sürüm 6 ile diagnostics.csv ve bench.csv tablolarını destekler.

İsteğe bağlı NNAPI hızlandırmasında PIDNet ve SwiftNet tek aşamalı, PP ve YOLO iki aşamalı NNAPI dener. Başlatma ya da tahmin hatasında CPU yoluna dönülür. LiteRT tabanlı eski PIDNet bu sürümde paketlenmez. Hazır modellerin ve 0.5 ölçümlerinin belgeleri tarihsel referanstır. [Yeniden üretme](../README.md#yeniden-üretme).

## İlk katkı

```powershell
git clone --single-branch --branch deney/adim-lab-05-pidnet-sanpo https://github.com/AdaaAy/gorme_engelli_asistani.git adim-lab
Set-Location adim-lab
git switch -c katki/yol-hatasi
.\gradlew.bat :core:test
```

JDK 21 ve SDK 36 kullan. Model gerektiren testler için [kurulum adımlarını](../README.md#yeniden-üretme) tamamla. İlk küçük görev olarak gerçek yol piksellerinin bir kısmının kaldırım tahmin edildiği yapay bir maske oluştur. `tools/test_review.py` içinde tam kare ve alt orta bölge paydalarını ayrı doğrula. Yol bulunmayan karede sonucun eksik kaldığını da sına.

Katkı isteğinde hedef dalı **deney/adim-lab-05-pidnet-sanpo** seç. Değişen davranışı, denediğin senaryoyu, önceki ve yeni ölçümü, çalıştırmadığın testleri yaz. Bir model değişikliğinde veri bölümü ve tur kimliğini ekle. Kişisel kayıtları, yerel SDK yollarını ve anahtarları ekleme.
