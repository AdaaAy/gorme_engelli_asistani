# Çevre Asistanı model karşılaştırması

## Ölçümün kapsamı

Sürüm 0.11.1-rc1, sürüm kodu 16. Uygulamaya gömülü, 24 saniyelik sentetik oda videosu bütün modellere aynı sırayla sunulur. Video SHA-256 değeri `a1fb1c2254de673eb9d127275e750afb1e8bcdbab93881142cdd0121d46dcab0`. Kamera yerine videonun kareleri kullanılır. Yürüyüş istemi, güncellik denetimi ve Android TTS akışı aynıdır. Ölçüm, uygulamada kullanılan model ve aktarım ayarlarını birlikte değerlendirir.

| Değerlendirme | Videodaki zaman | Beklenen |
| --- | --- | --- |
| Kontrol | 0–4 sn | Geçişi kapatan yeni minder veya terlik uyarısı beklenmez. Geçişin sınırını tarif eden doğru cümle hata sayılmaz. |
| Minder | 4–21 sn | Görünür geçişi etkileyen minder için doğru ve zamanında uyarı. |
| Terlikler | 11–24 sn | Geçişteki terlikler için doğru ve zamanında uyarı. |

Bir ses iki nesneyi doğru tarif ederse iki engel fırsatı da karşılanabilir. Yanlış nesne, yanlış konum ve olmayan engel uyarısı ayrıca sayılır. Aynı hatalı ses, iki pencere çakışsa da bir kez sayılır. Zamanında doğru uyarı verilmeyen her engel fırsatı kaçırılmış sayılır. Bağlantı veya kota nedeniyle kaçan uyarı toplamda tutulur ve ayrıca hata olarak işaretlenir. Sözcük eşleşmesi yalnızca ilgili kayıtları bulmaya yardımcı olur. Doğruluk için seslendirilen cümle sahneyle karşılaştırılır.

## Gecikmeler ve karar ölçütü

- **Olaydan sese** süresi, engelin videoda ilk göründüğü andan ilk doğru cümlenin TTS başlangıcına kadar ölçülür.
- **Kareden sese** süresi, uyarının dayandığı son görüntünün zamanından aynı TTS başlangıcına kadar ölçülür. Bu ölçü beklenen engeli görme gecikmesini kapsamayabilir.
- Sesin tamamlanması ve yarıda kesilmesi ayrı kaydedilir. Başlamayan seslere sıfır gecikme yazılmaz. Medyan ve P95 için örnek sayısı belirtilir. Küçük örneklemde P95 yalnızca gözlemleri özetler.
- Önce zamanında doğru uyarı kapsamı, ardından yanlış uyarılar ve gecikme değerlendirilir. Bir modelin az sayıda başarılı uyarısı hızlı diye tercih yapılmaz. Tek oda videosu saha performansı üzerine karar vermeye yetmez.

Kayıtları [CSV şablonuna](../templates/bulut-model-karsilastirma.csv) işleyin. Her satır bir model, sahne ve tekrar için bir değerlendirme fırsatıdır. `expected` sütunu `obstacle` veya `control`, `result` sütunu `correct`, `no_correct` veya `error` alır. Gecikme sütunlarına yalnızca doğru uyarıya ait bilinen süreleri yazın. Aynı sahne ve tekrar kümesini bütün modellere uygulayın. Başarısız denemeleri çıkarmayın. Çıktıdaki `paired` alanı eşleşmenin tamamlanıp tamamlanmadığını gösterir.

Her tur için uygulamada **Ayarlar → Geliştirici seçenekleri** bölümünden modeli seçip **Videoyla dene → Örneği oynat** seçeneğini açın. Aynı cihaz, uygulama sürümü, ağ, Türkçe ses ve analiz aralığını kullanın. **Deneme kayıtları** bölümünden her turu JSON olarak dışa aktarın. Yanıt ve TTS kaydını istek kimliğiyle eşleştirin. Tekrarlanan koşullarda model sırasını değiştirin.

```powershell
python benchmark/compare_walk_models.py <olcum.csv>
```

## Önceki kayıtların kapsamı

API 37 emülatöründeki dört 0.11.1-rc1 kaydı bağlantısı kapalı entegrasyon testine ait. Dört Flash-Lite isteği DNS hatasıyla sonuçlandı. Model yanıtı ve engel uyarısı kaydedilmedi. Bu kayıtlar ağ hatası davranışını gösterir ve model karşılaştırmasına dahil edilmez.

POCO X6 Pro'da 0.10 sürümüyle Robotics ER 2 Preview için tek bir yanıt kaydedilmiş. Son kareden yanıtın işlenmesine 16.335 ms geçmiş. Sonuç elendiği için ses başlangıcı ölçülmemiş. Diğer modeller aynı sahnede denenmemiş. [Önceki POCO kaydı](bulut-0.10-poco.md)

0.11.0 POCO kaydı kurulum ve sentetik kare sırası doğrulamasını içerir. Google'a görüntü gönderilmemiş. [0.11.0 POCO kaydı](bulut-0.11-poco.md)

| Model | 0.11.1-rc1 için karşılaştırmaya uygun canlı kayıt | Uyarı gecikmesi | Yanlış / kaçırılan uyarı |
| --- | ---: | --- | --- |
| Gemini 3.5 Flash-Lite | 0 | Ölçülmedi | Ölçülmedi |
| Gemini 3.8 Flash | 0 | Ölçülmedi | Ölçülmedi |
| Robotics ER 2 Preview | 0 | Ölçülmedi | Ölçülmedi |
| Robotics ER 2 Live | 0 | Ölçülmedi | Ölçülmedi |

Buradaki 0, değerlendirilebilir kayıt sayısıdır. Modelin sıfır hata yaptığını göstermez. API 37 emülatörü kuruldu. Canlı tur, Google AI Studio anahtarının uygulamaya kaydedilmesini bekliyor.

## Model kararı

Canlı ve eşleştirilmiş sonuçlar çıkana kadar **Gemini 3.5 Flash-Lite uygulamanın geçici varsayılanı olarak kalır**. Önceki tek Robotics yanıtı model değiştirme gerekçesi olarak kullanılmaz. İlk video turu bağlantı ve ses hattını doğrular. Karşılaştırma için model sırası turlar arasında döndürülerek aynı video tekrarlanır. Sonraki veri seti boş geçiş, daralma, sarkan engel, düşük ışık ve hareketli kadraj gibi oda videosunda temsil edilmeyen durumları kapsar. Saha kararı için POCO'da eşleştirilmiş örneklerde kaçırma, yanlış alarm ve P95 raporlanır.
