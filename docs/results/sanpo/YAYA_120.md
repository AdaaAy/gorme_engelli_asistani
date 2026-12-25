# Yaya bakışından 120 sokak görüntüsü

| Özellik | Değer |
|---|---|
| Kaynak | Sagar M. Waghmare ve arkadaşları, [SANPO-Real](https://google-research-datasets.github.io/sanpo_dataset/), WACV 2025 |
| Lisans | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Kaynak ve değişiklik bilgilerini yeniden kullanımda koruyun. |
| İçerik | 27 oturum, 120 farklı RGB görüntü ve aynı boyutta 120 tek kanallı sınıf maskesi |
| Görüş | Baş hizası, sol kamera, özgün 2208 × 1242 PNG |
| Bölüm | Yalnızca resmî eğitim listesinden, mevcut 116 deney oturumunun dışında |
| Kayıt | [Görüntü başına kaynak, lisans, piksel sayıları ve SHA-256 özetleri](yaya_120_kaynaklar.csv) |

## Etiketleme

SANPO'nun `HUMAN_ANNOTATED` işaretli piksel maskeleri kullanıldı. Özgün görüntüler korundu. [Kaynak sınıf haritasına](https://github.com/google-research-datasets/sanpo_dataset/blob/main/sanpo_dataset/lib/labelmap.json) göre maskenin kırmızı kanalındaki değerler aşağıdaki kimliklere dönüştürüldü. Her piksel için sınıf dönüşümü uygulanıp sonuç PNG olarak kaydedildi. Yeni bir elle etiketleme veya bağımsız insan denetimi yapılmadı.

| Sınıf | Kaynak kimliği | Çıktı | Piksel |
|---|---:|---:|---:|
| Taşıt yolu | 1 | 1 | 32.197.994 |
| Kaldırım | 3 | 2 | 44.767.893 |
| Bordür | 2 | 3 | 2.640.441 |
| Engel | 20 | 4 | 5.956.669 |
| Değerlendirme dışı | Kalanlar | 255 | 243.517.323 |

**Engel yalnızca SANPO'nun doğrudan `obstacle` etiketini kapsar.** İnsan, taşıt, direk ve ağaç gibi ayrı sınıflar 255 olarak bırakıldı. Bu maskeler tüm fiziksel tehlikeleri kapsamaz. Dört sınıflı maskede 4 engel anlamına gelir. Uygulamadaki sekiz sınıflı şemada 4 yaya geçididir. İki etiket kümesini doğrudan birleştirmeyin.

## Seçim ve kullanım

Her karede yol ve kaldırım ayrı ayrı en az %1, bordür ve engel ayrı ayrı en az %0,05 alan kaplar. Aynı yürüyüşten alınan görüntüler arasında en az 18 kare numarası farkı var. Oturum başına 1–6 görüntü seçildi. Bu seçim dört sınıfı birlikte incelemeyi kolaylaştırır ve doğal sokak dağılımını değiştirir. Aynı oturumdan gelen görüntüleri aynı bölümde tutun. Farklı oturumlar aynı konumu içerebilir.

[Derleme betiği](../../../sanpo_colab/pedestrian_sample.py) Python, requests, Pillow ve NumPy kullanır. Proje kökünden `python sanpo_colab/pedestrian_sample.py` komutuyla çalışır. Görüntüler `reports/pedestrian_120/rgb`, maskeler `reports/pedestrian_120/labels` altındadır. CSV'deki `id` iki klasörde de dosya adının uzantısız halidir. Kaynak maskeler ve oturum bilgileri yerel önbellekte kalır. Git'e yalnızca metin ve sayısal kayıtlar girer.
