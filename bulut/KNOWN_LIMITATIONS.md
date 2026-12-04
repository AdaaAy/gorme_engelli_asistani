# Bilinen sınırlar

- Tek karede ince direk, cam, sarkan dal ve çukur kaçabilir. Bir nesnenin bildirilmemesi yolun açık olduğunu göstermez. Sol/sağ kareye göredir. Mesafe, hareket, güvenilirlik yüzdesi veya geçiş kararı üretilmez.
- Sözcük filtresi her sakıncalı cümleyi engelleyemez. Betimleme ve soru yanıtları hatalı olabilir. Kutu ve belirsizlik model tahminidir. İsim veya bölge değişince tekrar bastırma şaşabilir. Aynı bölgede aynı isimli iki nesne birleşebilir.
- Analizler arasında kör süreler bulunur. Moda göre 8, 20 veya 45 saniyelik eşik uzun bir cümleyi kesebilir. Yeni ses önceki sesi keser. Çevrimdışı Türkçe TTS paketi gereklidir. TalkBack ile eşzamanlı kullanım henüz doğrulanmadı.
- Anahtar debug uygulamasının belleğindedir. Klavye, pano ve hata ayıklama erişimi risk taşır. Üretim için sağlayıcı destekli uygulama doğrulaması veya kimlik doğrulamalı aracı ve sunucu tarafı kota gerekir.
- Kişisel veri otomatik maskelenmez. Cihaz sayacı veri temizlenerek sıfırlanabilir. Gerçek Google kotasını ve faturalandırmayı ölçemez. Görüntü ve ölçümler kalıcı rapor olarak kaydedilmez.
- Sesli soru, ayrı OCR, YOLOE, fiziksel nesne takibi, derinlik, segmentasyon ve navigasyon yoktur. Çevrimdışı sahne analizi yapılmaz.
- Live deneysel. Metin biçimi veya kare kodu tutmazsa oturum durur. Eşleşen kod, modelin önceki karelerden etkilenmediğini kanıtlamaz. Live kurulumları ve tokenlar cihazın görüntü sayacından ayrı Google limitlerine tabi olabilir.
- Yanlış veya eksik kutu/nokta çizilmez. Ham metni inceleme yalnız kabul edilen sonuçlar içindir. Yazı okuma modunda güvenlik sözcüğü filtresi masum bir tabela metnini de reddedebilir.
- Karşılaştırma sabit sırayla yapılır. Bağlantı ısınması, farklı düşünme ayarları ve model rastlantısallığı tek örneğin sonuçlarını etkiler. Otomatik hesaplanan doğruluk veya maliyet raporu yoktur.
