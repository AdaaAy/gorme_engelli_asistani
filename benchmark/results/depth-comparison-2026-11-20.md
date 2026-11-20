# Derinlik yükü karşılaştırması · 20 Kasım 2026

Samsung Galaxy Tab A9+ (SM-X210), debug uygulamasında derinlik hesabı
açık ve kapalı oturumlar kaydedildi. Süreler oturumdaki ilk ve son olay
arasındaki farktır. Sahne ve tespit modeli seçimi kayıtla belgelenmedi.

| Oturum kimliği | Derinlik hesabı | Süre (s) | Analiz karesi | Ses örneği | Ses isteği P95 (ms) | Model çıkarımı P95 (ms) | Callback aralığı P95 (ms) |
|---|---|---:|---:|---:|---:|---:|---:|
| `067a8067-33d0-4e51-89a0-f7eea025d754-depth-on` | Açık | 48,7 | 275 | 3 | 199,1 | 160,9 | 108,1 |
| `e9981dd7-8e67-480b-9c72-eadd4258e78d-depth-off` | Kapalı | 4,2 | 34 | 1 | 201,2 | 124,3 | 61,8 |
| `7aa6b3e5-e700-49bc-8548-a46a377a3ee2-depth-on` | Açık | 37,6 | 221 | 4 | 313,4 | 152,5 | 93,4 |
| `c825b773-2daa-491a-80ce-cfc83121d68c-depth-off` | Kapalı | 4,5 | 34 | 2 | 271,0 | 151,3 | 53,0 |

Kapalı oturumlar 4–5 saniye sürdüğünden hızlanma değerlendirmesi için aynı sahnede
daha uzun kayıt gerekiyor. Ses P95 örnek sayıları her oturumda az.
Sonuçlar ilk açılış yükünden etkilenebilir.

İlk açık oturumdaki ses isteklerinin aralıkları 15,02 ve 15,03 saniye.
İkinci açık oturumda 0,65 saniyelik ilk aralığın ardından 15,16 ve 15,11
saniyelik aralıklar kaydedildi. İlk kesinti uyarısı tekrar aralığını aşabilir.
Olaylar anons nedenini içermediğinden kısa aralığın nedenini bu kayıtla
doğrulamak mümkün olmadı.

Sonraki adım, aynı model ve sahnede derinlik hesabını kapalı tutarak yaklaşık
bir dakika kayıt almak ve açık oturumla karşılaştırmak.

## Uzun kapalı oturumla karşılaştırma

Sonraki denemede kapalı hesap oturumu 91,9 saniyeye ulaştıktan sonra kayıt
durduruldu. Aşağıdaki değerler kapanmış ham kayıttan yeniden hesaplandı.

| Ölçüm | Açık | Kapalı |
|---|---:|---:|
| Oturum kimliği | `b352da04-7eb1-4059-a957-d6d228713c12-depth-on` | `fa3b2277-4f1f-4ef5-9325-74421305643e-depth-off` |
| Süre (s) | 102,5 | 91,9 |
| Analiz karesi | 585 | 817 |
| Eşleşen ses örneği | 6 | 8 |
| Analizden ses isteğine P50 (ms) | 194,9 | 144,2 |
| Analizden ses isteğine P95 (ms) | 244,5 | 257,9 |
| Model çıkarımı P95 (ms) | 153,9 | 96,7 |
| Görüntü hazırlama P95 (ms) | 40,9 | 29,6 |
| Kare bekleme P95 (ms) | 42,2 | 41,0 |
| Kamera callback aralığı P95 (ms) | 66,8 | 50,2 |

Kapalı oturumda model çıkarımı P95'i yaklaşık yüzde 37 azaldı.
Ses isteğine kadar geçen süre için P95 iyileşmesi bu örneklerde görülmedi.
Her iki ses örnek kümesi küçük ve P95 en yavaş eşleşmeye eşit.
Kapalı oturumun en yavaş ses örneğinde model çıkarımı 201,8 ms sürdü.
Açık oturumda bir ses isteğinin analiz başlangıcıyla eşleşmesi yoktu.

Model ve sahne bilgileri kayıtla belgelenmediğinden bu gözlem kontrollü
model karşılaştırması olarak sunulamaz. False-safe rate ölçümü bekliyor.
Sonraki inceleme, kapalı hesapta kalan yavaş çıkarımların ilk açılışla
ilişkisini ve kare seçiminin güncelliğini ele alacak.
