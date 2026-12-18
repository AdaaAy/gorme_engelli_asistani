# Ücretsiz kapalı geliştirici denemesi

1. Telefonda [Google AI Studio](https://aistudio.google.com/api-keys) sayfasını açın. Google hesabınızla giriş yapın. 18 yaş ve diğer [kullanım koşullarını](https://ai.google.dev/gemini-api/terms) kendiniz inceleyin. Uygun değilseniz devam etmeyin.
2. Ayrı bir proje seçin veya Create project ile oluşturun. Projeler ve faturalandırma ekranından Free tier yazdığını ve bağlı bir faturalandırma hesabı olmadığını kontrol edin. Kart eklemeyin, Set up billing seçmeyin. Ücretsiz erişim görünmüyorsa burada durun.
3. Create API key ile bu projede yeni bir anahtar üretin. [Etkin limitlerden](https://aistudio.google.com/rate-limit) seçtiğiniz modelin kotasını kontrol edin. Anahtarı yalnız telefonunuzda kopyalayın. Sohbete, kaynak koduna veya terminale yazmayın.
4. Ayarlar ve geçmiş → Manuel betimleme → Ayarlar ve API anahtarı → gizli alana yapıştır → modeli seç → Uygula. Pano geçmişinden anahtarı kaldırın. Robotics ER 2 Preview, ER 2 Live ve karşılaştırmayı sabit konumda, insansız deney sahnelerinde kullanın.
5. Bir kareyi analiz et ile proje erişimini doğrulayın. 400 istek biçimine veya anahtara, 401/403 izne, 404 model erişimine, 429 kota veya hıza işaret edebilir. Hata halinde otomatik yeniden gönderim yapılmaz. Google kotasını ve proje durumunu kontrol etmeden yeniden başlatmayın.

Yolculukta varsayılan En hızlı ayarı, yanıt tamamlanınca yeni kareyi beklemeden önce hazır kareleri kontrol eder. En son gönderilen kare tekrar gönderilmez. Ayarlar ve geçmiş → Analiz aralığı bölümünden değiştirebilirsiniz. Günlük cihaz sınırı yoktur. Manuel deneylerin hız ve oturum kontrolleri Geliştirici paneli → Deney ayarları bölümündedir. Google API kotası aynı projedeki istekler arasında paylaşılır.

Anahtar cihazda Android Keystore ile korunan AES-GCM şifrelemesiyle saklanır. Ayarlardan Anahtarı sil ile temizleyin. Sızma şüphesinde AI Studio'dan iptal edin. Uygulama faturalandırma durumunu sorgulayamaz. Ücretli proje anahtarıyla aynı çağrı ücret doğurabilir. Yerel sayaç Google kotasını göstermez. Yolculuk ve manuel betimleme aynı şifreli anahtarı kullanır.

Ücretsiz hizmette içerikler ürün geliştirme ve insan incelemesi için kullanılabilir. Önizlemede kadrajı kontrol edin, otomatik analiz boyunca kişileri, plakaları, özel belgeleri ve hassas veriyi kadraj dışında tutun. Gönderilmiş bir istek iptalle geri alınamaz.

## Uygulama içi harita ve rota
Google Haritalar Platformu için [Google Cloud Console](https://console.cloud.google.com/google/maps-apis/start) üzerinden Maps SDK for Android ve Routes API'yi etkinleştirin. Etkin bir faturalandırma hesabı gerekir. Hizmet kullanımı, kota ve fiyatlandırma AI Studio anahtarından ayrıdır.

Geliştirme için ayrı anahtarlar oluşturun; Maps SDK anahtarını Maps SDK for Android ile, Routes anahtarını Routes API ile sınırlandırın. Her anahtarı Android uygulama kimliği `tr.cevre.asistan` ve imzalayan debug sertifikasının SHA-1 parmak iziyle sınırlandırın. `gradlew.bat :app:signingReport` komutu parmak izini gösterir.

Git tarafından yok sayılan `bulut/local.properties` dosyasına iki satır ekleyin:

```properties
MAPS_API_KEY=...
ROUTES_API_KEY=...
```

APK'yı yeniden derleyin. Anahtarları kaynak koduna, sohbetlere veya Git'e eklemeyin. Routes anahtarının uygulama kısıtlarını kabul ettiğini ve farklı paket/sertifika başlıklarıyla istekleri reddettiğini doğrulayın; kabul etmiyorsa güvenli bir sunucu proxy'si gerekir. Bütçe/kota sınırlarını Google Cloud'dan yapılandırın. [SDK kurulumu](https://developers.google.com/maps/documentation/android-sdk/get-api-key) ve [mobil web hizmeti güvenliği](https://developers.google.com/maps/api-security-best-practices).
