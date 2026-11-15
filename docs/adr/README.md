# Karar kayıtları (ADR)

Her önemli teknik karar için kısa bir dosya yazılır: bağlam, seçenekler, karar ve sonuçlar.
Böylece "bunu neden böyle yaptık?" sorusunun cevabı repoda kalır (tez yazımında da işe yarar).

- Dosya adı: `NNNN-kisa-baslik.md` (sıra numarası artarak gider).
- Bir karar değişirse eski ADR silinmez. Yeni ADR yazılır ve eskisinin durumu
  "Yerine geçti: NNNN" olarak güncellenir.

| No | Başlık | Durum |
|---|---|---|
| 0001 | [Derinlik tahmini: ARCore vs Depth Anything V2](0001-derinlik-arcore-vs-depth-anything-v2.md) | Önerildi |
| 0002 | [Toplu taşıma verisi ve iniş takibi](0002-toplu-tasima-verisi-ve-inis-takibi.md) | Önerildi |
| 0003 | [Otobüs içi yönlendirme kapsama alındı](0003-otobus-ici-yonlendirme-kapsama-alindi.md) | Önerildi |
| 0004 | [Kapsam yalnızca toplu taşıma asistanı](0004-kapsam-toplu-tasima-asistani.md) | Kabul edildi |

Bekleyen kararlar: çıkarım motoru (LiteRT vs ONNX Runtime Mobile), nesne tespit modeli
(YOLO11n / YOLO26n / MobileNet SSD), harita sağlayıcısı (Google Routes vs Mapbox).
