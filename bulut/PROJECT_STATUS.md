# Durum • 18 Aralık 2026

Uygulama içi gerçek harita, Routes API rota önizleme ve GPS tabanlı Türkçe adım anonsları geliştirildi. Kamera servisi bağımsızdır. Google Cloud anahtarlarıyla emülatörde gerçek harita/yaya güzergâhı ve Galaxy Tab A9+ üzerinde canlı toplu taşıma önizlemesi doğrulandı. Kamera isteği Gemini anahtarıyla reddedildi. Galaxy Tab A9+ üzerinde canlı Routes API adımının simüle GPS konumlarıyla Türkçe TTS tamamlaması bağımsız olarak doğrulandı; gerçek GPS hareketi ve eş zamanlı canlı Gemini analizi bekliyor. [Kurulum](API_SETUP.md).

## 13 Aralık 2026

0.11.0 POCO X6 Pro'ya kuruldu. Açılış, ayarlar, deneme geçmişi ve kamera karelerinin paketlenmesi cihazda doğrulandı. Yürüyüş, örnek video ve galeri videosu aynı görüntü çifti, bulut isteği ve ses yönetimini kullanır. Tekrar kararı sesin tamamlanmasına bağlıdır. Süresi dolan istekler ve kesintiye uğrayan uyarılar kaydedilir. Android bildirim erişimi verilirse kısa süreli Haritalar adımı kullanılabilir. [Deneme rehberi](TEST_PLAN.md) · [Test raporu](TEST_RESULTS.md)

## 9 Aralık 2026

0.10.1 sürümünde kullanıcı hedefi, ulaşım biçimini ve bulut modelini seçerek yolculuğu başlatır. Google Haritalar rotayı ve sesli tarifi sağlar. Çevre Asistanı kamera servisi üzerinden önceki ve güncel kareyi modele gönderir, geçiş alanını etkileyen yeni bulguları Türkçe seslendirebilir. Kamera akışı kesildiğinde bekleyen yorum geçerliliğini kaybeder. Manuel betimleme ayarlardan açılabilir. [Cihaz gözlemi ve otomatik test sonuçları](TEST_RESULTS.md)

## 3 Aralık 2026

Başlangıçta bu klasörde yalnız boş Git deposu vardı. Android, YOLO/YOLOE, navigasyon, derinlik veya test materyali bulunamadı. Önceki çalışmalar silinmedi.

Yeni Kotlin uygulaması, CameraX, üç REST model seçeneği (Flash-Lite, Flash ve standart Robotics ER 2 Preview), periyodik ve tekil analiz, Türkçe ses, titreşim, açıklama, yazılı soru, bildirim kuralları ve geliştirici paneli yazıldı. Hazır modeller kullanıldı. Yerel önceliklendirme, tekrar ve zaman yönetimi bu projede geliştirildi.

0.3 güncellemesinde deneysel Live, ayrı nokta tahmini, kameradan/galeriden ortak JPEG karşılaştırması, değişime duyarlı bildirimler ve deney ayarları eklendi. [Denetim](AUDIT_0.2.md) ve [doğrulama](TEST_RESULTS.md) kayıtları hazır. P0'ın cihaz ve kimlik doğrulamalı API kabulü açık. İlk adım, POCO üzerinde tek kareyle uçtan uca doğrulama. Yeni modeller veya navigasyon bundan sonra değerlendirilecek.
