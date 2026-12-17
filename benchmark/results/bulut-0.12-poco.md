# Çevre Asistanı 0.12.1 ve önceki saha ölçümleri

## POCO X6 Pro ile 0.11.1 yürüyüşleri

16 Aralık 2026 tarihinde mobil veri ve AI Studio üzerinden standart Robotics ER 2 ile iki yürüyüş kaydedildi. Cihazda bu model için dakikada beş istek ayarı vardı. İki denemede yeni kota hatası görülmedi.

| Ölçüm | Sonuç | Örnek sayısı |
| --- | ---: | ---: |
| Toplam süre | 183,84 sn | 2 yürüyüş |
| Gönderimler arası ortalama | 12,12 sn | 14 aralık |
| Son kareden yanıta ortalama | 5,79 sn | 11 yanıt |
| Son kareden ses başlangıcına ortalama | 6,16 sn | 4 yorum |
| Son kareden sesin tamamlanmasına ortalama | 9,89 sn | 4 yorum |

16 isteğin dördü zaman aşımına uğradı ve biri yolculuk biterken iptal edildi. Gelen 11 yanıttan yedisi kamera açısı veya görüntü değişimi nedeniyle elendi. Dört yorum için Android ses motoru tamamlanma bildirdi. Ses düzeyi, engel tespit doğruluğu ve uyarıların zamanında duyulma oranı bu kayıtlardan belirlenemiyor.

## 0.12.1 doğrulaması

18 Aralık 2026 tarihinde 81 JVM testi geçti. Android Lint 0 hata ve 82 uyarı bildirdi. Bu sürümde yeni cihaz veya saha ölçümü yapılmadı. [Ayrıntılı sonuçlar](../../bulut/TEST_RESULTS.md) · [Deneme rehberi](../../bulut/TEST_PLAN.md)
