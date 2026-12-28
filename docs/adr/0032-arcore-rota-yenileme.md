# 0032 · Sapmada yaya rotasını yenileme

## Sorun

Hedefe yaklaşan ancak hedef işaretinde bitmeyen bir Google yürüyüşünde, tarifin
sona erdiği nokta ile gerçek hedef farklıydı. Bu ayrım varış kararını korurken
sapma halinde yenileme isteğini de engelliyordu. Yenilenen yolun geçişleri ise
ilk yol için yapılan sorgudan alınamıyordu.

## Karar

- Adım'ın mevcut GPS takibi hem ARCore ile yürüyüşte hem de kamera kullanmayan
  yürüyüşte aynı yenileme kararını verir. Hedef seçiminden önce ayar kapatılabilir.
  Rota olmadan yürüyüş ve GPX için otomatik rota isteği yapılmaz.
- Sapma en az dört saniye sürmeli. En az üç ayrı, güncel GPS ölçümünün doğruluk
  yarıçapı en fazla dokuz metre olmalı. Uygulama o anki konumdan yürüyüş
  etabının hedefine, etabı veren Google veya FOSSGIS üzerinden yol ister.
  Otobüs ve aktarma planını kendiliğinden değiştirmez.
- Otomatik istek sürerken kullanıcı geri dönerse yanıt atılır. Konumdan uzak,
  başka hedefe giden veya tam tarifi eksik hale getiren cevap kabul edilmez.
  Başarısızlıkta önceki yol korunur. Yeniden deneme öncesi bekleme sırasıyla
  15, 30 ve 60 saniyedir. Beklemeden sonra sapma yeniden doğrulanır.
- Son yürüyüşte 25–60 m arasında kalan açık bölüm ayrı belirtilir. Çizgiye
  hayalî bağlantı eklenmez, tarifin sonunda varış ilan edilmez. Eksik aktarma
  yollarında durak doğrulaması atlanmaz ve otomatik yenileme açılmaz.
- FOSSGIS seçeneklerinde önce tam yollar değerlendirilir. En kısa yola göre
  en fazla %5 ve 20 m ek yürüyüşle, uç noktaları benzer olan yollar arasından
  daha az dönüş içeren yol seçilir.
- Kabul edilen yeni çizginin geçişleri OpenStreetMap üzerinden yeniden sorgulanır.
  Rota ve geçiş istekleri ayrı arka plan işlerinde çalışır. Engel uyarısının
  ses önceliği ve ARCore yön hesabı korunur.
- Toplu taşımada tek önerinin bütün etapları gösterilir. Ses açıkken mikrofon
  kullanılamasa da ilk soru okunur. Biniş için konum uygunluğu onay anında
  tekrar denetlenir. Durak doğrulaması tek başına araç takibini başlatmaz.

## Doğrulama sınırı

Otomatik testlerde yapay konumlar ve örnek yanıtlar kullanılır.
Canlı hizmetlerle sapma, göğüste taşınan ARCore cihazda yön, ses kesilmesi ve
uyarı gecikmesi sahada ayrıca sınanmalıdır. Model veya mesafe eşiği değişmedi.
