# 0021 — Kullanıcı arayüzü: kılavuz taşı

Tarih: 27 Aralık 2026. Durum: kabul edildi; görme engelli kullanıcıyla denenmedi.

## Bağlam

Ana ekran model adları, araştırma araçları ve altı ayrı seçenek gösteriyordu. Yürürken ekranda gözlemci düğmeleri ve
ölçümler vardı. Bu düzen ekip için uygundu, görme engelli veya az gören bir kullanıcı için değildi.

## Karar (Adım Lab 0.10.0)

- **Görünüm:** Ekran bir hissedilebilir yüzey taşıdır. Çubuk yol gösterir, nokta uyarır. Sarı (#FFC400), siyah (#111111) ve
  siyah üstünde beyaz yazı kullanılır. Durum yalnız renkle verilmez; her durumun ayrı sözcüğü ve deseni vardır.
- **Ana ekran:** Üç tam genişlik alan: "Yürü", "Hedefe git", "Ayarlar". ARCore yoksa "Yürü" ve "Hedefe git" sunulmaz, nedeni yazar.
- **Onay:** Sınırlar ilk açılışta dört adımda okunur ve bir kez kabul edilir. Her başlatmadaki onay penceresi kalktı; aynı
  metinler Ayarlar → "Sesler ve tutuş" içinde kalır. Araştırma denemelerinin kendi onayları sürer.
- **Yürürken:** Bütün ekran sesi üreten durumu gösterir: "Bekle", "Ölçüyorum", "Engel yakın", "Dur", "Göremiyorum".
  "Ölçüyorum" deseni içi boş çizgidir, çünkü dolu çubuk "yürü" anlamına gelir. "Yol açık" veya "temiz" hiçbir yerde yazmaz.
- **Bitirme:** "Bitir" iki dokunuş ister, geri tuşu da öyle. Bilerek bitirmek sessiz olduğu için (ADR 0017) tek yanlış
  dokunuş uyarıları fark edilmeden kapatabilirdi. İkinci dokunuşa kadar uyarılar sürer.
- **Araştırma ekranları** Ayarlar → "Geliştirici araçları" altına taşındı. "Gözlemci ekranı" seçeneği eski işaret düğmelerini geri getirir.

Bip, "Dur", zemin, rota ve kapanış kuralları, eşikler, modeller ve kayıt biçimi değişmedi.

## Sınırlar

- Görme engelli kullanıcıyla ve TalkBack açıkken gerçek cihazda denenmedi.
- Uygulamanın söylediği cümleler TalkBack'e ayrıca duyurulmaz; konuşma kapalıysa kullanıcı ekrana dokunup okutmalıdır.
- Yazı tipi cihazın kendi yazı tipidir.
