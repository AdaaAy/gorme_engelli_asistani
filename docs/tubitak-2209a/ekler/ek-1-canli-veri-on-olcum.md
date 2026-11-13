# Ek-1. Canlı toplu taşıma verisi ön ölçümü

Bu ek, iniş takibinin telefon konumu ve statik veriye dayandırılması kararının dayanağıdır (karar kaydı: ADR 0002). Ölçüm proje başlamadan önce, tek hat ve tek zaman penceresinde yapılmıştır.

## Veri kaynakları

| Tür | İçerik | Güncelleme |
|---|---|---|
| Statik | Otobüs hat ve durak dosyası (standart toplu taşıma veri biçimi), hat listesi, durak listesi, hat güzergâh koordinatları, hareket saatleri | Düzensiz. Veri seti son değişiklik tarihi 2026-04-03. Hat listesi günlük, durak listesi günde iki kez |
| Canlı | Üç servis: hat bazlı araç konumu, durağa yaklaşan araçlar, hattın durağa yaklaşan araçları | Anonim erişim |

Lisans atıf zorunluluğu içeren açık lisanstır. Veri setinin üst bilgisi "açık değil" işaretlidir ve lisans sayfasıyla çelişir, bu durum veri sağlayıcıya sorulacaktır.

## Ölçüm koşulları

- Tarih: 2026-10-31, hafta sonu öğleden sonra
- Kapsam: tek hat, birkaç durak, yaklaşık 65 sn izleme
- İstemci: tek bir bilgisayar, standart HTTP istekleri

## Sonuçlar

| Gözlem | Sonuç |
|---|---|
| Başarılı yanıt | Üç servisin tamamı HTTP 200 döndü |
| Yanıt süresi | Çoğunlukla 0,4–0,6 sn, bir istekte 1,4 sn |
| Zaman damgası | Yok. Verinin yaşı anlaşılamıyor |
| Güncelleme sıklığı | 7 aracın konumu 65 sn boyunca izlendi, her istekte en çok 1 araç değişti. Araç başına kabaca dakikada bir güncelleme (kaba tahmin, bazı araçlar duruyor olabilir) |
| Tekrarlı kimlik | Aynı yanıtta iki araç kimliği farklı konumlarla iki kez göründü |
| Koordinat biçimi | Metin ve virgül ondalıklı |
| Eksik alanlar | Hız, tahmini varış süresi, kalite göstergesi yok. Yalnızca "kalan durak sayısı" var |

## Yorum ve sınırlılık

Şehir içi otobüsün yaklaşık 10 m/sn ilerlediği varsayılırsa dakikalık bir gecikme yüzlerce metrelik konum sapması demektir ve bu bir durak aralığıyla kıyaslanabilir büyüklüktedir. Bu nedenle canlı veri iniş bildiriminin tek kaynağı olamaz.

Bu ölçüm tek hat ve tek zaman penceresiyle sınırlıdır ve genellenemez. İP5'te çok hatlı, yoğun ve sakin saatlerde, hafta içi ve hafta sonu ölçümle genişletilecektir.
