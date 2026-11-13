# TÜBİTAK 2209-A: kapsam kararları ve açık maddeler

## Resmî format ve başvuru kuralları (2026 çağrısından okundu)

Kaynaklar: 2026 çağrı duyurusu ve "Araştırma Önerisi Hazırlanırken Dikkat Edilecek Hususlar" notu (tubitak.gov.tr, 2026-10). PDF'lerin metni bozuk karakterli çıktı, aşağıdakiler okunabilen kısımlardan alındı.

**TYBS alan yapısı** (`basvuru-taslak.md` buna göre yeniden düzenlendi): Özet (25–450 kelime) → 1.1 Konunun Önemi ve Bilimsel Nitelik (en az 350 karakter, hipotezler burada) → 1.2 Amaç ve Hedefler (en az 350) → 2 Yöntem (en az 350, ön çalışma/fizibilite ve takvimle ilişki istenir) → 3.1 Çalışma Takvimi → 3.2 Risk Yönetimi → 3.3 Araştırma Olanakları → 4 Yaygın Etki → 5 Belirtmek İstediğiniz Diğer Konular → 6 Ekler → Kaynaklar. Önceki taslakta "1.3", "Bütçe" ve "Özgün Değer" başlıkları vardı, kaldırıldı.

**Kurallar ve nedeniyle yapılan değişiklikler**
- **Marka/kurum yasağı (madde 4.1.8):** başlık ve metinde kurum, firma, ticari ürün ya da marka öne çıkarılamaz. Metinden ESHOT, Android, belediye ve model adları çıkarıldı (taramayla doğrulandı). Kaynakça başlıklarında geçen model adları (örn. Yang vd. ve Arifando vd. makale başlıkları) atıf gereği kaldı, bu riski danışmanla konuş.
- **Çalışma takvimi:** süre en çok 12 ay. Literatür taraması, sonuç raporu hazırlama, sonuçların paylaşımı ve malzeme alımı **ayrı iş paketi olamaz**. İP7 başarı ölçütünden "teknik rapor teslim edildi" ifadesi çıkarıldı. Başarı ölçütü sütunundaki (katkı) değerlerin toplamı 100 olmalı (şu an 100).
- **Risk tablosu:** B planı yöntem değişikliği getiriyorsa ayrıntılandırılmalı. Derinlik satırına bu eklendi.
- **Minimum karakter:** eksik olan önizlemede elenme nedeni. 1.1, 1.2 ve 2 uzun, sorun yok.
- **Kaynakça:** DOI zorunlu, metindeki her kaynağa atıf olmalı, tüm atıflar kaynakçada olmalı (kontrol edildi). Önceki 15 kaynaklı liste 10'a indi (aşağıya bak).
- **Tablolar, görseller, formüller:** TYBS'de "Tablo" ve "Resim Yükle" (jpg/png) butonlarıyla elle eklenir, markdown yapıştırılamaz. Özet kutusunda tablo kullanma.
- **Üretken yapay zekâ (madde 8.4–8.5):** proje metnin hazırlanmasında üretken YZ kullanımı TÜBİTAK'ın "Üretken Yapay Zekânın Sorumlu ve Güvenilir Kullanımı Rehberi"ne tabidir. Yürütücü kullanımla ilgili bilgiyi eksiksiz ve doğru sunmakla, **akademik danışman** YZ ile üretilen tüm içeriğin doğruluğunu ve özgünlüğünü kontrol etmekle yükümlü. Bu taslağı danışmana gösterip her sayısal ifadeyi onaylatman gerekiyor. Rehberde ayrıca bildirim koşulu olup olmadığını resmî metinden kontrol et, ben o belgeyi okumadım.

**Başvuru süreci (kritik zaman)**
- Başvuruyu yürütücü TYBS'den yapar. Sistem son gün 17:30'da kapanır.
- Son onaydan sonra başvuru danışmana "danışman onayı" için gider, sonra üniversite yetkilisinin e-imzasına. İmza sonrası başvuru geçerli olur. Bu aşamaların süresi duyuruda yazmıyor, takip yürütücü ve danışmanın sorumluluğunda. **Başvuruyu son güne bırakma, danışmana ve imzaya zaman bırak.**
- Yürütücü dışında en fazla 4 proje ortağı olabilir. Bir danışman aynı dönemde en çok 5 projede görev alır. Danışmanın YÖK ve ARBİS kaydı güncel olmalı. Yürütücü ve ortaklar aynı dönemde başka 2209 projesinde yer almamalı.
- Etik kurul gerekirse onay belgesi bilimsel değerlendirmeden sonra istenir, sunulmazsa proje başlamaz.
- Bütçe tutarı başvuru kapandıktan sonra değiştirilemez. Destek tutarı programın internet sayfasında yazıyor, ben okumadım. 12.000 TL kayıtlardan geldi, güncel tavanı doğrula.
- Konferans, yayın ve patent giderleri bütçeye girmez. Harcama fatura ile belgelenir, fatura yürütücü ya da ortak adına kesilir, isimsiz fiş geçersizdir (akaryakıt fişi hariç). Demirbaş, proje bitince üniversite envanterine kaydedilir.

Tarih: 2026-11-08. Başvuru son tarihi (önceki kayıtlara göre): **11 Kasım 2026, 17:30**. Tarihi portaldan doğrulayın.

## Danışman geri bildirimi (2026-11-10) ve yapılanlar

| Geri bildirim | Yapılan |
|---|---|
| Kapsam yalnızca toplu taşıma asistanı | Taslak, ADR 0004, CLAUDE.md güncellendi. Yolculuk 3 aşama: durağa yürüme, hat bulma, inme |
| Kaynakça sayısı artsın, 2020 sonrası olsun | 10 → 20 kaynak. 19'u 2020 sonrası (Giannoulaki ve Christoforou 2024 yürüme hızı derlemesi eklendi, Crossref ile doğrulandı). Eski istatistik kaynakları (Wilson, McNemar, Efron, Wilcoxon) çıkarıldı, hesaplama için SciPy (2020) atıfı verildi |
| Kaynaklar gerçek olmalı (taahhüt) | 18 DOI Crossref kaydıyla eşleştirildi (başlık, yazar, dergi, cilt, sayfa). Bir yazar baş harfi hatası (Achirei) bu sırada düzeltildi. **Danışmanın da DOI linklerine tıklayıp kontrol etmesi önerilir** |
| Kaynakçadaki her kaynak metinde olmalı | Programla kontrol edildi, 19/19 metinde atıflı, tüm atıflar kaynakçada |
| Başarı ölçütleri nicel ve gerekçeli | Yeni bölüm 2.8: her eşik için gerekçe tablosu |
| Ön çalışmalar ek olarak sunulsun | Bölüm 6, `ekler/` altında Ek-1 (canlı veri ölçümü), Ek-2 (yazılım iskeleti), Ek-3 (ölçüm protokolü). TYBS'ye PDF olarak yüklenecek |
| Diğer hususlara bitirme projesi yazılsın | Bölüm 5, özet, 1.2 ve bölüm 4'e eklendi |

**Eşik gerekçelerindeki dürüst sınır:** 250 ms, 10 kare/sn ve 1 m için doğrulanmış 2020 sonrası bir
"optimum değer" kaynağı bulamadım. Gerekçeler yürüme hızı varsayımından (1,0–1,4 m/sn) türetilen
açık hesaplardır ve metinde "varsayım, İP1'de ölçülecek" diye belirtildi. Yürüme hızı ve tepki
süresi için kaynak eklemek istersen, kaynağı önce doğrula.

## Verilen kararlar

| # | Karar |
|---|---|
| 1 | TÜBİTAK projesi bitirme projesiyle aynı: görme engelli kullanıcılar için toplu taşıma asistanı (ADR 0004). |
| 2 | Uygulamada yolculuk aşamasına göre işlevler devreye girer. Aynı yapı 2209-A'da da geçerli. |
| 3 | ~~Modlar eşit ağırlıkta~~ Yerine geçti: yolculuğun üç aşaması (durağa yürüme %40, hat bulma %10, inme %10, ortak %40). |
| 4 | Otobüs içi yönlendirme (ADR 0003) **ileri çalışma**. Metinde kapsam dışı olarak anılıyor. |
| 5 | İş paketleri ekip arkadaşıyla ortak dağıtılır. |
| 6 | 12 aylık takvim. |
| 7 | Gönüllüler için ilk seçenek gözü bağlı gönüllüler. Görme engelli gönüllü henüz belli değil. |
| 8 | Başarı ölçütü: nokta tahmini ≥ eşik, ±%7, ~70 örnek (önceki karar korundu). |

## Eski taslakla ilgili durum

`docs/tubitak-2209a/` klasörü git'te hiç takip edilmemişti ve silinmişti. Yeni taslak, claude-mem kayıtlarındaki özetlerden ve ADR 0002/0003'ten **sıfırdan yeniden kuruldu**. Eski metnin kelimesi kelimesine halini geri getiremedim. Bölüm başlıkları, hedef değerler, sayısal kararlar ve takvim yapısı kayıtlardan alındı, anlatım metni yeniden yazıldı. Eski dosyaların bir kopyası sende varsa (Masaüstü, e-posta, TYBS'e girilmiş sürüm) farkları birleştirmek için bana ver.

## Onaylananlar (2026-11-08)

- H1 yaya navigasyonu: manevra komutu ±15 m içinde ≥ %85.
- Yanlış güvenli oranı: ≤ %5 ve hiçbir değişiklikte artmamalı.
- Sorumlular: Ada İP2, İP5, İP6. Arkadaşı İP1, İP3, İP4. İP7 ortak. Diğer kişi her pakette destek.
- Ay aralıkları (1–3, 3–6, 3–7, 5–7, 6–9, 9–10, 10–12) uygun.
- Katkı yüzdeleri (mod başına %20, ortak kısım %40) bu turda ayrıca sorulmadı, taslakta duruyor.

Aşağıdaki 1–4. maddeler bu kararlarla kapandı. Kalan `[ONAY]` işaretleri: gönüllü tercihi, üniversite altyapısı/GPU ve bütçe tutarları.

## Yeni kapsam nedeniyle eklenen değerler (eski liste)

1. **Yaya navigasyonu hipotezi (H1):** manevra komutu ±10 m içinde ≥ %90. Rota sapması tespit süresi için ikinci bir ölçüt eklemek istersen söyle.
2. **Yanlış güvenli oranı eşiği:** önerim ≤ %5. Mevcut CLAUDE.md "artmamalı" diyor, sayısal eşik yok.
3. **Paket sorumluları:** hangi pakette kim sorumlu, kim destek? Önerim: Ada: İP2 (yaya), İP5 (durak), İP6 (entegrasyon). Arkadaşın: İP1 (test seti), İP3 (engel), İP4 (hat OCR). İP7'yi birlikte.
4. **Ay aralıkları:** yukarıdaki dağılım (1–3, 3–6, 3–7, 5–7, 6–9, 9–10, 10–12) benim önerim. Önceki onay yedi paketin sayısına ve ay/yüzde mantığına ilişkindi, yeni içeriğe değil.
5. **Katkı yüzdeleri:** modlar eşit (%20 × 3), ortak kısım %40.
6. **Gönüllüler:** görme engelli gönüllü bulunamazsa sınırlılık olarak yazıldı.

## Bütçe: nelere ihtiyacın var

Toplam üst sınır 12.000 TL. Aşağıdaki tutarların hiçbiri için piyasa araştırması yapılmadı. Önce fiyat bak, sonra yaz.

### Eski bütçede olan, kalan kalemler
- Çekim ve ölçüm malzemesi: telefon sehpası, ölçüm şeridi, işaretleme bandı (2.000 TL)
- Taşınabilir şarj + harici disk (3.000 TL): saha ölçümü pil harcar, video kişisel veri içerdiği için yerelde tutuluyor
- Kulaklık (2.000 TL, eskiden 2.500): sesli yönlendirme zamanlamasını standartlaştırmak için
- Bulut GPU (4.500 TL): aday model karşılaştırması ve cihaza dışa aktarma

### Yeni kapsamdan gelen, eklenen
- **Göz bağı + yansıtıcı yelek (500 TL):** gözü bağlı gönüllülerle yürüyüş testi için. Gönüllü başına ayrı mı yoksa tekrar kullanılabilir mi, hijyen açısından bir kez sorulmalı.

### Eklenmesi gerekebilecek, karar bekleyen
- **Yaya mod için rota/harita servisi:** ücretsiz kota yetiyorsa kalem gerekmez. Kota ve fiyat politikasını resmî sayfadan **doğrulayın**. Kredi kartı tanımlaması gerekebilir ve bu bütçeye sokulamaz.
- **Beyaz baston:** gözü bağlı gönüllülerin güvenliği için. Ucuzdur ama bütçede yok. Gerekirse ekip karşılar.
- **Mobil veri:** ESHOT canlı veri ve rota servisi saha testinde internet ister. Mevcut hattınız yeterliyse kalem gerekmez.
- **İkinci cihaz:** CLAUDE.md'de telefonun modeli "henüz belli değil" diyor. Telefon yoksa ya da test için yeterli değilse 12.000 TL ile karşılanamaz. Telefonun kesinleşmesi gerekiyor.
- **ARCore destekli cihaz:** ADR 0001'de isteğe bağlı. Başvuruda yer vermediğim için kalem koymadım.

### Bütçeye girmeyecekler (önceki kararlar)
- Veri etiketleme (ekip yapıyor), saha ulaşımı, otobüs ücreti (fişte isim olmadığı için uygun değil), konferans, yayın, patent, konaklama, harcırah.

### Fatura ve zamanlama uyarıları (önceki taslaktan)
- Faturalar yürütücü ya da ortak adına kesilmeli.
- Portal kapandıktan sonra bütçe değiştirilemiyor.
- Şarj aleti, disk ve kulaklığın demirbaş kaydı üniversiteyle koordine edilmeli.
- Ekip arkadaşının masaüstü GPU'su yetiyorsa bulut GPU kalemi küçülür ya da kalkar, o tutar başka kaleme aktarılabilir.
- Cihaz markası/modeli bütçe metninde yazılmaz (önceki karar, kural 4.1.8).
- Gönüllülere ödeme/ikram yapılıp yapılamayacağı doğrulanmadı.

## Bütçe TYBS'de metinden ayrı girilir

Başvuru metni artık bütçe içermiyor. TYBS'deki bütçe alanına yukarıdaki tablo girilir. Bütçe gerekçelerini kalem kalem yazarken marka ve model adı kullanma (4.1.8).

## Doğrulanması gereken ve metinde işaretli

- Kaynakçadaki Wilson, McNemar, Efron DOI ve sayfa bilgileri hafızamdan yazıldı, bu oturumda doğrulanmadı. Crossref'ten kontrol edin.
- Yang vd. (2024) sayfa aralığı hâlâ doğrulanmadı.
- WHO raporunun URL ve erişim tarihi eksik.
- Metindeki "çok sayıda insan" ifadesi kasıtlı genel. Rapordan güncel rakamı doğrulayıp yazın.

## Başka açık maddeler

- ESHOT veri meta verisi çelişkisi (`isopen: false` ve CC BY 4.0): portalla iletişim.
- Etik kurul: hangi kurul, hangi tarihte toplanıyor, başvuru 2.–3. aya sığıyor mu?
- Yaya testi rotası ve izin: kampüs mü, sokak mı? Karar verilmedi. Metinde "güvenli, kontrollü rota" olarak bırakıldı.
- Yaya navigasyonu için henüz ADR yok. Rota sağlayıcısı kararı (Google Routes veya Mapbox) açık kalmaya devam ediyor.
- CLAUDE.md ve benchmark tanımlarında "yaya navigasyonu başarı metriği" yok. Karar verildiğinde `benchmark/` tanımlarına eklenmeli.
