# ADR 0002: Toplu taşıma verisi ve iniş takibi, canlı veri tamamlayıcı olarak

- **Durum:** Kapsam dışı, yerine geçti: [0013](0013-eshot-kapsam-disi.md). Önceki durum: Önerildi (çoklu hat/saat ölçümü ve telefon GPS doğruluğu ölçümü sonrası "Kabul edildi"ye çevrilecek)
- **Tarih:** 2026-10-31
- **Karar verenler:** Proje ekibi (2 kişi)

## Bağlam

ESHOT modu üç iş yapar: hat numarasını okumak, durak takibi yapmak, sesli iniş teyidi vermek.
Durak takibi için konum ve durak bilgisi gerekiyor. Veri kaynağı olarak İzmir Büyükşehir
Belediyesi açık veri portalı (`acikveri.bizizmir.com`) incelendi.

**Portalda bulunanlar (okundu):**

- Statik veri: ESHOT otobüs GTFS dosyası (düzensiz güncelleniyor, veri seti son değişiklik
  2026-04-03), hat listesi (günlük), durak listesi (günde iki kez), hat güzergâhı koordinatları,
  hareket saatleri.
- Canlı veri: üç JSON servisi (`openapi.izmir.bel.tr/api/iztek/...`): hatta ait otobüslerin anlık
  konumu, durağa yaklaşan otobüsler, hattın durağa yaklaşan otobüsleri. Servis dokümanına göre
  anonim erişiliyor.
- Lisans: portal lisansı CC BY 4.0 tabanlı, ticari kullanıma ve ürüne katmaya izin veriyor, atıf
  zorunlu, verinin sürekliliği garanti edilmiyor. Veri setinin meta verisi "açık değil"
  (`isopen: false`) işaretli, lisans sayfasıyla çelişiyor. **Netleştirilmeli.**

**Canlı servislerde ölçülenler (2026-10-31, hat 446, birkaç durak, ~65 sn izleme):**

- Üç servis de HTTP 200 döndü. Yanıt süresi çoğunlukla 0,4–0,6 sn, bir istekte 1,4 sn.
- Yanıtta zaman damgası yok. Verinin yaşı anlaşılamıyor.
- 7 aracın konumu 65 sn boyunca izlendi. Her istekte en çok 1 araç değişti, yani araç başına
  kabaca dakikada bir güncelleme olabilir (kaba tahmin: bazı araçlar duruyor olabilir).
  Şehir içi otobüsün ~10 m/sn ilerlediği varsayılırsa dakikalık gecikme yüzlerce metre sapma
  demektir. Bu, bir durak aralığıyla kıyaslanabilir büyüklüktedir.
- Aynı yanıtta iki otobüs kimliği (11220 ve 11361) farklı konumlarla iki kez göründü.
- Koordinatlar metin olarak ve virgül ondalıkla geliyor (`"27,18776667"`).
- Canlı servislerde hız, tahmini varış süresi ve kalite göstergesi yok. Yalnızca "kalan durak sayısı"
  var.

Sınır: tek hat, tek zaman penceresi, hafta sonu öğleden sonra. Sonuçlar genellenemez.

Kısıtlar (CLAUDE.md'den):

1. Güvenli varsayılan: emin değilsek yön önerilmez, kullanıcı bilgilendirilir.
2. Harita, rota ve ESHOT verisi internet kullanabilir, ama bağlantı kesilmesi kritik uyarıları
   durdurmamalı.
3. Performans veya doğruluk iddiası ancak ölçümle yapılır.

## Seçenekler

### A) İniş takibini canlı otobüs konumuna dayandırmak
- (+) Telefon GPS'i yetersiz kaldığında (tünel, yüksek bina) ikinci kaynak olur.
- (−) Konum seyrek güncelleniyor. İniş durağına yaklaşmayı geç bildirebilir.
- (−) Zaman damgası olmadığı için bayat konum "güncel" sanılabilir.
- (−) Kullanıcının hangi otobüste olduğu servisten bilinmiyor. Eşleştirme gerekir ve bu da hata
  kaynağı olur.
- (−) Sağlayıcı sürekliliği garanti etmiyor. Bağlantı kesilirse iniş takibi de durur.

### B) İniş takibini telefon GPS'i + statik veriyle yapmak, canlı veriyi tamamlayıcı kullanmak
- (+) Telefonun kendi konumu en güncel kaynak. Hat güzergâhı ve durak koordinatları statik
  veriden gelir ve cihazda önbelleğe alınabilir. Bağlantı kesilmesi iniş uyarısını bozmaz.
- (+) Canlı veri, **durakta beklerken** değer katar: hangi hat yaklaşıyor, kaç durak kaldı.
  Hat numarası okumayı tamamlar ve doğrular.
- (−) Telefon GPS'inin otobüs içindeki doğruluğu bilinmiyor (tünel, yüksek bina, cam yansıması).
  Ölçülmeli.
- (−) Statik veri düzensiz güncelleniyor. Hat değişikliklerinden kaynaklı sapma olabilir.

### C) Yalnızca statik tarife (canlı veri yok)
- Yedek olarak tutulur. Gecikmeleri hiç yansıtmadığı için birincil çözüm olamaz.

## Karar

- **Birincil:** B. İniş takibi telefon GPS'i, durak listesi ve hat güzergâhıyla yapılır. Canlı
  veri tamamlayıcıdır ve tek başına iniş bildirimi üretmez.
- Canlı veri kullanılırken bayatlık korunur: istemci kendi istek zamanını kaydeder, belirlenen
  süreden eski veriyi "güvenilmez" sayar, tekrarlı otobüs kimliklerinde en yeni kaydı seçer
  veya kaydı reddeder.
- Güvenilir iniş bildirimi üretilemiyorsa (GPS yok, güzergâh eşleşmiyor), sistem bunu kullanıcıya
  sesli bildirir. Güvenilmez bir "ineceğin durak" bildirimi üretmez.
- Veri kaynağı `TransitDataSource` arayüzünün arkasında kalır. Uygulama seçimi yalnızca
  `AppContainer`'da yapılır. Canlı ve statik kaynaklar ayrı uygulamalardır.
- Atıf: lisans gereği kaynak ve lisans uygulamada belirtilir.

## Sonuçlar

- Durak takibinin doğruluğu artık telefon GPS'ine bağlı. Bu ayrı bir risk kalemi olarak
  takip edilecek.
- Statik veri (durak, güzergâh) cihaza önbelleğe alınacak. Güncelleme politikası ayrıca
  belirlenecek.
- Canlı veri istemcisi: virgüllü koordinatları ayrıştırmalı, tekrarlı kimliği yönetmeli, istek
  zamanını kaydetmeli.
- Benchmark'taki "durak hatası" metriği (erken/geç bildirilen durak sayısı) iniş bildirimini
  doğrudan ölçer. Canlı veri açıkken ve kapalıyken ayrı raporlanmalı.

## Doğrulama planı (bu ADR'yi "Kabul edildi" yapmak için)

| Ölçüt | Hedef | Nasıl |
|---|---|---|
| Canlı konum güncelleme sıklığı | Araç başına gerçek aralık raporlanır | Birden fazla hat, yoğun/sakin saat, en az bir hafta içi ve bir hafta sonu izleme |
| Tekrarlı kimlik oranı | Raporlanır, istemci bunu yönetir | Aynı izleme kayıtları |
| Telefon GPS doğruluğu (otobüs içi) | Belirlenecek | Gerçek hat yolculuğunda kayıt, şerit metre yerine bilinen durak koordinatları |
| İniş durağı bildirimi | Bir durak önceden, geç bildirim < %5 (H2) | Gerçek hat yolculuğu kaydı |
| Bağlantı kesilmesi | İniş bildirimi bozulmaz, kesilme kullanıcıya bildirilir | Uçak modu testi |

## Açık sorular

- Lisans: `isopen: false` meta verisi ile CC BY 4.0 metni arasındaki çelişki nasıl çözülür?
  (Portal iletişimine sorulacak.)
- Canlı servisler için kullanım kotası veya hız sınırı var mı? Belgelenmemiş.
- Başka şehirler eklenirse (kapsam dışı ama arayüz hazır), veri biçimi ortak mı olur?
- Telefon GPS'i yetersiz kaldığı durumlarda (tünel) canlı veri ne zaman devreye girmeli?
