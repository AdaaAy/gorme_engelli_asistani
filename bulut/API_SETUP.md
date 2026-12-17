# Ücretsiz kapalı geliştirici denemesi

1. Telefonda [Google AI Studio](https://aistudio.google.com/api-keys) sayfasını açın. Google hesabınızla giriş yapın. 18 yaş ve diğer [kullanım koşullarını](https://ai.google.dev/gemini-api/terms) kendiniz inceleyin. Uygun değilseniz devam etmeyin.
2. Ayrı bir proje seçin veya Create project ile oluşturun. Projeler ve faturalandırma ekranından Free tier yazdığını ve bağlı bir faturalandırma hesabı olmadığını kontrol edin. Kart eklemeyin, Set up billing seçmeyin. Ücretsiz erişim görünmüyorsa burada durun.
3. Create API key ile bu projede yeni bir anahtar üretin. [Etkin limitlerden](https://aistudio.google.com/rate-limit) seçtiğiniz modelin kotasını kontrol edin. Anahtarı yalnız telefonunuzda kopyalayın. Sohbete, kaynak koduna veya terminale yazmayın.
4. Ayarlar ve geçmiş → Manuel betimleme → Ayarlar ve API anahtarı → gizli alana yapıştır → modeli seç → Uygula. Pano geçmişinden anahtarı kaldırın. Robotics ER 2 Preview, ER 2 Live ve karşılaştırmayı sabit konumda, insansız deney sahnelerinde kullanın.
5. Bir kareyi analiz et ile proje erişimini doğrulayın. 400 istek biçimine veya anahtara, 401/403 izne, 404 model erişimine, 429 kota veya hıza işaret edebilir. Hata halinde otomatik yeniden gönderim yapılmaz. Google kotasını ve proje durumunu kontrol etmeden yeniden başlatmayın.

Yolculuk ve video denemesinde **En hızlı** ayarı, önceki isteğin bitmesini ve bilinen Google sınırını gözetir. Her istekte en yeni kare çifti seçilir. Yerel günlük yolculuk sınırı yoktur. Manuel deneylerin hız ve oturum kontrolleri Geliştirici paneli → Deney ayarları bölümündedir.

Google hız sınırı bildirdiğinde uygulama sunucunun bekleme süresini dikkate alır. Dakikadaki istek sayısı (RPM) verilirse seçili model için saklanır. Dakikadaki token sayısı ayrı bir ölçüdür. Bu durumda uygulama RPM uydurmadan geçici olarak yavaşlar. Günlük kota dolduysa ya da limit sıfırsa otomatik denemeler durur. Kayıtlarda hata kodu, kota sınıfı, varsa süre ve sayısal sınır görünür. Ham hata metni saklanmaz.

Projenin hızını [Google AI Studio](https://aistudio.google.com/rate-limit) üzerinden kontrol edin. [Google'ın kota açıklamasına](https://aistudio.google.com/docs/rate-limits) göre aynı projedeki anahtarlar sınırları paylaşır. Erişim düzeyiniz değişirse **Ayarlar ve geçmiş → Analiz aralığı → Google kotası** içinden ilgili modelin RPM değerini güncelleyin veya **Yeniden öğren** seçin. Yeni anahtar kaydedildiğinde öğrenilen sayısal sınırlar temizlenir.

Anahtar cihazda Android Keystore ile korunan AES-GCM şifrelemesiyle saklanır. Ayarlardan Anahtarı sil ile temizleyin. Sızma şüphesinde AI Studio'dan iptal edin. Uygulama faturalandırma durumunu sorgulayamaz. Ücretli proje anahtarıyla aynı çağrı ücret doğurabilir. Yerel sayaç Google kotasını göstermez. Yolculuk ve manuel betimleme aynı şifreli anahtarı kullanır.

Ücretsiz hizmette içerikler ürün geliştirme ve insan incelemesi için kullanılabilir. Önizlemede kadrajı kontrol edin, otomatik analiz boyunca kişileri, plakaları, özel belgeleri ve hassas veriyi kadraj dışında tutun. Gönderilmiş bir istek iptalle geri alınamaz.
