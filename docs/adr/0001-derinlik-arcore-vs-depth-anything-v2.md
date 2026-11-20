# ADR 0001: Derinlik tahmini — ARCore Depth vs Depth Anything V2

- **Durum:** Önerildi (benchmark sonrası "Kabul edildi"ye çevrilecek)
- ARCore'un ayrı kalibrasyon ekranıyla sınırlandırılması [ADR 0007](0007-arcore-ortak-kamera-ve-mesafe.md) ile genişletildi.
- **Tarih:** 2026-10-27
- **Karar verenler:** Proje ekibi (2 kişi)

## Bağlam

Engel uyarısı için "engel ne kadar uzakta?" sorusuna cevap gerekiyor. Mesafe, risk
seviyesini (uyar / dur) doğrudan belirliyor ve güvenlik açısından kritik.

Kısıtlar:

1. **Cihaz farkı.** Ekipte iki test cihazı var: Samsung Galaxy Tab A9+ (tablet) ve bir Android
   telefon (model henüz belirlenmedi). ARCore Depth API yalnızca Google'ın desteklenen cihazlar listesindeki
   modellerde çalışıyor. Ekibin beklentisi, desteğin yalnızca bir cihazda olacağı yönünde.
   **Tab A9+'ın Depth desteği henüz doğrulanmadı.** İskelet uygulama bunu açılışta
   ekranda gösteriyor (`ArCoreDepthProvider.availability()`).
2. **Her şey cihaz üzerinde çalışmalı.** Derinlik güvenlik açısından kritik, ağa bağımlı
   olamaz.
3. **Gecikme.** Uyarıların P95 gecikmesi 250 ms altında olmalı. Derinlik, tespitle birlikte
   bu bütçeyi paylaşıyor.
4. **Kamera sahipliği.** ARCore oturumu kamerayı kendisi açıyor. CameraX ile aynı anda
   aynı kamerayı kullanamıyor. ARCore kullanılırsa algılama hattının kare kaynağı da
   ARCore olmak zorunda.

## Seçenekler

### A) ARCore Depth API
- (+) Gerçek **metrik** derinlik (mm). Kalibrasyon gerekmiyor.
- (+) Hareketle birlikte zamansal olarak kararlı. Donanım ToF varsa onu da kullanıyor.
- (−) Yalnızca destekleyen cihazda çalışıyor. İki cihazdan birinde olmayabilir, o
   durumda ürün iki cihazda farklı davranır.
- (−) Kamera ARCore'a geçiyor. CameraX hattı ve ML Kit OCR ile ortak kullanım karmaşıklaşıyor.
- (−) Derinlik, cihaz hareketinden üretildiği için sabit dururken ve ilk saniyelerde
   zayıf olabiliyor.

### B) Depth Anything V2 Small (monoküler model)
- (+) Her cihazda aynı model çalışıyor, iki cihazda da tutarlı davranış elde ediliyor.
- (+) CameraX hattına doğrudan bağlanıyor. Tek kare yeterli, hareket gerekmiyor.
- (+) Small sürümü Apache-2.0 lisanslı. Base ve Large sürümleri ticari olmayan
   lisanslı, bu yüzden kullanılmayacak (lisans dosyası export sırasında yeniden kontrol edilmeli).
- (−) Çıktısı **göreli** derinlik. Metreye çevirmek için ölçek kalibrasyonu gerekiyor
   (bilinen kamera yüksekliği ve zemin düzlemi ya da metrik ince ayarlı varyantlar).
- (−) Hesap maliyeti yüksek. Orta seviye bir SoC'de FPS ve batarya ölçülmeli.
- (−) Saydam, yansıtıcı ve dokusuz yüzeylerde (cam kapı, ıslak zemin) hata yapabilir.

### C) Derinlik yok, yalnızca 2B sezgisel kurallar (kutu boyutu ve konumu)
- Yalnızca bir yedek olarak tutuluyor. Mesafe hatası yüksek, birincil çözüm olamaz.

## Karar

- **Birincil:** Depth Anything V2 Small (B). Ürün davranışı cihazdan bağımsız olmalı.
- **ARCore (A):** İsteğe bağlı ve yalnızca **kalibrasyon/referans** amaçlı kullanılacak.
  Destekleyen cihazda ayrı bir "kalibrasyon modu"nda ARCore'un metrik derinliği
  referans alınacak. Bununla (1) DAv2'nin göreli çıktısını metreye çeviren ölçek
  parametreleri ve (2) mesafe MAE'si ölçülecek. Desteklemeyen cihazda bu mod gizlenecek,
  uygulama normal çalışmaya devam edecek.
- Her iki seçenek de `DepthProvider` arayüzünün arkasında duruyor. Seçim yalnızca
  `AppContainer`'da değişiyor.
- `DepthMap.distanceIn()` güvenilir değilse `null` dönüyor. Bu durumda `RiskAssessor`
  yön önermiyor, `StopAndScan` üretiyor.

## Sonuçlar

- ARCore bağımlılığı ayrı bir Gradle modülünde (`:perception-arcore`) ve manifest
  "AR Optional" olarak ayarlandı. Desteklemeyen cihazda Play filtrelemesi ya da çökme olmayacak.
- Kalibrasyon için ARCore'un olduğu cihaz gerekiyor. O cihaz elde değilse, mesafe
  referansı şerit metre ile işaretlenmiş sahnelerden alınacak (bkz. `benchmark/README.md`).
- Göreli derinliğin metreye çevrilmesi ayrı bir risk kalemi olarak takip edilecek.

## Doğrulama planı (bu ADR'yi "Kabul edildi" yapmak için)

| Ölçüt | Hedef | Nasıl |
|---|---|---|
| Mesafe MAE (0.5–5 m) | Belirlenecek (öneri: ≤ 0.5 m) | Şerit metreli sahneler ve ARCore referansı |
| Derinlik çıkarımı P95 | Tespitle birlikte toplam uyarı P95 < 250 ms | Cihazda JSONL gecikme kaydı |
| FPS / batarya | ≥ 10 FPS, 30 dk yürüyüşte batarya düşüşü raporlanır | Benchmark modu |
| False-safe rate | Yakın engeli "uzak/temiz" sanma oranı minimum | Etiketli test seti |

## Açık sorular

- Tab A9+ ARCore Depth destekliyor mu? (Uygulamanın açılış ekranından doğrulanacak.)
- İkinci cihaz bir Android telefon. Modeli ve ARCore Depth desteği ne?
- Metrik ince ayarlı DAv2 varyantı, göreli model ile kalibrasyon yaklaşımından daha mı iyi?
