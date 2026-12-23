# Codex çalışma rehberi

## Proje

- Çalışma alanı: Görme Asistanı Android toplu taşıma asistanı (`android/`).
- Depo ve güvenlik kuralları: [AGENTS.md](AGENTS.md) ve [CLAUDE.md](CLAUDE.md).
- Güncel durum: [docs/README.md](docs/README.md).
- Görevler: [geliştirme ve doğrulama planı](docs/gelistirme-ve-dogrulama-plani.md).
- Mimari kapsam ve deney sınırları: [ADR kayıtları](docs/adr/README.md).
- Android komutlarını `android/` içinde çalıştır; çalışmayı görev dalında ve PR üzerinden yürüt.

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

Örnek: CODEX.md rehberini uygula. Ana ekrandaki “Engel uyarısı” eyleminin TalkBack etiketini düzelt. Etiket eylemi anlaşılır biçimde söylesin. İlgili testi çalıştır ve cihaz doğrulaması bekliyorsa belirt.
