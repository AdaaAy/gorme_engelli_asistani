# ADR 0007 · ARCore görüntü ve mesafesini ana akışta birleştirme

- Durum uygulandı, cihaz ve mesafe doğrulaması bekliyor.
- Tarih 20 Kasım 2026.
- ADR 0001'in ARCore'u yalnızca ayrı kalibrasyon ekranında kullanma kararını desteklenen cihazlar için genişletir.

## Bağlam

ARCore test ekranında mesafe görülebiliyor. Ana CameraX akışı ONNX derinliğini
ayrı hesaplıyor ve doğrulama beklediği için risk kararına katmıyor.
CameraX ve ARCore aynı kamerayı eşzamanlı açamaz.

## Karar

AppContainer, Depth desteği sorgulanmış cihazda derinlik seçeneği açıkken
ArCoreFrameSource seçer. Desteklenmeyen cihazda veya seçenek kapalıyken
CameraSession kullanılır. ARCore oturumu açılamazsa CameraX akışına dönülür.

ARCore görünümü tek oturumdan önizleme, renk görüntüsü ve derinlik kopyası alır.
Nesne kutusu ve mesafe aynı görünüm koordinatları üzerinden eşlenir.
Görüntü ve derinliğin sensör zaman damgaları eşleşmiyorsa mesafe kullanılmaz.
İzleme TRACKING durumunda değilken algılama karesi yayınlanmaz.

Yayından önce sekiz karelik sınırlı önbelleğe alınan derinlik, kare kimliğiyle
bulunur ve ilk risk kararında kullanılır. Eksik derinlik, yetersiz geçerli
örnek, yüksek örnek dağılımı, kimlik uyuşmazlığı veya 250 ms'den eski kare
güvenilir sayısal mesafe üretmez. Mevcut zamansal risk değerlendiricisi korunur.

## Sonuçlar ve doğrulama

Desteklenen cihazda ana nesne tespiti ve sesli mesafe uyarısı ortak akışta
birleştirildi. ARCore seçildiğinde ONNX derinlik modeli oluşturulmaz.
Derinlik test ekranı kalibrasyon için kullanılabilir.

Mesafe örnekleme ve aynı kareyi kullanma testleri, eksik/uyuşmayan/eski
verinin mesafe kararına sızmasını kontrol eder. Cihazda önizleme, ekran geçişi,
arka plana alma, yön değişimi ve sesli uyarı kontrolü gerekir.
Şerit metreyle 0,5–5 m sahnelerinde mesafe hatası, etiketli engellerde false-safe
rate ve yeni kaynakla P95 ölçülmeden başarı iddiasında bulunulmaz.

Gecikme başlangıcı ARCore görüntü kopyalama işleminin girişindeki ortak monoton
saattir. Sensör zamanları yalnızca görüntü ve derinliği eşlemek için kullanılır.

Derinlik ve kamera görüntüsünün kare eşlemesi
[ARCore Depth belgelerinde](https://developers.google.com/ar/develop/depth)
tanımlanır.
