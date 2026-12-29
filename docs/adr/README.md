# Karar kayıtları (ADR)

Her önemli teknik karar için kısa bir dosya yazılır: bağlam, seçenekler, karar ve sonuçlar.
Böylece "bunu neden böyle yaptık?" sorusunun cevabı repoda kalır (tez yazımında da işe yarar).

- Dosya adı: `NNNN-kisa-baslik.md` (sıra numarası artarak gider).
- Bir karar değişirse eski ADR silinmez. Yeni ADR yazılır ve eskisinin durumu
  "Yerine geçti: NNNN" olarak güncellenir.

| No | Başlık | Durum |
|---|---|---|
| 0001 | [Derinlik tahmini: ARCore vs Depth Anything V2](0001-derinlik-arcore-vs-depth-anything-v2.md) | Önerildi |
| 0002 | [Toplu taşıma verisi ve iniş takibi](0002-toplu-tasima-verisi-ve-inis-takibi.md) | Kapsam dışı; yerine geçti: 0013 |
| 0003 | [Otobüs içi yönlendirme kapsama alındı](0003-otobus-ici-yonlendirme-kapsama-alindi.md) | Önerildi |
| 0004 | [Kapsam yalnızca toplu taşıma asistanı](0004-kapsam-toplu-tasima-asistani.md) | Kısmen yerine geçti: 0013 |
| 0005 | [Mobil model karşılaştırma prototipi](0005-mobil-model-karsilastirma-prototipi.md) | Araştırma |
| 0006 | [Ana APK'da ONNX algılama](0006-ana-apk-onnx-algilama.md) | Uygulandı, cihaz doğrulaması bekliyor |
| 0007 | [ARCore ortak kamera ve mesafe](0007-arcore-ortak-kamera-ve-mesafe.md) | Uygulandı, cihaz doğrulaması bekliyor |
| 0008 | [Deneysel durak takibi](0008-deneysel-durak-takibi.md) | Kapsam dışı; yerine geçti: 0013 |
| 0009 | [Robotics Live debug deneyi](0009-robotics-live-debug-deneyi.md) | Araştırma; cihaz ve servis doğrulaması bekliyor |
| 0011 | [Tek ürün ve güvenli algılama](0011-tek-urun-ve-guvenli-algilama.md) | Arşiv; güncel prototip kararı 0012 |
| 0012 | [Semantik + derinlik yaya prototipi](0012-semantik-derinlik-yaya-prototipi.md) | Güncel prototip; nesne entegrasyonu durduruldu, cihaz doğrulaması bekliyor. Canlı model seçimi 0014 |
| 0013 | [ESHOT kapsam dışı](0013-eshot-kapsam-disi.md) | Kabul edildi |
| 0014 | [Canlı zemin modeli PP Vistas](0014-canli-zemin-modeli-pp-vistas.md) | Kabul edildi; model sürümü 0019 ile yenilendi, kuru hava ve başka semt denemesi bekliyor |
| 0015 | [Ana düğmede bip ve "Dur"](0015-ana-dugmede-bip-ve-dur.md) | Kabul edildi; zemin cümlesi maddesi 0016 |
| 0016 | [Zemin uyarısı bip ile aynı derinliği kullanır](0016-zemin-uyarisi-ayni-derinlik.md) | Kabul edildi; gündüz saha denemesi bekliyor |
| 0017 | [Uyarılar beklenmedik biçimde biterse duyurulur](0017-uyarilar-durdu-isareti.md) | Kabul edildi; telefonda arama denemesi bekliyor |
| 0018 | [İnsan ve araç tanıma yalnız gösterim ekranında](0018-insan-arac-gosterim-ekrani.md) | Kabul edildi |
| 0019 | [Canlı zemin modeli PP Vistas 50 + SANPO 9 + Dikey 10](0019-yeni-zemin-modelleri.md) | Kabul edildi; tablette deneme bekliyor |
| 0020 | [Zemin görülmediğinde, ses kısıkken ve Türkçe ses yokken verilen işaretler](0020-gorememe-ve-ses-uyarilari.md) | Kabul edildi; tablette deneme bekliyor |
| 0021 | [Kullanıcı arayüzü: kılavuz taşı](0021-kilavuz-tasi-arayuzu.md) | Kabul edildi; kullanıcı denemesi bekliyor |
| 0022 | [Yürürken nesne adları: ad YOLO'dan, uzaklık ARCore'dan](0022-sesli-nesne-adlari.md) | Kabul edildi; bip kuralı 0023 ile değişti |
| 0023 | [Yürüyen insan için bip ve kameralı yürüyüş](0023-yuruyen-insan-ve-kamerali-yuruyus.md) | Kabul edildi; tablette kısa denendi |
| 0024 | [Ses seçimi ve açılış sorusu](0024-ses-secimi-ve-acilis-sorusu.md) | Kabul edildi; tablette kısa denendi |
| 0025 | [Yazı okuma ekranı](0025-yazi-okuma-ekrani.md) | Denemede; tablet denemesi bekliyor |
| 0026 | [Açılışta mod sorusu](0026-acilista-mod-sorusu.md) | Denemede; tablet denemesi bekliyor |
| 0027 | [İzmir otobüs yolculuğu](0027-eshot-deneyi.md) | Deney; ana sürümde kapalı |
| 0028 | [Google Routes ve yürüyerek aktarma](0028-google-transit.md) | Deney; 0029 ile ana uygulamaya alındı |
| 0029 | [Google rotaları Adım içinde](0029-google-rotalari-adim-icinde.md) | Denemede; cihaz denemesi bekliyor |
| 0032 | [Sapmada yaya rotasını yenileme](0032-arcore-rota-yenileme.md) | İncelemede |

Güncel prototip ONNX Runtime ve PP Vistas kullanır. Nesne modeli ad söyler (ADR 0022) ve yürüyen insan için bip ekler (ADR 0023),
uyarı kararına girmez. Ana ürünün harita
sağlayıcısı seçimi ayrı doğrulama işidir.
