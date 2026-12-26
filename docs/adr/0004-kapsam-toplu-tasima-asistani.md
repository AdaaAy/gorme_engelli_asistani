# ADR 0004: Kapsam yalnızca görme engelliler için toplu taşıma asistanı

- **Durum:** Kısmen yerine geçti: [0013](0013-eshot-kapsam-disi.md) (ESHOT hat okuma ve durak takibi kapsam dışı)
- **Tarih:** 2026-11-10
- **Karar verenler:** Proje ekibi (2 kişi), danışman geri bildirimi doğrultusunda

## Bağlam

Önceki kapsam üç eşit moddu: yaya navigasyonu, engel uyarısı, otobüs modu. Başvuru ve bitirme
projesi için kapsam daraltıldı: ürün **toplu taşıma yolculuğunu** destekler.

## Karar

Yolculuk üç aşamada ele alınır:

1. **Durağa yürüme:** durağa yaya yönlendirmesi + yürürken engel uyarısı.
2. **Doğru hattı bulma:** hat numarası okuma (OCR), canlı veri yalnızca doğrulama için.
3. **Doğru durakta inme:** durak takibi, sesli iniş teyidi.

- Genel amaçlı yaya navigasyonu ayrı bir mod değildir, yalnızca 1. aşamanın parçasıdır.
- Engel uyarısı güvenlik açısından en kritik yol olarak kalır ve navigasyondan bağımsız çalışır.
- Otobüs içi yönlendirme (ADR 0003) TÜBİTAK 2209-A başvurusunda **ileri çalışma**dır. Bitirme
  projesindeki yeri ADR 0003'te kalır.
- Bina içi navigasyon kapsam dışı.

## Sonuçlar

- `CLAUDE.md` ve başvuru taslağı bu kapsama göre güncellendi.
- Başarı ölçütlerinin gerekçesi başvuru taslağında (bölüm 2.8) yazıldı. Yürüme hızı varsayımı
  (1,0–1,4 m/sn) İP1'de ölçülüp doğrulanacak.
- `bitirme` / `tubitak` ürün çeşitleri (flavor) "toplu taşıma kapalı/açık" ayrımına dayanıyordu.
  Kapsam birleştiği için bu ayrımın gözden geçirilmesi gerekir (açık madde).

## Açık sorular

- Flavor ayrımı korunacak mı (örn. yalnızca otobüs içi yönlendirmeyi ayırmak için), kaldırılacak mı?
- Benchmark'a "yaya navigasyonu başarı metriği" (manevra komutu ±15 m) eklenmeli.
