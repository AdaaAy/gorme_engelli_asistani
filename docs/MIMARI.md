# Adım Lab 0.5 geliştirici rehberi

Bu dalın araştırma sorusu şu. Kamera görüntüsünden kaldırım tahmin edildiğinde, aynı yerde güncel derinlik ve rota bilgisi bu yönü destekliyor mu? Üç girdinin farklı zamanlarda gelmesi ve hatalı kaldırım tahmini temel riskler. Uygulama kontrollü ölçüm içindir. Sessizlik, ok veya renk geçiş izni anlamına gelmez.

## Bir kareyi kodda izle

```mermaid
flowchart TD
    UI["Compose • QuickStart / GuidanceSetup"] --> Lab
    Lab --> Sources["Camera2 veya ARCore"]
    Sources -->|RGB| Engine["Engine • LiteRT / ONNX"]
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
| İlk saha ayarında PP ve Raw Depth kullan | Dört karelik kontrolde PP daha az yolu kaldırım sandı. Örnek çok küçük | Aynı kayıt, aynı etiket ve aynı sıcaklık koşullarında karşılaştır |
| GPS ile yerel algıyı ayrı tut | Rota, önündeki engeli göstermez | Takip kaybı, sapma ve güncel olmayan konumu [rota testleriyle](../core/src/test/kotlin/dev/adim/core/NavigationTest.kt) incele |
| SANPO ağırlıklarını ayrı tut | Giriş, normalizasyon ve sınıf sırası değişiyor | Aşağıdaki eşdeğerlik ve hata incelemesini tamamla |
| Rapor ile ham kaydı ayır | Görüntü ve pozlar kişisel bilgi taşıyabilir | [Reports](../app/src/main/java/dev/adim/lab/data/Reports.kt) ve [review.py](../tools/review.py) alanlarını birlikte kontrol et |

## SANPO modelini bağlamak için önerilen sıra

- Mevcut `Model.PID` hazır Cityscapes modeline bağlı. 1024 kare girişte yol ve kaldırım kimlikleri 0 ve 1. SANPO 512 × 288 girişinde 0 diğer, 1 taşıt yolu, 2 kaldırım. Dosyanın üzerine yeni ağırlığı kopyalamak etiketleri bozar.
- Yeni model kimliği ekle. Kaynak turu, ağırlık özetini, dönüşüm komutunu, giriş düzenini, RGB normalizasyonunu, kenar dolgularını ve çıkış boyutunu kaydet. [Eğitim kodundaki](../sanpo_colab/v2_model.py) yeniden boyutlandırmayı referans al. Bordür ve geçidi kaldırıma birleştirme.
- Aynı referans görüntüsünde PyTorch, dönüştürülmüş model ve Android maskelerini karşılaştır. [PackagedModelsTest](../app/src/androidTest/java/dev/adim/lab/PackagedModelsTest.kt) içine yeni bir örnek ekle. Piksel eşleşmesi yalnızca dönüşümü sınar. Doğruluğu insan etiketleriyle ölç.
- Önce kayıt üzerinde gölge değerlendirme yap. Yeni model kullanıcıya yön vermesin. Yol → kaldırım, alt orta hata, kaldırım kesinliği, gecikme ve termal davranışı mevcut sürümle raporla. Eşik değişikliklerini ayrı bir katkıda incele.

## İlk katkı

```powershell
git clone --single-branch --branch deney/adim-lab-05-pidnet-sanpo https://github.com/AdaaAy/gorme_engelli_asistani.git adim-lab
Set-Location adim-lab
git switch -c katki/yol-hatasi
.\gradlew.bat :core:test
```

JDK 21 ve SDK 36 kullan. Model gerektiren testler için [kurulum adımlarını](../README.md#yeniden-üretme) tamamla. İlk küçük görev olarak gerçek yol piksellerinin bir kısmının kaldırım tahmin edildiği yapay bir maske oluştur. `tools/test_review.py` içinde tam kare ve alt orta bölge paydalarını ayrı doğrula. Yol bulunmayan karede sonucun eksik kaldığını da sına.

Katkı isteğinde hedef dalı **deney/adim-lab-05-pidnet-sanpo** seç. Değişen davranışı, denediğin senaryoyu, önceki ve yeni ölçümü, çalıştırmadığın testleri yaz. Bir model değişikliğinde veri bölümü ve tur kimliğini ekle. Kişisel kayıtları, yerel SDK yollarını ve anahtarları ekleme.
