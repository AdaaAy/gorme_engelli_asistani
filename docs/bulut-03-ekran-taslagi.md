# Bulut 03 — ana ekran ve aktif yolculuk taslağı

16 Aralık 2026 · Planın 17 Aralık satırı / 2. adım · Taslak v1.

[Etkileşimli taslağı aç](taslaklar/bulut-03-ekranlar.html).
Dosya doğrudan tarayıcıda açılır; kurulum, sunucu veya ağ bağlantısı gerekmez.
Örnek ekran seçicisi tasarım incelemesine aittir, uygulamada bulunmayacak.

Bu adım ekran hiyerarşisini ve durum metinlerini önerir. Android ekranı,
izinler, kamera, ses, bulut ve Haritalar davranışı değiştirilmedi.

## Ana ekran

Sıra: uygulama adı → hedef sorusu → ana eylem → yazılı hedef → ulaşım şekli
→ buluta görüntü aktarımı açıklaması → Ayarlar ve geçmiş.

- Hedef boşken tek vurgulu eylem **Hedefi söyle**.
- Hedef yazılınca veya örnek sesli sonuç seçilince aynı eylem **Yolculuğu başlat** olur.
- Yazılı hedef alanı sürekli görünür; ses tanıma çalışmasa da giriş yolu bulunur.
- Hedef düzeltilerek değiştirilebilir. Taslak sesli giriş penceresi Vazgeç ve Escape ile kapanır.
- Model seçimi ve Deneme kayıtları için Ayarlar ve geçmiş altında erişim önerilir.
  Alt ekranların ayrıntılı tasarımı 24 Aralık işidir; taslak düğmesi yalnız açıklama gösterir.
- Buluta kamera görüntüsü aktarımı başlatmadan önce açıkça görünür.

Sesli giriş düğmesi bu önizlemede mikrofonu açmaz. Örnek hedef kullanır.
Gerçek tanıma sonucu için onay, tekrar ve iptal akışı 20 Aralık işinde ele alınacak.

## Aktif yolculuk

Sıra: ekran başlığı → hedef/ulaşım özeti → betimleme durumu → ana eylem
→ Haritalar'a dön → Bu anı işaretle → Yolculuğu bitir.
Ana ekranın düzenlenebilir alanları aktif yolculukta gösterilmez.

| Durum | Kullanıcı metni | Ana eylem |
| --- | --- | --- |
| Hazırlık (uygulama için öneri) | Kamera hazırlanıyor | Yolculuk başladıktan sonra Bitir erişilebilir; hazır olmadan duraklat gösterilmez. |
| Etkin / yanıt bekliyor | Betimleme etkin · Görüntü yanıtı bekleniyor | Betimlemeyi duraklat |
| Duraklatılmış | Betimleme duraklatıldı · Çevre betimlemesine ara verildi | Betimlemeyi sürdür |
| Bağlantı yok | Bağlantı bekleniyor · Güncel betimleme alınamıyor | Betimlemeyi duraklat |
| Bitiş | Ana ekrana dönülür, Yolculuk bitti bilgisi verilir. | Hedef durumuna göre ana eylem |

Taslak, başlangıç ekranı dışında üç yolculuk durumunu gösterir. Kamera/izin,
kota, ses hazırlığı ve diğer hata ayrıntıları 21–23 Aralık uygulama işlerine kalır.
Etkin etiketi yalnız analiz sürecini anlatır; çevrenin güvenli olduğu anlamına gelmez.
Yanıt beklenirken veya bağlantı yokken örnek bir çevre yorumu gösterilmez.
Duraklatıldığında işaretleme gizlenir; Haritalar ve Bitir erişilebilir kalır.
Haritalar'ın navigasyonu bağımsızdır, yolculuk bitince ayrıca sonlandırılır.

## Görsel düzen ve erişilebilirlik önerisi

Koyu lacivert zemin, açık metin ve nane yeşili tek ana eylem; bekleme ve
duraklatma durumlarında metinle birlikte sarı vurgu kullanılır. Durum anlamı
renge bağlı değildir. Bitir düğmesi yazıyla belirtilir, yalnız simge kullanılmaz.

Android uygulaması için başlık 32 sp, gövde 18 sp, ana eylem 22 sp başlangıç
ölçüleridir. Ana düğme en az 72 dp, diğer etkileşimler en az 56 dp olmalı;
büyük yazıda içerikle büyümeli. Tek sütun kaydırılabilir, sabit yükseklikli
kart veya içeriği örten alt eylem çubuğu önerilmez.

Taslak HTML'de etiketli alanlar, yerel düğmeler, görünür klavye odağı,
gizlenen ekranın odak sırasından çıkarılması ve nazik durum bildirimleri var.
Yolculuğa geçerken başlığa odak taşınır; duraklatma/sürdürmede düğmede kalır.
HTML CSS pikselleri Android dp/sp veya TalkBack davranışının doğrulaması değildir.

## Doğrulama ve devam

- HTML yapısı (benzersiz kimlikler, etiket/başlık referansları, düğme türleri) ve gömülü JavaScript sözdizimi yerel olarak kontrol edildi.
- Uygulama kodu değişmedi; Android derlemesi ve 59 test bu adımda tekrar çalıştırılmadı.
- Tarayıcıda görsel/etkileşimli doğrulama, yüzde 200 yazı, dar ekran ve ekran okuyucu denemeleri bekliyor.
- POCO/TalkBack ve duyulabilir ses doğrulaması bekliyor. Gerçek mikrofon veya bulut denemesi yapılmadı.
- 18 Aralık: renk, tipografi ve düğme ölçülerini ortaklaştır. 19 Aralık: ana ekranı uygula.
  21 Aralık: aktif yolculuğu mevcut `JourneyState` ve hizmet eylemlerine bağla.

Bu taslak yeni bir mimari karar veya güvenlik/performans ölçümü içermez.
Kaynak ekran `bulut/app/src/main/java/tr/cevre/JourneyActivity.kt`, durum
ve eylemler `JourneyService.kt` içindedir.
