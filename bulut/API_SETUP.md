# Ücretsiz kapalı geliştirici denemesi

1. Telefonda [Google AI Studio](https://aistudio.google.com/api-keys) sayfasını açın. Google hesabınızla giriş yapın. 18 yaş ve diğer [kullanım koşullarını](https://ai.google.dev/gemini-api/terms) kendiniz inceleyin. Uygun değilseniz devam etmeyin.
2. Ayrı bir proje seçin veya Create project ile oluşturun. Projeler ve faturalandırma ekranından Free tier yazdığını ve bağlı bir faturalandırma hesabı olmadığını kontrol edin. Kart eklemeyin, Set up billing seçmeyin. Ücretsiz erişim görünmüyorsa burada durun.
3. Create API key ile bu projede yeni bir anahtar üretin. [Etkin limitlerden](https://aistudio.google.com/rate-limit) seçtiğiniz modelin kotasını kontrol edin. Anahtarı yalnız telefonunuzda kopyalayın. Sohbete, kaynak koduna veya terminale yazmayın.
4. Ayarlar ve API anahtarı → gizli alana yapıştır → modeli seç → gösterilen onayları oku ve uygunsa işaretle → Uygula. Pano geçmişinden anahtarı kaldırın. Robotics ER 2 Preview, ER 2 Live ve karşılaştırma için sabit konumda, insansız sahne deneyi onayı da gerekir. Bu işlem tek başına istek göndermez.
5. Bir kareyi analiz et ile proje erişimini doğrulayın. 400 istek biçimine veya anahtara, 401/403 izne, 404 model erişimine, 429 kota veya hıza işaret edebilir. Hata halinde otomatik yeniden gönderim yapılmaz. Google kotasını ve proje durumunu kontrol etmeden yeniden başlatmayın.

Geliştirici paneli → Deney ayarları → Dakikada istek ve Günlük istek değerlerini proje kotasını gözeterek ayarlayın. Varsayılan 5/dk ve 40/gün bütün modeller için ortaktır. Live'da her görüntü cihazda bir deneme sayılır. Google'ın bağlantı ve token kotaları farklıdır. Aynı projedeki diğer kullanıcılar da kotadan düşer.

Anahtar yalnız bellekte tutulur. Ayarlardan Anahtarı sil veya uygulamayı zorla durdur ile temizleyin. Sızma şüphesinde AI Studio'dan iptal edin. Uygulama faturalandırma durumunu sorgulayamaz. Ücretli proje anahtarıyla aynı çağrı ücret doğurabilir. Yerel sayaç Google kotasını göstermez.

Ücretsiz hizmette içerikler ürün geliştirme ve insan incelemesi için kullanılabilir. Önizlemede kadrajı kontrol edin, otomatik analiz boyunca kişileri, plakaları, özel belgeleri ve hassas veriyi kadraj dışında tutun. Gönderilmiş bir istek iptalle geri alınamaz.
