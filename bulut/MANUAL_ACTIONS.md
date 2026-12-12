# Çevre Asistanı 0.11.0 kurulumu

[Derleme adımlarını](README.md#kaynaktan-derleme) tamamladıktan sonra `app/build/outputs/apk/debug/app-debug.apk` dosyasını telefonda açın. Aynı imzayla derlenen önceki sürüm kuruluysa **Güncelle** seçeneğini kullanın. Uygulama **Yolculuk** ekranıyla açılır. **Ayarlar ve geçmiş → Videoyla dene → Örneği oynat** seçeneğiyle başlayabilirsiniz. [Deneme rehberi](TEST_PLAN.md)

## 0.3 sürümünde POCO X6 Pro üzerinde ilk açılış

1. 0.3 APK’yı USB dosya aktarımıyla telefonun Download klasörüne kopyalayın. Dosya Yöneticisi → İndirilenler → Cevre-0.3-debug.apk → Yükle veya Güncelle. Gerekirse yalnız Dosya Yöneticisi için “Bu kaynaktan yüklemeye izin ver” seçeneğini açın. Kurulumdan sonra izni kapatın. USB hata ayıklama gerekmez.
2. Çevre Asistanı → Kamera önizlemesini aç → Uygulamayı kullanırken izin ver. Aynı düğmeye yeniden basın. Önizleme yereldir. Durumu seslendir ile Türkçe sesi deneyin.
3. Ses yoksa medya sesini açın. Uygulamada Ayarlar ve API anahtarı → Türkçe ses ayarlarını aç. Telefon ayarlarında “Metin okuma” ya da “Metinden konuşmaya” araması da yapılabilir. Tercih edilen motorun dişli simgesi → Ses verilerini yükle → Türkçe. Menü adları değişebilir. Yükleme bitince uygulamayı tamamen kapatıp yeniden açın.
4. [API kurulumunu](API_SETUP.md) yapın. Sabit konumda, kadrajda yalnız bir kutu veya sandalye varken model olarak Robotics ER 2 Preview seçip Bir kareyi analiz et düğmesine basın. Geliştirici panelini aç ile kareyi, açıklamayı ve gecikmeyi inceleyin.
5. Çevreyi anlat ve Soru sor veya yazıyı oku her seferinde yeni bir kare kullanır. Otomatik analizi başlat seçilince üstteki düğme Durdur olur. Arka plana geçiş de analizi durdurur.
6. Birlikte test için yalnız kurulum sonucunu, ses duyulup duyulmadığını, kare numarasını, gecikmeyi veya hata metnini bildirin. Anahtarı göndermeyin.

Alternatif olarak bilgisayardan kurmam için USB hata ayıklamayı açın, veri kablosunu bağlayın, yalnız güvendiğiniz bilgisayarın izin penceresinde İzin ver seçin ve “Telefon bağlı” yazın. İşiniz bitince hata ayıklamayı kapatın. Bilgisayardaki derleme ve birim kontrolleri telefon olmadan tamamlandı.

## Akademik demo

- Sabit kamerada kutu, sandalye ve yanına konmuş numaralı bir kart kullanın. Nesneleri ve konumlarını incele ile model noktası, kutu, zemin ilişkisi ve Türkçe özeti inceleyin. Nesne ara ile “kutu”, Soru sor veya yazıyı oku ile “Kartta hangi numara yazıyor?” deneyin.
- Otomatik analizde aynı düzeni koruyun, sonra kutuyu başka bir bölgeye alın. Bildirim değişimini ve Durdur düğmesini kontrol edin. Varsayılan 3 sn kısa süreli hedeftir. 5/dk sınırında yeni kare alınmadan beklenir.
- Geliştirici paneli → Deney ayarları → üç REST modelini LOW seçin. Galeriden karşılaştır veya Kamera karesini karşılaştır → modeller → deney onayı → Analiz et. Model satırları arasında geçip aynı JPEG özeti, süre, token ve çizimleri inceleyin. Nihai JSON’u göster yalnız doğrulanmış model metnini açar. Sonuçlar uygulamadan ayrılınca silinir.
- Live için Ayarlar ve API anahtarı → ER 2 Live · Deneysel seçin. Otomatik oturumda en az iki yanıt alın. İlk kurulum süresi ile sonraki istek sürelerini ayrı okuyun. Live'a erişilemiyorsa standart Robotics'i elle seçin. Otomatik geçiş yapılmaz.
- Bildirilecekler yalnız model, kare numarası, görülen nesne ve konum, duyulan cümle, süreler veya hata kodudur. Anahtarı veya kişisel veri içeren görselleri göndermeyin.
