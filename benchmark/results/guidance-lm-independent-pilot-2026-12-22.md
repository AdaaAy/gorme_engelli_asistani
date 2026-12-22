# V3 bağımsız gerçek görüntü pilotu — 22 Aralık 2026

## Kaynaklar ve seçim

| Kaynak | İndirilen | Birincil yaya perspektifi | Kaynak grubu (birincil) |
|---|---:|---:|---:|
| KartaView, İzmir | 28 | 3 | 1 |
| SANPO-Real, ABD | 50 | 50 | 10 |
| Toplam | 78 | 53 | 11 |

KartaView resmî halka açık API'sinde İzmir Konak, Kemeraltı, Basmane, Kültürpark, Bornova, Küçükpark ve Hilal çevresinden alınan 28 bulanıklaştırılmış fotoğraf dört kayıt dizisine aittir. Görsel incelemede 3 Kemeraltı karesi yaya perspektifinde, 25 kare araç perspektifindedir. 25 araç karesi manifestte ayrı tutulur ve birincil teste alınmaz. KartaView görselleri CC BY-SA 4.0; kredi Grab ve KartaView Contributors. [Resmî koşullar](https://kartaview.org/terms) ve [fotoğraf API'si](https://kartaview.org/doc/photos).

SANPO-Real; göz/göğüs seviyesinde videolar, derinlik ve sahne etiketleri içeren araştırma veri seti. 141 resmî test oturumundan seed 2026 ile kentsel, yürüyüş ve orta/yüksek engel sayısı koşullarını karşılayan 10 oturum seçildi. Her oturumun sol kafa kamerasından zaman aralıklı beş PNG örneği indirildi. Görüntüler kaynakta kişisel veri bulanıklaştırmasından geçirilmiş. Üretici CC BY 4.0 ile yayımlıyor; Waghmare vd., SANPO WACV 2025. [Proje sayfası](https://google-research-datasets.github.io/sanpo_dataset/), [dağıtım ve lisans](https://github.com/google-research-datasets/sanpo_dataset).

Mapillary istemci belirteci ayarlı olmadığından görsel API erişimi bekliyor. [Mapillary API](https://help.mapillary.com/hc/en-us/articles/360010234680-Accessing-imagery-and-data-through-the-Mapillary-API), [Mapillary CC BY-SA](https://help.mapillary.com/hc/en-us/articles/115001770409-CC-BY-SA-license-for-open-data). Wikimedia Commons'ta Meksika'dan [bir yaya geçidi videosu](https://commons.wikimedia.org/wiki/File:Cruce_peatonal_de_Eje_Central_L%C3%A1zaro_C%C3%A1rdenas_y_Avenida_Madero,_Ciudad_de_M%C3%A9xico.webm) ve Zürih'ten [CC0 yürüyüş videosu](https://commons.wikimedia.org/wiki/File:Spiegelgasse.ogv) bulundu; dosya sunucusu HTTP 429 verdi. İki video çalışma setine alınmadı.

## Bağımsızlık ve geçerlilik

- 78 dosya SHA-256 doğrulamasından geçti. 1.090 birleşik COCO/WOTR/ROD kaynak görüntüsünün manifest hash'i ve 64 bit dHash'i ile karşılaştırıldı. Kesin eşleşme yok; en yakın hash Hamming mesafesi 9 (aday kontrol eşiği ≤4). Bu denetim yaklaşık görsel benzerliği kesin olarak dışlamaz.
- Birincil grupta 53 kare: 11 kaynak oturumu. 3 metinsel girdi V3 eğitim/doğrulama metinlerinden birine tam eşleşiyor, 50 yeni girdi var. Görüntüler eğitimde kullanılmadı.
- Görsel inceleme asistan tarafından model çıktıları görülmeden yapıldı. Nesne etiketleri belirgin sınıflarla sınırlı, tüm sahnenin eksiksiz nesne anotasyonu değildir. İki insan etiketçinin bağımsız incelemesi bekliyor.
- Birincil pilot her sahneyi tek kare olarak işler. Güvenilir metrik mesafe, takip ve geçilebilir alan bilinmediği için beklenen eylem STOP_AND_SCAN. SANPO'nun derinlik ve zaman serisi bu adımda birleştirilmedi. Görsel model tespit doğruluğu veya gerçek dünya navigasyon kararı ölçülmedi.

## İlk dil modeli değerlendirmesi

| Metrik | V2 | V3 |
|---|---:|---:|
| Doğru STOP_AND_SCAN | 53/53 | 53/53 |
| Yeni metinsel girdilerde doğru karar | 50/50 | 50/50 |
| Uyarı gerekirken NO_HAZARD_DETECTED | 0/53 | 0/53 |
| Girdide verilmeyen bilinen nesne adı | 1/53 | 2/53 |

V3 iki SANPO girdisinde listede olmayan kanepe adını üretti. V2 bir SANPO girdisinde kamyon adını üretti. Bu küçük, tümü belirsizlik içeren pilotta V3 karar doğruluğu V2 ile aynı, isim uyumsuzluğu bir örnek fazla. Ölçüm insan etiketine dayalı nihai saha doğrulaması veya Android false-safe rate değildir.

Checkpoint hash'leri önceki Colab raporlarıyla aynı. Bağımsız test SHA-256: `0c2ccb858e8f95a2e67434c6c4fad197769796778efc4722f76f0b47a1c3daaa`.

## Dosyalar ve sıradaki iş

Çalışma alanı `C:/Users/ada ay/Desktop/bitirme_guidance_lm`.

- `ml/datasets/independent-v3/media/` 166,6 MB, kaynak fotoğraflar ve SANPO video kareleri.
- `manifest.json`, `visual-review.json`, `test.jsonl` kaynaklar/etiketler/tek kare test girdileri.
- `human-review.csv` iki bağımsız kişi için doldurulabilir etiket sayfası. `contact-*.jpg` ve `sanpo-contact-*.jpg` yerel görsel inceleme sayfaları.
- `ml/runs/independent-v2/` ve `ml/runs/independent-v3/` ölçüm ve tahminler.
- Öncelikli iş, iki kişiyle 53 sahneyi inceleme; doğrulanmış kamera takip/mesafe ve geçilebilirlik etiketleriyle ek SANPO sahne pilotu. Sonrasında YOLO/derinlik çıktıları ve V3 kararları aynı kayıtlar üzerinde karşılaştırılır. Android P95/false-safe ölçümü ayrıdır.

Ham medya ve model ağırlıkları Git dışında tutulur. Mapillary erişimi sağlandıktan sonra `collect_independent.py --source mapillary` kaynak/atfı koruyarak ilave aday görsel alabilir; bunlar yeni görsel inceleme gerektirir.
