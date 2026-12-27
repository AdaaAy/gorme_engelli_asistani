# 0023 — Yürüyen insan için bip, "sol önünde / sağ önünde" ve kameralı yürüyüş

Tarih: 27 Aralık 2026. Durum: kabul edildi (ekip kararı); 0.12.0 tablette kısa denendi, 0.12.1 denenmedi.
ADR 0022'nin "bip ve 'Dur' nesne modelini okumaz" kuralını yalnız insan için değiştirir.

## Bağlam

0.11.0'ın tablet denemesinde (27 Aralık, 18 oturum) şunlar görüldü:

- Kullanıcıya doğru yürüyen kişi üç kayıtta bip almadı. Kutu kesintisiz görülmüştü ve boydan tahmin 0,5–0,6 m'ye indi.
  ARCore aynı anda 3,7–5 m okudu, çünkü derinliği hareketsiz sahne varsayar. Uygulama engeli "yok" saydı (false-safe).
- Yürüyüş şeridine değen her nesne "önünde" sayıldığı için sandalyenin yanı söylenmedi. Bip çalarken ad hiç söylenmiyordu.
- "Veri güvenilir değil" cümlesi ortanca 4 saniyede bir yinelendi.

## Karar (Adım Lab 0.12.0)

- **Yürüyen insan:** Şeritteki insan kutusu boydan tahminle 1,8 m içindeyse bip, 1,2 m içindeyse "Dur" gelir. Art arda iki
  görüntü, 0,50 güven ve görüntünün en az %40'ı kadar boy gerekir. Tahmin yalnız uyarı **ekler**: insan görülmemesi uyarıyı
  bitirmez, önlemez ve temiz anlamına gelmez. Tahmin edilen uzaklık söylenmez ve ekranda gösterilmez.
- Şeritte yaklaşan insan 6 m'den itibaren "Dikkat, karşıdan insan yaklaşıyor" ile haber verilir. Derinliğin göremediği
  yakın insan için "Dikkat, önünde insan var" denir. İkisi derinlik yokken de söylenir ve kısa bir tonla başlar.
- Boydan tahminin 1,5 katından uzak ölçüm insanda atılır, çünkü büyük olasılıkla arkadaki duvardır.
- İnsan 4 m'den yakınken nesne modeli daha sık çalışır (cihaz ısınmadıkça; sınır için 0.12.1 ekine bakın).
- "Nesne adları" kapalı olsa da model çalışır ve insan için bip verir. Model durursa bunun sonucu söylenir.
- **Yan:** Şeritte ortadan 20 cm'den fazla kayan nesne "sol önünde" veya "sağ önünde" diye söylenir. Bip çalarken yakın
  nesnenin adı ve yanı bir kez bipin altında söylenir. "Çevremi anlat" bip sırasında da yanıt verir. Kaçınma yönü verilmez.
- **Göremiyorum:** Cümle bir kez söylenir, sonra 30 sn boyunca yerini iki kalın ton alır. Neden değişirse cümle hemen gelir.
  Tamamen susmaz, çünkü sessizlik boş yol gibi anlaşılır.
- **Kameralı yürüyüş:** Ayarlar'da, sunum için. Aynı oturum ve aynı uyarılar; ekranda kamera, zemin renkleri ve nesne
  kutuları da görünür. Metre yalnız ARCore ölçtüyse yazılır. Görüntü kaydedilmez.
- **Zemin modeli değişmedi.** Vistas 41 ve Vistas 57 paketleri aynı 130 kendi karemizde (178 nokta) ölçüldü:

| Model | Yola "kaldırım" | Yolu bildi | Kaldırımı bildi | PC süresi |
|---|---:|---:|---:|---:|
| PP Vistas 50 + 9 + dikey 10 (canlı) | 1/100 | 91/100 | 67/78 | 19 ms |
| YOLO 41 + 3 | 6/100 | 66/100 | 63/78 | 23 ms |
| YOLO 41 + 3 + dikey 7 | 9/100 | 62/100 | 66/78 | 23 ms |
| PIDNet 57 + 5 | 5/100 | 83/100 | 68/78 | 62 ms |
| PIDNet 57 + 5 + dikey 7 | 7/100 | 78/100 | 70/78 | 62 ms |

## Ek: 0.12.1 (27 Aralık, ilk 0.12.0 denemesinden sonra)

- Denemede yürüyen kişiye bip 1,65 m'de, "Dur" 1,20 m'de geldi (boydan tahmin).
- **Uzaklaşma:** Bip aralığı 1,5 m'den sonra da uzar (1,8 m'de 900 ms) ve ses 1 m'den sonra kısılır. Son 1,5 saniyede en
  yakın mesafe en az 20 cm arttıysa bip daha da seyrekleşir ve kısılır, ama yakın bir şey varken susmaz ve en az %42 sesle
  çalar. "Dur" kuralı değişmedi.
- **Kutu kayması:** Kutular, bulundukları görüntüden beri kameranın yaptığı hareket kadar kaydırılır.
- Yakında insan varken nesne modeli zamanın en çok yarısında çalışır (0.12.0'da üçte ikisiydi). Zemin modeli bu sürümde
  saniyede 3,4 tahmine inmişti (0.11.0: 4,1–5,7); neden ayrıştırılmadı. `events.csv` artık kameralı yürüyüşü işaretler.

## Ek: denenip geri alınan zemin kuralı (27 Aralık)

- 0.12.1 denemesinde sandalye 3–4 m uzaktayken bip başladı. Bipi veren noktalar yerdeki düz yüzeydeydi; zemin henüz
  tanınmamıştı ve kameraya olduğundan yakın ölçülüyordu (olası neden: ARCore ölçeğinin başta kısa olması).
- `LongFloor` (uzun ve düz yüzeyi zemin sayma) 32 kayıtta denendi. İlk hali yanlış bipi hiç azaltmadı. Ham derinliği
  biriktiren hali tahminen yalnız 1,2 sn sessizlik kazandırdı. Gevşek sınırlar yatağı zemin saydı, son hali de 3 m'lik
  yüksek bir düzlüğü zemin sayıyordu. Gerçek engelde susma riski yüzünden kural kaldırıldı, tablete kurulmadı.
- Yanlış bip 0.12.1'de sürüyor.

## Ek: 0.12.2 (27 Aralık, uzaklaşırken ad tekrarı)

- Denemede geri çekilirken dokunma cevabı sandalyeyi söyledi, hemen ardından "Önünde sandalye" yeniden geldi.
- Kullanıcı uzaklaşırken bip sırasındaki ad cümlesi artık söylenmez. Dokunma cevabında adı geçen nesne de bip
  sırasında 10 sn yeniden söylenmez. Bip, "Dur" ve insan uyarıları değişmedi.

## Sınırlar

- Kareler tek semtten ve tek yağmurlu günden. PP daha önce aynı karelerle seçildiği için karşılaştırma onun lehine olabilir.
- Boydan tahmin 1,7 m boy varsayar. Çocuk ve oturan kişi olduğundan uzak sanılır; onlar için derinlik gerekir.
- Afiş veya ekrandaki insan gereksiz bip verebilir. Bunun sıklığı ölçülmedi.
- Bisiklet, köpek ve taşıt yaklaşınca bip gelmez; yalnız taşıt ve bisiklet için yaklaşma cümlesi vardır.
- Kameralı ekranın zemin modelinin hızına ve ısınmaya etkisi ölçülmedi.
