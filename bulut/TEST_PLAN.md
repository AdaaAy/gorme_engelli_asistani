# 0.4 kullanım denemesi

1. Geliştirici önce sabit konumda ve elde sabit telefonla 30 sn yerel ölçüm alır. Aynı yerde telefonu yavaşça çevirerek tekrarlar. İki özeti ayrı kaydedin. Değişen, benzer ve eksik pencereleri birlikte raporlayın.
2. Sabit, insansız sahnelerde üç otomatik kare alın. Bir denemede kadraj sabit kalsın, diğerinde yanıt beklenirken kutu çıkarılsın. Önceden beklenen bulguları yazın. Sessiz kalan kareleri de değerlendirin.
3. Katılımcının onayıyla oturarak kısa oturumlar yapın. Gerekirse araştırmacı katılımcının söylediği seçenekleri kaydetsin. Denemeyi değerlendir ile kare başına birden çok etiket seçin. Yeni kişi veya senaryo öncesi ölçümü kaydedip değerlendirmeleri temizleyin.
4. Ses motorunun tamamlanma oranını başlayan bildirimler içinde, geç veya değişmiş kadraj oranını bütün geçerli otomatik yanıtlar içinde hesaplayın. Kullanıcı görüşlerini ve gözlemcinin kaçırılan nesne sayımını ayrı raporlayın. Hatalı API istekleri değerlendirme ekranına girmez, ayrıca sayılmalıdır.
5. Katılımcılı hareket çalışması öncesi kurumun etik ve güvenlik sürecini tamamlayın. Önce ekiple kapalı, engelsiz alanda refakatli, sessiz yerel ölçüm yapın. Bulut/Robotics'i hareket kararlarına dahil etmeyin. Hareket desteği ve durdurma yetkisi katılımcıda kalır.

# Birlikte yapılacak kontroller

1. İzin reddi, izin verme, yerel önizleme ve Türkçe ses. TalkBack ve büyük yazıyla başlat/durdur erişilebilir olmalı.
2. Tek kutu ile gerçek JSON, Türkçe bildirim ve geliştirici paneli. Telefon dönünce eski kutu canlı sahneye taşınmamalı. Otomatikte 8, hızlı tek karede 20, diğer manuel modlarda 45 saniyeden sonra tekrar engellenmeli.
3. Otomatik analizde aynı nesne, nesneyi kaldırma ve yeni engel. Durdur, arka plan ve bağlantı kesintisi sonrasında yeni istek veya geç yanıt sesi olmamalı.
4. Geçersiz anahtar, 429 ve bozuk JSON sonrası anlaşılır hata ve durma. 429 için kotayı tüketmeden test yanıtı kullanın. Varsayılan 12 istek, 120 saniye, günlük 40, dakikada 5 ve değiştirilmiş cihaz sınırlarını kontrol edin.
5. Robotics seçildiğinde ek onay olmadan bulutun etkinleşmediğini doğrulayın. Üç model için sabit kadrajda aynı 15 sahneyi değerlendirin. 45 denemeyi günlük 40 sınırını ve Google kotasını gözeterek farklı günlere yayın. Kutu, sandalye, direk, duba, basamak, kapı, kaldırım, düzensiz yüzey, sarkan nesne, bisiklet, tanımsız nesne, düşük ışık, bulanıklık, kalabalık nesne grubu ve boş sahne. İnsan veya kişisel veri kullanmayın.

Her sahnede beklenen nesne, ilişki, bölge ve kutuyu önceden etiketleyin. Bulunan, kaçırılan ve yanlış bildirilen engelleri ayrı sayın. Eşleşenlerde konum doğruluğu ve kutu kesişim/birleşim oranını hesaplayın. Her model için kareden yanıta ve ses başlangıcına süreleri, eksik sesleri, hata ve iptalleri kaydedin. Karşılaştırma özelliğinde JPEG özetinin eşitliğini, model sürümünü, promptu ve düşünme seviyesini kaydedin. Önce üç REST modelini LOW ile karşılaştırın. Live ölçümlerinde ilk bağlantıyı ve sonraki turları ayırın. Live dahil edilirse 15 sahne için toplam 60 gönderim gerekir.
