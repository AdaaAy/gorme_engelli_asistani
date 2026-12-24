# Engel uyarısı ilk cihaz ölçümü

İki debug oturumu, KameraX analiz callback'i girişinden ses motorunun kabul ettiği
ilk isteğe kadar geçen süreyi ölçtü. Denemede uyarı sesi duyulduğu bildirildi.
Cihaz modeli, APK sürümü, model seçimi ve sahne ayrıntıları bu kayıtla belgelenmedi.

| Oturum kimliği | Analiz edilen kare | P95 örneği | P50 (ms) | P95 (ms) | Kabul edilen istek | Filtrelenen uyarı | Kabul edilmeyen istek |
|---|---:|---:|---:|---:|---:|---:|---:|
| `b517d06a-0f39-4dc9-8df4-626ad9945c84` | 383 | 16 | 194,1 | 326,7 | 17 | 367 | 0 |
| `039d5e00-7234-403c-acec-8baaff744989` | 49 | 3 | 173,3 | 263,3 | 3 | 45 | 0 |

İlk oturumda bir ses isteği eşleşen analiz başlangıcı bulunmadığı için P95'e
girmedi. İkinci oturumda üç örnek olduğundan P95 en yavaş örneğe eşittir.
İlk oturumun en yavaş eşleşmesinde analiz başlangıcından tespit sonucuna kadar
323,5 ms, risk kararından ses isteğine kadar 2,6 ms geçti.

Bu ön ölçümde hoparlörün ses çıkış anı ve false-safe rate ölçülmedi.
Sonraki denemede [aşama ölçümlerini](../README.md#cihaz-üzerinde-gecikme-kaydı)
aynı cihaz, model ve sahnede kaydedip koşulları not edin.
