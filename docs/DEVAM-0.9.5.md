# Adım Lab 0.9.5 · Devam notu

Tarih: 25 Aralık 2026. 0.9.5 kodu `main` ile birleştirildi. `main`'in güvenlik kapısı (`PrototypeSafety`) ve tek canlı model kararı aynen geçerli. Tablette birleştirmeden önceki 0.9.5 kurulu, birleşik sürüm cihazda henüz denenmedi.

## Kısa durum

| Parça | Durum |
|---|---|
| ARCore ham derinliği | Tablette çalışıyor (SM-X210). 0.9.0'da dolu kareler bir zaman damgası kuralı yüzünden atılıyordu. |
| Yakın engel uyarısı | Tablette denendi. Sandalye ve duvarda uyardı. |
| Dur ve tara (açık taraf) | 0.9.5'te uyarı boş alanda sustu. Zemin kaydı kaybolunca yanlış uyarı veriyordu, 0.9.6'da düzeltildi. Parlak zeminde derinlik kayboluyor, 0.9.7 bunu "göremiyorum" diye söyler, **tablette henüz denenmedi**. |
| GPS dönüş anonsu | Yazıldı, birim testleri geçti, **dışarıda hiç denenmedi**. |
| Yüzey modeli (YOLO26n-sem 7. tur) | Çalışıyor ama sonucu geç geliyor. Taramada yalnız bir tarafı iptal edebilir. |

Sesli kaçınma yönü ("sağdan geç") yok. ADR 0012 bunu fiziksel doğrulamaya kadar kapalı tutuyor.

## Çalıştırma

1. JDK 21 ve Android SDK 36 gerekir. Model dosyaları depoda yok, [uygulama rehberindeki](../ADIM_LAB.md#yeniden-üretme) adımlarla üretilip `app/src/main/assets/models` içine konur.
2. Test ve derleme:

   ```powershell
   .\gradlew.bat :core:test :app:testDebugUnitTest :app:assembleDebug
   ```

3. Uygulamada **Ayarlar → Geliştirici araçları**: "AR derinlik testi", "Engel uyarısı denemesi", "Rota ve tarama denemesi".
4. Kayıtlardan rapor için `tools/review.py`.

Telefonda başka imzalı bir Adım Lab varsa yeni APK üzerine kurulmaz. Uygulamayı kaldırmak kayıtları siler, önce ZIP'leri al.

`deney/adim-lab-05-pidnet-sanpo` dalındaki son eğitim çalışmaları (`0153515`) `main`'e alınmadı.

## Nasıl çalışıyor?

| Dosya | Görevi |
|---|---|
| `core/.../Diagnostics.kt` | Ham derinlik ile güven görüntüsünü eşleştirme kuralı (`depthPairing`) |
| `core/.../NearGuard.kt` | Uyarı durumları: göremiyorum, izliyor, engel var |
| `core/.../FloorGuard.kt` | Zemini doğrular, engel sanılmasını önler |
| `core/.../SideScan.kt` | Sol, orta ve sağ geçişi değerlendirir |
| `core/.../RouteVoice.kt` | Rota cümlesinin ne zaman söyleneceğine karar verir |
| `app/.../NearMonitor.kt` | Hepsini ses, ekran ve kayda bağlar |

- **Uyarı:** Görüntünün orta bölgesindeki dokuz hücreden birinde 1,5 metreden yakın bir şey birkaç ölçümde tutarlıysa uyarır. Bitmesi için 1 saniye boyunca 1,8 metreden yakında bir şey görmemesi gerekir. Derinlik kesilirse "Önümü göremiyorum" der.
- **Tarama:** Bir tarafın "açık" sayılması için 0,9–2,1 metre arasında ham derinlikle ölçülmüş zemin ve engelsiz geçiş gerekir. Sonuç yalnız ekranda gözlemciye görünür ve kaydedilir.
- **Rota:** Derinlik gerektirmez. Engel uyarısı rota konuşmasını keser, ardından 3 saniye rota konuşulmaz.

## Ölçülenler

Hepsi tek tablette, az sayıda denemeyle. Güvenlik veya doğruluk oranı olarak kullanılamaz.

| Deneme | Sonuç |
|---|---|
| Desenli yüzey, 1 / 2 / 3 m | İşlenmiş derinlik 1,06 / 2,13 / 3,32 m. Ham derinlik 1,11 / 2,16 m, 3 metrede veri yok. |
| Desenli yüzey, 50 cm | İşlenmiş 0,49 m. Ham derinlik neredeyse boş. |
| Üç renge boyanmış düz duvar, 50 cm | Hiç derinlik yok. Uyarı bu duvarda denenmedi. |
| Sandalye ve duvara yürüme (0.9.3) | Uyardı. Durulan yer elle ölçümde yaklaşık 1,2 ve 1,0 m. |
| Duvara 0,8–0,9 m kala takip koptu | Yarım saniyede "göremiyorum"a geçti, susmadı. |
| Tarama (0.9.4) | İki yanı açıkken üç tarafı da kapalı gösterdi. |
| YOLO, tablette canlı (0.9.4) | 3,6 tahmin/sn. Kare yaşı ortanca 0,58 sn, model işlemi 0,14 sn. |
| YOLO hız testi, ortanca / P95 | CPU 88 / 95 ms, XNNPACK 72 / 77 ms, NNAPI 169 / 198 ms. |

## Bilinen sorunlar

1. **Düz, desensiz yüzeyde derinlik gelmeyebiliyor.** Uygulama bu durumda "göremiyorum" demeli.
2. **Yanlış alarm sıklığı bilinmiyor.** Boş koridor denemesi yapılmadı.
3. **15 cm'den alçak engeller:** Zemin doğrulandığında bunlar için uyarı gelmez.
4. **Zeminin ilk 90 cm'si** taramada denetlenmiyor, orada yalnız engel aranıyor. Çukur veya basamak kaçabilir.
5. **Eski derinlik kuralı** "Saha testi" ve "Yönlendirme" modlarında duruyor. Bu modlarda ham derinliğin çoğu atılıyor. Düzeltme yalnız deneme ekranlarında.
6. **Yön oku ve çift ton kapalı.** Ana sayfa ve ses testi duruyor, ama güvenlik kapısı yön önerisini hiç göstermez. Canlı ekranlar her zaman YOLO 7 kullanır, diğer modeller hız testi, karşılaştırma ve canlı test ekranındadır.
7. **Eşikler ilk deneme değerleri.** 1,5 m, 15 cm ve tarama oy sayıları veriyle ayarlanmadı.

## Yapılabilecekler

### 1. Taramayı kayıttan yeniden oynatmak (en yararlı iş)

0.9.5, taramadaki derinlik noktalarını cihazda `files/runs/<oturum>/scan/` klasörüne yazar (`.raw`, `.full`). ZIP raporuna girmez, debug sürümden `adb shell run-as dev.adim.lab` ile alınır. `Recording.readFrame` bu dosyaları okur.

- `SideScan`'i bu kayıtlarla masaüstünde çalıştıran bir araç yaz.
- Ekrandaki sonucu `events.csv` içindeki `truth_...` satırlarıyla karşılaştır.
- Eşikleri burada dene. Ayar için kullandığın kayıtlarla başarı ölçme, birkaç kaydı ayrı tut.
- **Bitti sayılır:** Kapalı tarafı hiç önermiyor ve kaç denemede "belirsiz" kaldığı raporda yazıyor.

### 2. Modelin gecikmesini azaltmak

Model 0,14 saniyede bitiyor ama kare 0,58 saniye yaşında oluyor. Karenin gelişiyle modelin başlaması arasında yaklaşık 0,27 saniye geçiyor.

- `Sources.kt` içindeki RGB dönüşümü ve döndürme süresini ölç. Kareyi önce küçültüp sonra dönüştürmeyi dene.
- XNNPACK'i canlı modda dene. Hız testinde CPU'dan yaklaşık %18 hızlı çıktı.
- **Hedef:** P95 kare yaşı 300 ms altında.

### 3. Modelleri aynı yeni görüntülerde karşılaştırmak

Yeniden eğitimden önce bunu öneriyoruz. YOLO 7, SwiftNet 10, PIDNet 5 ve PP 3, yaya bakışlı, açık lisanslı 100–150 görüntüde karşılaştırılabilir. Saha görüntüsü şart değil, sonradan eklenebilir.

- Önce taşıt yolunu kaldırım sanma oranına bak, sonra mIoU'ya.
- Görüntü ve ağırlıkları depoya koyma, yalnız kaynak listesini ve sonuç tablosunu ekle.

### 4. Zemin sınırından mesafe

Derinliğin gelmediği düz duvarlar için aday. Zeminin görüntüde bittiği satır, kamera yüksekliği ve eğimiyle yaklaşık mesafeye çevrilebilir.

- Önce kayıtlı karelerde, derinliğin çalıştığı yerlerde ARCore ile karşılaştır.
- Model dış mekânda eğitildi, iç mekânda ayrıca sına.
- Başlangıçta yalnız ek uyarı üretsin, uyarıyı susturmasın.

### 5. Başka telefonda ARCore ölçümü

Aynı testleri kendi telefonunda yap: 1, 2, 3 m ve düz duvar. Önce telefonun [ARCore Depth desteğine](https://developers.google.com/ar/devices) bak. Güven görüntüsünün zaman damgası cihaza göre değişebilir, `rejected.csv` ve `distance.csv` bunu gösterir.

### 6. Sonraya kalabilecekler

- Basit sesli komutlar: başlat, durdur, tekrar et.
- Eşleştirme düzeltmesini saha testi ve yönlendirme modlarına taşımak.
- ESHOT hat numarası okumayı gerçek fotoğraflarla değerlendirmek.

## Tabletteki sıradaki testler

1. Kısa tarama denemesi (0.9.5), ardından 20 deneme.
2. Boş koridorda bir dakika yürüyüş, yanlış alarm sayımı.
3. Açık alanda 100–200 metrelik, en az iki dönüşlü GPS rotası.
4. Üç renge boyanmış düz duvar.

## Kurallar

- Testler gören bir gözlemciyle, trafiğe kapalı ve boş alanda yapılır.
- Uygulama "yol temiz" veya "güvenli" demez. Sessizlik de bu anlama gelmez.
- Sesli yön, tarama denemeleri ve danışman onayı olmadan açılmaz.
- Model ağırlığı, veri seti, fotoğraf, konum, anahtar ve imza dosyası commit'lenmez. **Depo herkese açık.**
- `main`'e doğrudan push yapılmaz. Kendi dalını `main`'den aç:

  ```powershell
  git fetch origin
  git switch -c deney/adim-lab-096 origin/main
  ```
