# ADR 0003: Otobüs içi yönlendirme kapsama alındı

- **Durum:** Önerildi (ön fizibilite ölçümü sonrası "Kabul edildi"ye çevrilecek)
- **Tarih:** 2026-10-31
- **Karar verenler:** Proje ekibi (2 kişi)
- **Etkiler:** CLAUDE.md kapsam satırı güncellendi (önceki hâli: "Otobüs içi asistan ... kapsam dışı").

## Bağlam

Başlangıç kapsamında otobüs içi asistan **kapsam dışıydı**. TÜBİTAK 2209-A başvurusu
hazırlanırken ekip, özgün değerin yalnızca hat okuma ve durak takibinde değil, görme engelli
yolcunun otobüse bindikten sonraki ihtiyaçlarında da olduğuna karar verdi. Kapsama alınan
parçalar:

1. Kapı ve giriş bulma (yaklaşırken ve içeride).
2. Boş koltuk bulma.
3. Kart okutucu ve dur butonunun konumunu tarif etme.
4. İniş durağı yaklaşırken inme kapısına ve butona yönlendirme.

Kısıtlar:

- Süre 12 ay, ekip 2 kişi, destek üst limiti 12.000 TL (TÜBİTAK 2209-A).
- Repoda otobüs içi veri seti, etiket ve model yok. Mevcut test seti tanımı (benchmark/README.md)
  otobüs içi kategori içermiyor.
- CLAUDE.md güvenlik ilkeleri otobüs içi için de geçerli: emin değilsek yön önerilmez, mesafe
  uydurulmaz, false-safe oranı artmamalı.

## Riskler (bu karar ile gelen)

- **Veri:** Otobüs içi görüntüde yolcu yüzleri görünür. KVKK ve etik kurul gereksinimi artar.
  Çekim için işletmeci izni gerekebilir (doğrulanmadı).
- **Güvenlik:** Hareket hâlindeki araçta yürümeye yönlendirme düşme riski taşır. Hangi
  komutların verileceği (yürü / dur ve tutun) belirlenmeli.
- **Kapsam/iş yükü:** 12 ayda 2 kişi için kapsam genişledi. Çalışma takvimi ve risk tablosu
  bunu yansıtmalı.
- **Model:** Kapı, koltuk, kart okutucu, dur butonu için hazır etiketli veri seti ve model seçimi
  henüz yok. Model benchmark tamamlanmadan gömülmez (CLAUDE.md).

## Karar

- Otobüs içi yönlendirme kapsama alındı (yukarıdaki dört parça). GPS'siz bina içi navigasyon
  kapsam dışı kalır.
- Algılama cihaz üzerinde yapılır, ağ gerektirmez. `:perception` içinde, mevcut `Detector`
  arayüzü arkasında kalır. Otobüs içi sınıflar `ObstacleClass`'a eklenir veya ayrı bir sınıf
  kümesi tanımlanır (uygulama sırasında karara bağlanacak).
- Başarı ölçütü, ilk aşamada kapı, koltuk, kart okutucu, dur butonu ve inme kapısı tespitinde
  recall ≥ %85 (ekip onayı bekliyor). Koltuk için ayrıca "dolu iken boş deme" oranı izlenir.
- Emin olunmayan durumda yön önerilmez.

## Sonuçlar

- `benchmark/README.md` test seti tablosuna "otobüs içi" kategorisi eklenmeli.
- `ObstacleClass` ve model sözleşmesi güncellenmeli.
- Etik kurul ve KVKK planı otobüs içi veri toplamayı kapsamalı.
- Başvuruda çalışma takvimi ve risk tablosu bu kapsamı yansıtmalı.

## Doğrulama planı (bu ADR'yi "Kabul edildi" yapmak için)

| Ölçüt | Hedef | Nasıl |
|---|---|---|
| Öğe tespiti recall | ≥ %85 (öneri) | Otobüs içi etiketli test seti |
| "Dolu koltuğu boş deme" oranı | Taban çizgisi ölçülüp eşik sabitlenir | Aynı test seti |
| Gecikme | P95 < 250 ms | Cihazda JSONL gecikme kaydı |
| Çekim izni ve etik | Alınmış | İşletmeci ve etik kurul |

## Açık sorular

- Hareket hâlindeki araçta hangi sesli komutlar güvenli? (Uzman görüşü gerekir.)
- İşletmeci otobüs içi çekime izin verir mi? Alternatif: kendi tasarladığımız kontrollü ortam
  (park halinde duran araç).
- Mevcut açık veri setleri var mı, yoksa tamamen kendi verimizi mi toplayacağız?
