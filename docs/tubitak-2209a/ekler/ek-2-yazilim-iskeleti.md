# Ek-2. Yazılım iskeleti ve güvenlik mimarisi

## Modül yapısı

| Modül | Sorumluluk |
|---|---|
| Çekirdek | Saf mantık: modeller, yönlendirme kararı, saat, gecikme istatistiği. Hiçbir modüle bağımlı değil |
| Ses | Konuşma sentezi, konuşma tanıma, önceden kayıtlı kısa uyarı sesleri |
| Algılama | Kamera, tespit, derinlik, çıkarım motoru, risk değerlendirmesi, hat numarası okuma. Ağ erişimi kullanmaz |
| Navigasyon | Rota sağlayıcı arayüzü, konum, durağa yönlendirme |
| Toplu taşıma | Veri kaynağı arayüzü, durak takibi |
| Uygulama | Arayüz, izinler, elle bağımlılık enjeksiyonu, modüller arası koordinasyon |

## Güvenlik için mimari kurallar

1. **Engel uyarısı yolu navigasyondan bağımsızdır.** Algılama, ses çıkışına doğrudan uygulama katmanı üzerinden bağlanır. Harita, rota veya veri servisi çökse bile uyarılar sürer. Algılama modülü ağ erişimi kullanmaz.
2. **Güvenli varsayılan.** Düşük güven, derinlik yokluğu, kamera yokluğu ya da hat gecikmesi durumunda sistem yön önermez, "dur ve çevreyi tara" üretir.
3. **Zamansal tutarlılık.** Tek karelik tespit komuta dönüşmez. Engel, kayan bir pencerede gerekli sayıda karede görülmelidir.
4. **Mesafe uydurulmaz.** Güvenilir değilse mesafe üretilmez (boş değer).
5. **Düşük gecikmeli kritik uyarı.** Önceden kayıtlı kısa ses önce çalar, ayrıntıyı konuşma sentezi sonra söyler. Kritik konuşma, çalan konuşmayı keser.
6. **Açık kararlar arayüz arkasındadır.** Çıkarım motoru, tespit modeli, derinlik sağlayıcı, rota sağlayıcı ve toplu taşıma veri kaynağı arayüzlerin arkasında kalır, seçim tek yerde yapılır. Kayıtlı veriyle kayıttan tekrar oynatma, kare kaynağı arayüzü sayesinde kameraya bağlı kalmadan yapılır.

## Geliştirme durumu (2026-11-10)

| Bileşen | Durum |
|---|---|
| Modül iskeleti, arayüzler, kamera önizleme, konuşma sentezi testi | Hazır |
| Kayıttan tekrar oynatılabilir kare kaynağı, zamansal tutarlılıklı risk değerlendirmesi, uyarı duyuru mantığı, gecikme kaydı | Yazıldı, birim testleri yazıldı. Cihazda henüz ölçülmedi |
| Tespit ve derinlik modelleri | Bağlanmadı. Seçim, ortak test setiyle ölçümden sonra yapılacak |
| Uçtan uca gecikme (kare alımından ses çıkışına) | Henüz ölçülmedi. 250 ms hedefi tasarım hedefidir |
| Durağa yönlendirme, hat numarası okuma, durak takibi | Arayüz düzeyinde. Uygulama proje süresinde yapılacak |
