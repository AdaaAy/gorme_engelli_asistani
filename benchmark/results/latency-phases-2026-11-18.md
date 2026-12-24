# Engel uyarısı aşama ölçümü · 18 Kasım 2026

Samsung Galaxy Tab A9+ (SM-X210), Android 15, `bitirmeDebug` 0.1.0.
Kullanıcı denemede uyarı sesini duydu. Model seçimi ve sahne koşulları kayıtla
birlikte belgelenmedi.

| Oturum kimliği | Analiz kaydı olan kare | P95 örneği | Analizden ses isteğine P95 (ms) | Filtrelenen uyarı | Kabul edilmeyen istek |
|---|---:|---:|---:|---:|---:|
| `68e22fc8-923f-4238-a98a-cbdaf45695fb` | 45 | 3 | 344,0 | 40 | 0 |
| `c31591b5-3d83-4e43-854d-4f8b8b8ed6ca` | 110 | 6 | 338,6 | 102 | 0 |

İlk oturumdaki bir ses isteğinin analiz başlangıcıyla eşleşmesi yoktu.
Her iki oturumda da az örnek nedeniyle P95 en yavaş eşleşmeye eşit.

| Ölçüm | 1. oturum aşama P95 (ms) | 2. oturum aşama P95 (ms) | 1. oturum en yavaş uyarı (ms) | 2. oturum en yavaş uyarı (ms) |
|---|---:|---:|---:|---:|
| Kamera piksel kopyası | 4,1 | 3,9 | 1,5 | 2,0 |
| Kare bekleme | 168,4 | 42,9 | 168,4 | 173,6 |
| Görüntü hazırlama | 59,0 | 35,4 | 26,1 | 26,3 |
| ONNX çıkarımı | 190,2 | 151,2 | 143,6 | 132,7 |
| Çıktı işleme | 3,3 | 1,7 | 1,3 | 0,9 |

İki oturumun en yavaş uyarılarında en büyük aşama kare beklemeydi.
Sonraki inceleme, tespit çalışırken kamera akışındaki en güncel karenin
işlemeye ne zaman alındığına odaklanacak. Model ve sahne koşullarıyla birlikte
yeniden ölçüm ve false-safe rate doğrulaması bekliyor.
