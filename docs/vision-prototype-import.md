# Çalışan görüntü işleme prototipinin ortak repoya aktarılması

Aktarım tarihi: 13 Kasım 2026.
Temel dal: `feature/perception-pipeline-foundation` (`2d564ae`).
Çalışma dalı: `codex/mobile-prototype-import`.

## Dosyaların yeri

Görkem'in masaüstü karşılaştırma araçları ve bağımsız Android araştırma prototipi
`ml/vision-prototype/` altındadır. Kök `android/`, ortak modüller ve Ada'nın belgeleri
bu aktarımda değiştirilmemiştir. İki Android proje henüz birleştirilmemiştir.

- `ml/vision-prototype/android/`: cihaz üzerinde çalışan YOLO26n + Depth Anything V2,
  canlı kamera, nesne başına tahmini mesafe, ayrı derinlik iş akışı ve ölçüm raporları.
- `ml/vision-prototype/scripts/`: model hazırlama, aktarım, karşılaştırma, test ve APK araçları.
- `ml/vision-prototype/docs/`: model araştırması, karşılaştırma protokolü ve cihaz ölçümleri.
- `ml/vision-prototype/models.lock.json` ve `comparison-models.lock.json`: kaynaklar ve SHA-256 özetleri.

Bu klasör, çalışır araştırma kodunu kaybetmeden ortak geliştirmeye almak içindir.
Ortak uygulamaya sonraki entegrasyon `Detector` / `InferenceEngine` / `DepthProvider`
arayüzleri ve `AppContainer` üzerinden ayrı değişikliklerle yapılmalıdır. Kökteki mimari
kuralları geçerlidir; bağımsız prototip mevcut ortak uygulamanın yerine geçmez.

## Hazır olan ve olmayan

Mobil 0.3.0: YOLO26n 320×320 ve Depth Anything V2 Metric Outdoor Small 252×336.
Masaüstü karşılaştırma: YOLO26n, YOLOE-26n, DEIMv2-N, RF-DETR Nano, PIDNet-S,
SegFormer-B0 ve Depth Anything V2. Bu alternatiflerin hepsi mobilde hazır değildir.

13 Kasım 2026'da kaynak bilgisayarda 0.3.0 derlemesi ve paket doğrulaması yeniden
başarılı oldu: 22 JVM testi, sıfır Lint hatası (52 uyarı), APK imzası, model SHA-256
ve 16 KB hizalama kontrolleri. Gradle mevcut test çıktıları için UP-TO-DATE bildirdi.
Bu, yeni gerçek cihaz performans ölçümü değildir. O sırada ADB'de cihaz görünmedi.

## Başka bilgisayarda hazırlama

Aşağıdaki komutlar `ml/vision-prototype/` içinde çalıştırılır. Python 3.12 ve Java 17+
gereklidir; kaynak ortam Python 3.12.6 ve Java 21 kullanır. Büyük modeller Git'e dahil
edilmemiştir. Yerel SDK yolları ve sanal ortamlar her bilgisayarda oluşturulur.

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements-lock.txt
.\.venv\Scripts\python.exe scripts/prepare_models.py
.\.venv\Scripts\python.exe scripts/prepare_sample.py
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/build_android.ps1
```

APK: `dist/Gorme-Asistani-debug.apk`. USB hata ayıklama açık, telefon yetkilendirilmişken
`Telefona Kur.cmd` çalıştırılır. Android Studio için bu klasörün altındaki `android/` açılır;
reponun kökündeki `android/` Ada'nın ayrı uygulamasıdır. Paket adları farklıdır
(`tr.edu.gormeasistani` ve `com.gormeasistani`), böylece uygulamalar ayrı kurulabilir.

Masaüstü alternatiflerini kurmak için `scripts/setup_comparison.ps1` ve ayrıntılı
adımlar için `docs/karsilastirma.md` kullanılır. Model/veri lisansları katalogda belirtilir.

## Aktarıma dahil edilmeyenler

Model ağırlıkları, APK'lar, sanal ortamlar, SDK, kişisel fotoğraf/video, ham cihaz raporları,
keystore, yerel ayarlar ve akademik raporlardaki öğrenci bilgileri Git'e eklenmemiştir.
Kaynak dizin korunmuştur. `main` veya Ada'nın mevcut dalları güncellenmemiştir.
