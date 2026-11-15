# Mobil model deneyi 0.4.0

Bu sürüm `ml/vision-prototype/android` içindeki bağımsız araştırma uygulamasıdır.
Ada'nın kök Android uygulamasıyla henüz birleştirilmemiştir.

## Yeni olan

- Varsayılan tespit modeli YOLOE-26n: COCO 80 + 17 sabit dış ortam istemi.
- Üst düğmeyle YOLO26n referansı ile YOLOE arasında geçiş. Kamera durur, eski kutular
  ve mesafeler temizlenir; seçilen model açıldıktan sonra kamerayı yeniden başlatın.
- `Cihazı ölç`: YOLO26n, YOLOE ve Depth Anything ayrı ayrı 3 ısınma + 30 tekrar.
  İki detektör aynı hazırlanmış 320×320 girdiyi kullanır. YOLOE'nin güçlü referans
  kutuları PyTorch çıktısıyla koordinat/sınıf bakımından ayrıca kontrol edilir.
- Canlı raporlarda seçili model ve SHA-256 kimliği kayıtlıdır.

Ek istemler: direk, yol babası, çöp kutusu, bariyer, trafik konisi, elektrikli scooter,
merdiven, kaldırım kenarı, çukur, açık rögar, ağaç, ağaç dalı, tente, kapı,
otobüs durağı, yaya geçidi ve hissedilebilir zemin.

Bunlar modele verilen sınıf adlarıdır; bu nesnelerin başarıyla tanındığına ilişkin
saha doğrulaması yapılmamıştır. Metin kodlayıcı bilgisayarda kullanılır; sabit istemler
ONNX içine aktarılır. Telefonda yeni sınıf yazma yoktur; liste değişirse yeniden export gerekir.
YOLOE maskeleri bu sürümde kullanılmaz, yalnız kutular aktarılır.

## Telefonda yapılacak deneme

1. `Gorme-Asistani-0.4.0.apk` kurulur. İnternet gerektirmeden modeller yüklenir.
2. `Cihazı ölç` üç modelin sürelerini gösterir ve rapor kaydeder.
3. `Kamerayı aç`: YOLOE kutuları ve isteğe bağlı yaklaşık nesne mesafeleri görünür.
4. Kamerayı durdurup üst düğmeyle YOLO'ya geçin ve aynı sahnede denemeyi tekrarlayın.
5. Her iki model için önce mesafeler kapalı, sonra açık deneyin. Kamera durunca
   rapor otomatik kaydedilir. `Ölçüm raporunu paylaş` son oturumu dışarı verir.

Canlı A/B denemesi aynı kayıtlı karelerin birebir karşılaştırılması değildir. Hareket,
ışık, ısınma ve telefon konumu sonucu değiştirebilir. Benchmark yalnız model çıkarımıdır;
canlı süreler ön/son işlemeyi kapsar, sensör pozlamasını ve ses çıkışını kapsamaz.

## Mevcut sınırlar

- Mesafe modeli önceki dış ortam modelidir; mesafe hatası bu sürümle çözülmüş değildir.
- Sesli yönlendirme, güvenli yol kararı, OCR ile hat okuma, durak takibi, ESHOT ve
  koltuk/kapı yönlendirme bu APK'da yoktur.
- RF-DETR, DEIMv2, PIDNet ve SegFormer henüz bu APK'ya aktarılmadı.
- CPU çalışır; GPU/NPU hızlandırması etkin değildir. Telefon hızına dair yeni sonuç yoktur.
- Telefon bağlantısı sonrasında kurulum, açılış, model değiştirme, kamera kutu hizası,
  gerçek cihaz sayısal kontrolleri, gecikme ve uzun süreli ısınma ayrıca doğrulanacaktır.

## Yeniden üretme

Prototip klasöründe temel kurulumdan sonra `scripts/setup_comparison.ps1` ile karşılaştırma
ortamını ve ağırlıkları hazırlayın. `scripts/export_mobile_yoloe.py` bu ortamın Python'u ile
çalıştırılır. Girdi checkpoint özetleri kontrol edilir; ONNX aktarımı PyTorch kutularıyla
karşılaştırılır; 30 CPU zaman ölçümü yapılır. Çıktı `reports/mobile-yoloe-export.json` içindedir.

`scripts/build_android.ps1` eksik YOLOE dosyalarını bu betikle üretir, APK + JVM testleri +
Lint çalıştırır; paket imzasını, üç modelin özetlerini ve hizalamayı denetler.
Ağırlıklar/APK Git'e eklenmez. Kurulum: `Telefona Kur.cmd`.

Kaynak: https://docs.ultralytics.com/models/yoloe/ (sabit istemlerle ONNX aktarımı).

## 13 Kasım 2026 — İlk gerçek cihaz doğrulaması

POCO X6 Pro (2311DRK48G) üzerinde 0.4.0 ve instrumentation paketi kuruldu.
İlk test girişiminde USB bağlantısı kesildi; bağlantı yenilendikten sonraki
`modelsRunOnAndroidAndMatchReference` testi `OK (1 test)` ile tamamlandı (20,229 sn).
Üç modelin sayısal kontrolleri ve Android Bitmap ön işleme denemeleri geçti.

Kamera kapalı, CPU, model başına iki iş parçacığı; 3 ısınma + 30 ölçüm:

| Model | Ortalama çıkarım | P95 çıkarım |
|---|---:|---:|
| YOLO26n | 36,28 ms | 41,15 ms |
| YOLOE-26n / 97 istem | 44,78 ms | 48,55 ms |
| Depth Anything V2 Metric Outdoor | 481,45 ms | 493,06 ms |

Kaynak yerel rapor: `reports/android-device-0.4.0.json`. Bu süreler kamera, ön/son
işleme ve ekrana çizim sürelerini içermez. Bitmap testi birer örnekte çalışmıştır;
canlı FPS veya saha doğruluğu sonucu değildir. Kamera hizası, model geçişi, gerçek
engel başarısı, mesafe hatası ve uzun süreli ısınma henüz doğrulanmadı.
