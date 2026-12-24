# Semantik + derinlik yaya prototipi

Tarih: 24 Aralık 2026. Başlangıç: `c42640c`.
Dal: `codex/adim-lab-semantik-prototip`.

## Kodda tamamlananlar

Mevcut Adım Lab uygulaması kullanıldı; yeni uygulama/eğitim/bağımlılık yok.
Ana `android/` uygulaması ve önceki çalışmalar korundu. V3 ve ayrı kutu
dedektörü bu prototip hattına bağlanmadı. Tek canlı aday YOLO26n-sem 7. tur;
diğer adaylar araştırma karşılaştırmasında kaldı. Normal GPS kurulumunda
model seçimi kaldırıldı.

Mevcut semantik hizalama, RANSAC zemin, yerel harita, zamansal engel izleme
ve koridor değerlendirmesi korundu. Eksik semantik kanıt belirsizlik üretir.
`PrototypeSafety` uygulama çıktısından kaçınma yönü, geçiş adayı, uzun görüş
önerisi, mesafe ve TTC'yi çıkarır; nitel kritik uyarıyı korur. Kaldırım maskesi
yürüme izni değildir. Metadata doğrulanmamış derinlik ve kapalı yön yetkisini
açıkça kaydeder. DAv2 araştırma seçeneği korunur, fiziksel mesafe yetkisi almaz.

GPS 500 ms zamanlayıcıdan, derinlik karesi beklemeden güncellenir; arayüz
durumu da ayrı taşınır. Rota istisnası algılamaya yayılmaz. Rota TTS'si
`QUEUE_ADD`, tehlike TTS'si `QUEUE_FLUSH` kullanır. Meşgul ses, yüksek tehlike
ve uyarı sonrası üç saniyelik aralık rota konuşmasını bastırır. Süren veri
yetersizliği 15 saniyeden sık hatırlatılmaz. Sistem ses düzeyi değiştirilmedi.

ARCore destek, tracking/failure, eksik/tekrarlanan/yaşı uyuşmayan derinlik ve
confidence uyuşmazlığı ayrı kaydedilir. Piksel filtresi eşikleri korunarak
örneklenen, sıfır olmayan, aralıkta, güvenli ve komşuluk filtresini geçen
nokta sayıları `depth_diagnostics.csv` içine yazılır. Dosya ZIP/ADB dışa
aktarımına ve Python raporuna dahil edildi. Yeni tanı sıfır çıktının aşamasını
göstermeyi amaçlar; nedenin fiziksel cihazda çözüldüğü iddia edilmez.

Normal termaldeki 130 ms semantik örnekleme tabanı 80 ms oldu. Bu eski
7,69/sn yazılım üst sınırını kaldırır; kamera kısıtı, çıkarım ve termal
uyarlama hâlâ geçerlidir. Yeni sürümde ≥10 FPS ölçülmüş değildir.

## Model seçimi ve SANPO yeterliliği

[Mevcut ortak SANPO raporu](../../docs/results/sanpo/dort_model.md)
1.870 doğrulama ve 419 stres karesini kapsar. CSV kaynakları bu aşamada
yeniden hesaplanmadı; raporlanan değerlerdir:

| Aday | Doğrulama mIoU | Yol→kaldırım | Stres mIoU | Streste yol→kaldırım |
|---|---:|---:|---:|---:|
| YOLO26n-sem 7 | %53,27 | %5,95 | %25,48 | %10,38 |
| PP-MobileSeg-Tiny 3 | %49,73 | %10,59 | %25,45 | %9,44 |

YOLO doğrulama doğruluğu/kritik yol hatası açısından önde; PP stres yol
hatasında önde. Önceki aynı 70 kare replay P95'i YOLO 78,02 ms, PP 82,78 ms
idi. Yeni canlı temel ölçümünde gecikmeler birbirine yakın çıktı. Tek aday
YOLO seçildi; stres üstünlüğü veya saha güvenliği iddia edilmedi. Dengesiz
stres oturumları ve düşük stres mIoU sonuçları seçimin önemli sınırlarıdır.

Sekiz SANPO sınıfı yüzey temellidir: diğer, yol, kaldırım, bordür, geçit,
kaplamalı patika, arazi, merdiven. İnsan/araç/direk/ağaç/çukur ayrı sınıf
değildir. Genel engel sınıflandırması için yeterli değildir; geometrik tehlike
kanıtı güvenilir derinlikten gelmelidir. Cam, ince direk, baş hizası engeli,
örtülmüş zemin ve düşüşler etiketli fiziksel deneyde ayrıca değerlendirilmelidir.
Yeni model veya eğitim bu eksikliğin yerine eklenmedi.

## Yerel test ve derleme

| Doğrulama | Sonuç |
|---|---:|
| Adım Lab `:core:test` | 65 başarılı |
| Adım Lab `:app:testDebugUnitTest` | 21 başarılı |
| `tools/test_review.py` | 16 başarılı |
| `:app:checkModels` | 8 SANPO hash'i ve gerekli dosya denetimi başarılı; atlanmadı |
| `:app:assembleDebug` | Başarılı |
| `:app:assembleDebugAndroidTest` | Başarılı; cihazda çalıştırılmış sayılmaz |
| `:app:lintDebug` | 0 hata, 17 uyarı |
| `git diff --check` | Başarılı |

Yeni çekirdek testleri; doğrulanmamış derinlikte açı/mesafe bastırmasını,
rota/tehlike ses önceliğini, sıfır/aralık/güven/komşuluk aşamalarını ve eksik
semantikle belirsiz kalmayı sınar. Arayüz testleri tek canlı model seçimine
uyarlandı. Yeni cihaz testi gerçek CameraX/ARCore/ORT/arayüz oturumlarını
ölçmek için derlendi; sentetik çekirdek testleri cihaz doğrulaması değildir.

JDK 21 ve mevcut boşluksuz Robolectric önbellek başlangıç betiği kullanıldı.
Android komutları `android/` içinde mevcut araştırma Gradle köküne yönlendirildi:

```powershell
$repo = (Resolve-Path ..).Path
..\gradlew.bat -p .. :core:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest -I "$repo\.gradle\robolectric-local.init.gradle" --max-workers=2
..\gradlew.bat -p .. :app:lintDebug --max-workers=2
# Depo kökünde
.\.tools\py\Scripts\python.exe tools/test_review.py
```

## Model izi ve kurulum engeli

Yetkili ADB erişimiyle tabletteki mevcut APK alındı. SHA-256 değeri önceki
tablet raporuyla aynı: `647ee3f34174a2f74848dbecf1ba6b1eddaa11aba526ec8b37ac7f4f82298b69`.
Sekiz SANPO dosyası mevcut beklenen hash'lerle eşleşti ve yerel Git dışı
assets dizinine geri alındı. Eski farklı modeller yedek dizinde korundu.
Ağırlık, APK, ham görüntü ve yerel anahtar Git'e eklenmedi.

Yeni aday APK SHA-256:
`a0b8aecfc97c52ef0d0c7daf30b97596da884213e7b72dba64307b5d8451c0ed`.
`adb install -r` sonucu **INSTALL_FAILED_UPDATE_INCOMPATIBLE**: kurulu
uygulama ile yerel APK imzaları farklı. Kaldırma, veri temizleme veya yeni
uygulama kimliği kullanma yapılmadı. Aynı anahtarla imzalanmış aday APK
olmadan yeni kodun fiziksel testi tamamlanamaz. Yeni iki instrumentation
testi bu nedenle çalıştırılmadı. `tools/phone.ps1 -Mode PedestrianTest`
yalnız bu iki canlı testi seçer; mevcut `InstallTest` eski model testlerini
ayrı çalıştırmaya devam eder. Bu komutlar imza engelini aşmaz.

## Gerçek cihaz ölçümü — yalnız kurulu 0.7 temel sürümü

SM-X210, Android API 36, pil %86, USB güçte, termal düzey 0. Kullanıcı sabit
ve izinli sahneye onay verdi. CameraX RGB, ORT CPU4; adaylar sırayla canlı
çalıştırıldı. Aynı piksel karelerinin replay'i değildir. Görüntü kaydı kapalı,
insan etiketi yok; bu koşul doğruluk ölçümü değildir.

| Ölçüm | YOLO 7 | PP 3 |
|---|---:|---:|
| Oturum | `1798125314963-b719ef` | `1798125405201-b9f56a` |
| Sonuç | SAVED | SAVED |
| Isınma dışı kare | 153 | 150 |
| Toplam işlem P50 | 100,23 ms | 100,14 ms |
| Toplam işlem P95 | 116,90 ms | 118,05 ms |
| Sensörden maskeye yaş P95 | 241,40 ms | 245,97 ms |
| Sağlık ölçüm aralığı | 22,74 sn | 22,69 sn |
| Maske/sn | 6,51 | 6,52 |
| Kamera teslimi/sn | 13,15 | 13,09 |
| En yüksek PSS | 300 MiB | 304 MiB |

FPS; ilk ve son sağlık örneği arasındaki teslim farkı / monoton süre olarak
hesaplandı. İlk üç çıkarım gecikme dağılımından çıkarıldı. Yüzdelikler
nearest-rank'tir. Bunlar yeni kodun performansı veya P95 ses uyarı gecikmesi
değildir. Süre kısa, model sırası tek ve sıcaklık başlangıcı kontrollü değil;
15–30 dakika kararlılık/termal sonucu çıkarılamaz. Önceki
`1798125170451-155b2c` koşusu ekran yönü/lifecycle kesintisiyle INCOMPLETE
oldu; başarılı kıyasa dahil edilmedi.

Kurulu sürümde YOLO + Raw ARCore sabit koşusu `1798125481623-acf63a`,
**NO_DEPTH**: tracking açıldı, 678 geometri ölçümünde geçerli nokta sayısı
sıfır; 678 sahne kararı UNCERTAIN. Raw destek kontrolü geçip ölçüm alınması,
geçerli veya doğru mesafe sağlandığı anlamına gelmez. Eski kayıtta filtre
aşamaları yoktur; sıfırın hangi aşamada oluştuğu geriye dönük belirlenemez.

Kullanıcının onayladığı, yerinden kalkmadan hafif yana hareket denemesi
`1798125670619-546b85` de **NO_DEPTH** ile bitti: tracking açıldı, 1.197
geometri ölçümünde en yüksek nokta sayısı sıfır, tüm kararlar UNCERTAIN.
Hareket miktarı IMU/yer değiştirme referansıyla nicelenmedi; yalnız hareket
isteminin yapıldığı koşu olarak raporlanır. Basit hareket denemesi sorunu
gidermedi. Bu sonuç cihazın her koşulda derinlik veremediğini kanıtlamaz.
Sayısal özet: [JSON](semantik-yaya-prototipi-2026-12-24.json).

## ARCore araştırması ve kalan doğrulamalar

Google'ın [cihaz listesinde](https://developers.google.com/ar/devices/)
Galaxy Tab A9+ için Depth desteği belirtiliyor; uygulama runtime sorgusu ve
veri akışı ayrıca kontrol edilmelidir. [Raw Depth belgesi](https://developers.google.com/ar/develop/java/depth/raw-depth)
seyrek pikselleri, yeni derinlik/reprojection ayrımını ve confidence'ı açıklar.
[Frame API](https://developers.google.com/ar/reference/java/com/google/ar/core/Frame)
yetersiz hareket, ışık veya kamera örtülmesini veri yokluğu nedenleri arasında
sayar. Sabit sahne deneyi tek başına cihazın derinlik kapasitesini sınamaz.
Hareket/dokulu yüzey eksikliği bir hipotezdir; kesin neden diye sunulmaz.

Yeni tanıların cihazda çalıştırılması, kontrollü hareket ve 0,5/1/2/3/5 m
fiziksel referansla doğrulama gereklidir. Güvenilir sonuç yoksa destekli başka
cihaz veya kalibre/hizalı/zaman eşli ToF araştırılır; mesafe uydurulmaz.

False-safe, engel kaçırma, yeni etiketli yol→kaldırım oranı, fiziksel ses
başlangıcı, rota sırasında kritik ses önceliği ve ağ/kamera kaybı yeni kodla
cihazda henüz ölçülmedi. 10 FPS ve P95 <250 ms hedefleri karşılandı denemez.
Sürekli durmak üzerinden yapay biçimde sıfır false-safe başarısı iddia edilmez.

Karar ve kapsam: [ADR 0012](../../docs/adr/0012-semantik-derinlik-yaya-prototipi.md).
