# Mobilio ve segmentasyon — kısa konuşma notu

- Kaynak: [Mobilio makalesi](https://www.nature.com/articles/s41551-026-01772-x). Tam metne doğrudan erişilemedi; değerlendirme erişilebilen kayıtlar ve resmî Nature/Harvard açıklamalarına dayanıyor.
- Mobilio, telefon sensörleri, yürünebilir alan segmentasyonu ve kişiselleştirilmiş yön sesleriyle yürüyüşü destekliyor. Bizim durağa yürüme aşamamızla ilgili; ESHOT OCR ve durak takibini çözmüyor.
- Segmentasyon, 32 sınıflı nesne modelini tamamlayabilir: nesne modeli engelleri, segmentasyon kaldırım/yol bölgelerini belirler. Kaldırım etiketi veya nesne bulunmaması tek başına güvenli geçiş kanıtı değildir.
- Öneri: 32 sınıflı eğitim planını sürdürmek; hafif segmentasyonu önce risk kararına bağlanmayan ayrı bir pilotta ölçmek. Bu bir entegrasyon kararı değildir.
- Ek model gecikme ve kaynak rekabeti yaratabilir. Mevcut akış, segmentasyon eklenen akış ve daha seyrek segmentasyon; aynı sahnelerde false-safe rate, uyarı P95'i, sonuç yaşı ve ısınma açısından karşılaştırılmalı.
- Güvenilmez veya eski sonuçtan yön üretilmemeli; zamansal tutarlılık ve gerekli bilgi eksikse `Guidance.StopAndScan` korunmalı. Cihazda katkı ve gecikme henüz doğrulanmadı.
