# Algılama kapsamı ve model seçimi — 29 Ekim 2026

Bu kısa plan, önceki YOLOE ağırlıklı önerinin daha geniş araştırmayla güncellenmiş hâlidir.
Kaynaklar, 38 model/yaklaşım satırı, telefon ölçümleri, lisans farkları ve deney tasarımı:
[Görme Asistanı model karşılaştırması](model-arastirmasi-2026-10-29.md).

Mevcut APK, YOLO26n COCO-80 ve Depth Anything V2 Metric Outdoor Small kullanıyor.
Direk, kaldırım, merdiven, çöp kutusu ve çukur gibi hedeflerin hepsi COCO sınıflarında yok.
Daha büyük bir COCO modeli bu sınıfları kendiliğinden eklemez.

## İlk karşılaştırmalar

**30 Ekim 2026 uygulama durumu:** Bilgisayarda ilk karşılaştırma paketi hazır.
YOLO26n, YOLOE-26n, DEIMv2-N, RF-DETR Nano, PIDNet-S, SegFormer-B0 ve mevcut
Depth Anything V2 kurulup gerçek fotoğraf/video kareleriyle çalıştırıldı.
İlk zemin karşılaştırmasında PIDNet'in yanına küçük Transformer alternatifi olarak
SegFormer-B0 alındı; DDRNet henüz kurulmadı. Aşağıdaki geniş aday listesi sonraki
aşamaları da kapsar; listedeki her model kurulu değildir.
[Kullanım ve çekim rehberi](karsilastirma.md). Yeni bir APK üretilmedi.

| İhtiyaç | İlk adaylar | Karar ölçütü |
| --- | --- | --- |
| Nesne ve engel algısı | YOLOE-26n, DEIMv2-N, RF-DETR Nano; mevcut YOLO26n referans | Kritik engel kaçırma, yanlış alarm, POCO gecikmesi |
| Zemin ve kaldırım sınırı | PIDNet-S, DDRNet-23-slim | Yaya bakış açısında sınırlar ve geçiş alanı hatası |
| Mesafe | Mevcut DA V2 ön işleme karşılaştırması, UniDepthV2 ViT-S | Ölçülmüş mesafelerde hata ve belirsizlik |
| Sahne anlatımı | Gemma 4 E2B, Qwen3.5-2B; küçük bütçede 0.8B/SmolVLM2-500M | Türkçe doğruluk, olmayan ayrıntı üretme, yanıt süresi |
| Yazı/otobüs numarası | ML Kit Text Recognition v2, PP-OCRv6 Tiny/Small | Hat numarası tam eşleşmesi ve gecikme |
| Nesne takibi | ByteTrack; gerekirse BoT-SORT | Kimlik karışması, uyarı tekrarı, kamera hareketi etkisi |

YOLOE açık sözlükle yeni sınıfları denemeyi sağlar. DEIMv2 ve RF-DETR'nin hazır COCO
ağırlıklarını yeni hedef engeller için özel veriyle uyarlamak gerekir. RF-DETR Nano'nun
yaklaşık 30,5 milyon, DEIMv2-N'nin 3,6 milyon parametreli olması mobil maliyet farkını
araştırmak için bir neden; tek başına hız ölçümü değildir.

Metinle sınıf istemek güvenilir tespit garantisi değildir. YOLOE'nin sabit sınıflı mobil
export akışında sınıf temsilleri önceden hazırlanabilir; sınıfları değiştirmek yeniden
export gerektirir. Nesne maskesi mesafeyi arka plandan ayırmaya yardım edebilir;
metrik ölçeği tek başına düzeltmez.

Grounding DINO, OWLv2, Detic, SAM 3 ve Mask2Former bilgisayarda kapsam/etiket referansı
olarak değerlendirilebilir. Metric3Dv2, DA3METRIC-LARGE ve Depth Pro da önce bilgisayarda
mesafe/geometri karşılaştırması içindir. Bu modellerin sonuçları otomatik doğru etiket
veya gerçek mesafe kabul edilmez.

ARCore Depth destekli cihazlarda ayrı bir alternatiftir; POCO X6 Pro desteği resmî
cihaz listesinde doğrulanamadı. Cihazda ARCore ve Depth kullanılabilirliği görülmeden
bu yöntem mevcut telefonun temel çözümü olarak seçilmeyecek.

## Uygulama sırası

1. Aynı dış ortam test setini ve hedef engelleri sabitle; rotaları eğitim/test arasında ayır.
2. Hazır model kapsamı ile hedef veride uyarlanmış model başarısını ayrı raporla.
3. İlk turda nesne + zemin + mesafe katkısını ölç; en iyi adayları POCO'da karşılaştır.
4. OCR'yi hedefin yüksek çözünürlüklü görüntüsünde, sahne anlatımını kullanıcı istediğinde çalıştır.
5. Geçerli algıdan kısa ses/titreşim uyarısı üret; eski/belirsiz sonucu güvenli geçiş kanıtı sayma.

Yeni adaylar henüz APK'ya eklenmedi veya telefonda karşılaştırmalı ölçülmedi. 0.3.0
değişikliği işlem akışı/mesafe eşlemesidir; ağırlıklar değişmedi ve yeni sürümün
telefon hız ölçümü henüz yapılmadı. Güncel lisanslarda DEIMv2/EdgeCrafter ve bazı
araştırma ağırlıkları ticari olmayan kullanım koşulları taşır; tam farklar araştırma raporundadır.
