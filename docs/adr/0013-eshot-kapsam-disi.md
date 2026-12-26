# ADR 0013: ESHOT'a özel özellikler kapsam dışı

- **Durum:** Kabul edildi
- **Tarih:** 2026-12-26
- **Karar veren:** Can (proje ekibi)
- **Yerine geçtiği kararlar:** ADR 0002 ve 0008; ADR 0004'ün hat bulma ve iniş aşamaları

## Karar

- ESHOT hat numarası okuma, ESHOT verisi ve 619 durak takibi güncel kapsamda değildir.
  Yeni fotoğraf toplama, ölçüm veya geliştirme işi açılmaz.
- Güncel iş, yürürken engel uyarısı ve GPS rota tarifidir (ADR 0012).
- Sonraki adımlar için danışman onayı ön koşul olarak yazılmaz. Sesli yön için
  etiketli deneme sonuçları şartı ve `PrototypeSafety` kapısı aynen sürer.

## Sonuçlar

- 619 durak takibi (`android/transit/`), fotoğraftan hat okuma ekranı, OCR kodu ve
  yalnız bunlar için duran `tubitak` sürümü silindi. Kod Git geçmişinde durur.
- Eski ADR'ler ve tarihli ölçüm raporları kayıt olarak kalır.
- TÜBİTAK 2209-A metni ayrı bir başvuru belgesidir; kapsamı bu kararla değişmez.
