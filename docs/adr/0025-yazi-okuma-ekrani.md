# 0025 — Yazı okuma ekranı

Tarih: 28 Aralık 2026
Durum: Denemede (Can istedi). Gerçek kamerayla denenmedi, main'e alınması tablet denemesine bağlı.

## Karar

- Ana ekranda "Yazı oku" bölümü açılır. Kullanıcı durur, tek fotoğraf çeker, bulunan yazı Türkçe seslendirilir ve büyük
  harflerle gösterilir. Tekrar dinlenebilir veya susturulabilir.
- Yürüyüşten ayrıdır. Bu ekranda derinlik ve engel uyarısı yoktur; açılışta bu söylenir. ARCore olmayan cihazda da çalışır.
- Tanıma ML Kit Latin 16.0.1 ile cihazda yapılır, model APK içindedir. Fotoğraf bellekte kalır, kaydedilmez.
- Kamera akışının 640x480 görüntüsü küçük yazıya yetmediği için yaklaşık 8 MP'lik ayrı fotoğraf çekilir.
- Yazı kadrajın kenarına değiyorsa tabletin hangi yöne kaydırılacağı söylenir ve dokunmadan en çok iki kez yeniden çekilir.
  "Beklemeden oku" eldeki metni hemen okur. Yeni fotoğrafta yazı yoksa önceki metin okunur (0.14.1).
- Büyük harfli kelimeler harf harf söylenmesin diye yalnız seslendirmede küçük harfe çevrilir; KDV gibi ünlüsüz kısaltmalar kalır.
  İngilizce bloklar, motorda çevrimdışı İngilizce ses varsa onunla okunur (0.14.1).
- Uygulama ekrandaki metni düzeltmez veya tamamlamaz. Önemli bilgilerin birine de sorulması ekranda yazar.

## Sınırlar

- El yazısı desteklenmez: ilk tablet denemesinde defter okunamadı (Can, 28 Aralık).
- Doğruluk ölçülmedi. El yazısı, eğik, parlak veya çok küçük yazı yanlış okunabilir.
- ML Kit görüntüyü göndermez, ama Google'a kullanım ve performans ölçümleri gönderebilir.
- Yürürken kendiliğinden okuma yok: ARCore kamerayı kullanır, görüntü bulanıklaşır ve sözler "Dur" ile karışabilir.
- ESHOT hat numarası okuma yine kapsam dışıdır (ADR 0013). Bu ekran hat numarası aramaz.
