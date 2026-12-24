# Ana APK'da ONNX algılama

Ana Android uygulaması CameraX karelerini `Detector` ve `DepthProvider` arayüzleri üzerinden işler. Ekrandan YOLOE-26n veya YOLO26n seçilir. Model seçimi, kamera ve ses hattı ana uygulamaya aittir. Araştırma APK'sı bağımsız ölçüm aracı olarak saklanır.

Tespit derinliği beklemeden güvenlik kararı üretir. Derinlik işi seyrek çalışır. Sonuç ancak aynı tespit karesi hâlâ geçerliyse ve yaş sınırını aşmadıysa kararı ayrıntılandırabilir. İlk entegrasyonda ONNX derinliği deney amaçlı çalıştırılır. Bilinen mesafeli sahnelerde doğrulanana kadar bu tahminler sesli uyarının yönünü, risk düzeyini veya mesafesini belirlemez. Yanlış güvenli oranı ve gerçek ses başlangıcı hedef cihazlarda ölçülmelidir.

## Model ağırlıklarını ana APK'ya ekleme

Görkem'in doğrulanmış dışa aktarımındaki `yolo26n-320.onnx`, `yoloe26n-97-320.onnx` ve `depth-metric-336x252.onnx` dosyalarını `android/model-assets/` klasörüne koy. Model dosyaları Git'e eklenmez. Ana uygulama her dosyanın SHA-256 değerini kendi model bildirimiyle doğrular. Yeni dışa aktarım kullanılırsa model bildirimi, sınıf etiketleri ve sayısal referans çıktıları birlikte yeniden doğrulanır. Ağırlıkların dağıtım koşulları yayın öncesinde model bazında kontrol edilir.

`android/` içinden `gradlew.bat :app:assembleBitirmeDebug` çalıştır. Ağırlıklar başka bir klasördeyse `-PperceptionModelAssetsDir=<klasör>` kullan. Bu klasöre yalnız ONNX ağırlıklarını koy. TÜBİTAK varyantı için görev `:app:assembleTubitakDebug`.

Ağırlıksız derleme kamera ve güvenli hata davranışını denemeye yarar. Cihaz doğrulaması için ağırlıklı APK'yı kur, iki detektörü sırayla aç ve kamera kesintisinde sesli uyarıyı dene. Geç derinlik, aynı kare eşleşmesi ve ses başlangıcı ayrıca ölçülür.
