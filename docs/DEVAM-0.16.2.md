# Adım 0.16.2 · Devam notu

Tarih: 28 Aralık 2026. [0.13.0 notundan](DEVAM-0.13.0.md) sonra eklenenler. O nottaki kurulum adımları ve bilinen açıklar geçerlidir.
**Prototip bağımsız yürüyüş için doğrulanmış değildir.**

| Sürüm | Ne eklendi | Kaynak |
|---|---|---|
| 0.14.x | "Yazı oku": tek fotoğraf, ML Kit ile cihazda tanıma, Türkçe seslendirme | [ADR 0025](adr/0025-yazi-okuma-ekrani.md) |
| 0.15.0 | Açılışta sesle mod sorusu: Yürü, Hedefe git, Yazı oku | [ADR 0026](adr/0026-acilista-mod-sorusu.md) |
| 0.16.0 | Google Routes ile yaya ve toplu taşıma rotası, yedek olarak FOSSGIS | [ADR 0029](adr/0029-google-rotalari-adim-icinde.md) |
| 0.16.1 | Uygulama adı Adım, yeni simge, metinlerde "telefon" | |
| 0.16.2 | Rota görüş dışındaysa yeri söylenir: "Rota solunda", "Rota sağında", "Rota arkanda" | Aşağıda |

## Rotanın yeri

Önceden yalnız "Rota görüş alanı dışında" deniyordu ve kullanıcı hangi yana döneceğini bilmiyordu.
Yön GPS ve pusuladan gelir, 54 dereceden fazla sapınca söylenir. Engelden kaçınma yönü değildir ve o yanın boş olduğunu
göstermez. Bip ve "Dur" yine önce gelir. Güncel GPS veya pusula yoksa yön söylenmez.

## Toplu taşıma kapsamı

ESHOT'a özel hat okuma ve durak verisi kapsam dışıdır ([ADR 0013](adr/0013-eshot-kapsam-disi.md)). Toplu taşıma rotası
Google'dan gelir. Uygulama canlı araç konumu bilmez; araç içinde yalnız iniş noktasına yakınlığı izler.

## Cihazda henüz denenmeyenler

- 0.16.2'nin tamamı ve açık havada GPS ile rota izleme.
- Google toplu taşıma akışı, TalkBack ile kullanım, 15–30 dakikalık ısınma.
