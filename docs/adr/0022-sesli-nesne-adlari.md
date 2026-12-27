# 0022 — Yürürken nesne adları: ad YOLO'dan, uzaklık ARCore'dan

Tarih: 27 Aralık 2026. Durum: kabul edildi (ekip kararı). Bip kuralı insan için ADR 0023 ile değişti.
ADR 0012'nin "ayrı nesne modeli yok" kararına ve ADR 0018'in "yalnız gösterim" sınırına istisna getirir.

## Bağlam

Danışmanın web demosu nesneleri adıyla söylüyor, uzaklığı ise kutunun boyundan tahmin ediyor. Bizim uygulama uzaklığı
ARCore ile ölçüyor, ama neyin önde olduğunu söylemiyordu. İkisi birbirini tamamlıyor.

## Karar (Adım Lab 0.11.0)

- **Ad:** Hazır YOLO26n (COCO, 320 × 320), yürüyüş sırasında ayrı bir iş parçacığında çalışır. İki çekirdek kullanır ve
  zamanın en çok üçte birinde çalışır. Güven eşiği 0,40; nesne son beş görüntünün en az üçünde görülmelidir.
- **Uzaklık:** Kutunun orta bölgesine düşen ARCore noktalarının en yakın toplu grubu. "Hemen önünde" yalnız bu ölçüm
  2,5 m veya altındaysa söylenir. Ölçüm yoksa ad söylenir, yakınlık söylenmez.
- **Boydan tahmin:** Yalnız adın söylenmeye değer olup olmadığını (önde 5 m, yanda 2 m) ve taşıtın yaklaşıp yaklaşmadığını
  belirler. Sayı veya yakınlık olarak söylenmez. Yaklaşma hızından kullanıcının kendi hareketi çıkarılır.
- **Cümleler:** "Önünde insan var", "Hemen önünde bir insan ve bir sandalye var", "Solunda araba var",
  "Dikkat, sağdan otobüs yaklaşıyor". Aynı nesne önde 10 sn, yanda 20 sn yinelenmez.
- **Öncelik:** Bip, "Dur", zemin uyarısı ve dönüş tarifi önce gelir. Adlar yalnız ölçüm sürerken ve sessizlikte söylenir,
  bip onları keser. Zemin uyarısı ve dönüş tarifi de süren bir ad cümlesinin bitmesini beklemez. Bip ve "Dur" nesne modelini okumaz; kuralları ve eşikleri değişmedi.
- **"Çevremi anlat":** Yürüyüş ekranında "Bitir" üstündeki alana dokununca önü, solu ve sağı anlatır. Trafik ışığı yalnız
  burada geçer ve rengi söylenmez. "Dur levhası" bilerek yoktur, çünkü adı "Dur" komutuyla karışır.
- **Ses:** Yüklü en kaliteli çevrimdışı Türkçe ses seçilir. Ayarlara konuşma hızı ve "Nesne adları" anahtarı eklendi.
- Demonun kodu veya model dosyaları alınmadı. Model depoda değildir; dosya yoksa özellik görünmez.

## Sınırlar

- Tablette ölçülmedi. Zemin modelinin hızı, uyarı gecikmesi ve ısınma nesne modeli açıkken yeniden ölçülmelidir (`objects.csv`, `frames.csv`).
- ARCore derinliği hareketsiz sahne varsayar. Yürüyen insanın veya giden taşıtın ölçümü yanlış ya da eksik olabilir.
- Direk, ağaç, duba, merdiven ve bordür bu modelin sınıflarında yoktur. Direk yine yalnız bip ile haber verilir.
- Tanınan nesne olmaması yolun boş olduğunu göstermez; uygulama bunu hiçbir yerde ima etmez.
- YOLO26n ağırlığı AGPL-3.0 lisanslıdır (ADR 0018).
