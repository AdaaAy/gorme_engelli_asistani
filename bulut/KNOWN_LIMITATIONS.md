# Bilinen sınırlar

- Tek karede ince direk, cam, sarkan dal ve çukur kaçabilir. Bir nesnenin bildirilmemesi yolun açık olduğunu göstermez. Sol/sağ kareye göredir. Mesafe, hareket, güvenilirlik yüzdesi veya geçiş kararı üretilmez.
- Sözcük filtresi her sakıncalı cümleyi engelleyemez. Betimleme ve soru yanıtları hatalı olabilir. Kutu ve belirsizlik model tahminidir. İsim veya bölge değişince tekrar bastırma şaşabilir. Aynı bölgede aynı isimli iki nesne birleşebilir.
- Analizler arasında kör süreler bulunur. Başlamış cümle sırasında sahne değişebilir. Parlaklık ölçümü ışık veya kamera sallanmasından etkilenir. İnce, düşük kontrastlı ya da kısa süreli engeller kaçabilir. Kadraj benzerliği fiziksel güvenlik göstermez. Yeni ses önceki sesi keser. Çevrimdışı Türkçe TTS paketi gereklidir. TalkBack ile eşzamanlı kullanım henüz doğrulanmadı.
- Kaydedilen API anahtarı, Android Keystore tarafından tutulan şifreleme anahtarıyla AES-GCM kullanılarak cihazda saklanır. İstek hazırlanırken uygulama belleğinde çözülür. Klavye, pano ve hata ayıklama erişimi risk taşır.
- Kişisel veri otomatik maskelenmez. Cihaz sayacı veri temizlenerek sıfırlanabilir. Gerçek Google kotasını ve faturalandırmayı ölçemez. Görüntü ve ölçümler kalıcı rapor olarak kaydedilmez.
- Navigasyon için Google Haritalar açılır. Kamera modeli rota çizgisini görmez ve bir nesnenin planlanan rota üzerinde bulunduğunu doğrulayamaz. Çevre betimlemesi ağ bağlantısı gerektirir. Modelin yanıtı gecikirse yürürken uzun sessiz aralıklar oluşabilir.
- Live deneysel. Metin biçimi veya kare kodu tutmazsa oturum durur. Eşleşen kod, modelin önceki karelerden etkilenmediğini kanıtlamaz. Live kurulumları ve tokenlar cihazın görüntü sayacından ayrı Google limitlerine tabi olabilir.
- Yanlış veya eksik kutu/nokta çizilmez. Ham metni inceleme yalnız kabul edilen sonuçlar içindir. Yazı okuma modunda güvenlik sözcüğü filtresi masum bir tabela metnini de reddedebilir.
- Karşılaştırma sabit sırayla yapılır. Bağlantı ısınması, farklı düşünme ayarları ve model rastlantısallığı tek örneğin sonuçlarını etkiler. Otomatik hesaplanan doğruluk veya maliyet raporu yoktur.
