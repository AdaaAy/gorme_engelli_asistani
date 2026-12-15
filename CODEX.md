# Codex çalışma rehberi

## Proje

- Teslimin temel dalı: `codex/bulut-03`.
- Çalışma alanı: Çevre Asistanı mobil uygulaması (`bulut/`).
- Takvim ve görevler: `docs/bulut-03-teslim-plani.md`.
- 619 durak takibi ve ESHOT fotoğraf OCR teslim kapsamı dışında.
- Depo kuralları için `AGENTS.md` ve orada belirtilen proje belgelerini izle.

## Her görevde

1. İstenen görevi ve gerekiyorsa plandaki ilgili satırı oku.
2. İlgili ekranı veya modülü ve doğrudan bağımlılıklarını incele. Kapsamı yalnızca gerektiğinde genişlet.
3. Mevcut kodu kullan. Görevi karşılayan en küçük değişikliği yap.
4. Değişen alanı uygun testle doğrula. Cihaz testi bekliyorsa belirt.
5. Türkçe ve kısa rapor ver. Değişikliği, doğrulamayı ve varsa açık sorunu yaz.

## Kopyalanabilir görev şablonu

```text
CODEX.md rehberini uygula.
Görev: [Tek iş veya plandaki tarih ve görev adı]
Beklenen sonuç: [Kullanıcı ne yapabilmeli?]
Kapsam: [Ekran veya modül, biliniyorsa]
Doğrulama: [Beklenen test ya da cihaz kontrolü]
```

Örnek: CODEX.md rehberini uygula. Ana ekrandaki “Hedefi söyle” eyleminin TalkBack etiketini düzelt. Etiket eylemi anlaşılır biçimde söylesin. İlgili testi çalıştır ve cihaz doğrulaması bekliyorsa belirt.
