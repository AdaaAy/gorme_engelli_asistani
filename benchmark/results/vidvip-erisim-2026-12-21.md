# VIDVIP — kaynak ve erişim incelemesi

Tarih: 21 Aralık 2026. Çalışma planı Aşama 4. Durum: açık kaynak sınıf sözlüğü ve istatistikleri denetlendi; veri arşivi erişimi ve birleşim izni bekliyor.

## Özgün kaynak

VIDVIPo, Japonya'da yaya görüş açısına odaklanan 39 sınıflı nesne tespiti veri setidir. [Yazar proje sayfası](https://tetsuakibaba.jp/project/vidvip/) 24 Nisan 2023 tarihli 30.471 görüntü ve 520.098 kutu bildiriyor. [2021 makalesi](https://doi.org/10.20965/jrm.2021.p1135) farklı bir anlık sürüm için 32.036 görüntü ve 538.747 kutu bildiriyor. Sayılar birbirinin yerine kullanılmamalı.

Resmî [sınıf sözlüğü](https://github.com/TetsuakiBaba/VIDVIP/blob/main/dataset/labels/names_c39.txt) 39 satır olarak indirildi ve mevcut 26 sınıf sözlüğüyle karşılaştırıldı. Kaynak Git commit `b3cfe8bac1cdefe0bba9a668d03fb6e86beb4d2b`. Ham görüntüler veya görüntü başına etiketler public GitHub ağacında bulunamadı. Açık sözlük, yayımlanan sınıf grafiği, kullanım şartları ve kamuya açık bölme listeleri `bitirme_projesi/ml/datasets/vidvip-cache/` içinde saklandı.

## Dört hedef sınıf

24 Nisan 2023 tarihli [resmî sınıf dağılım grafiğindeki](https://tetsuakibaba.jp/project/vidvip/images/vidvipo_barplot.png) kutu sayılarıdır; yerel görüntü sayımı değildir.

| VIDVIPo ID | Kaynak sınıf | Kutular | Proje aday ID | Karar |
|---:|---|---:|---:|---|
| 26 | door | 856 | 26 | Kapı aday sınıfı |
| 30 | bus_stop_sign | 571 | 27 | Durak tabelası aday sınıfı; taşıyıcı direk ayrı etiketlenmeli |
| 17 | stairs | 2.801 | 24 | Merdiven, mevcut sınıfı genişletme adayı |
| 29 | bollard | 14.534 | 18 | Yol babası, mevcut sınıfı genişletme adayı |
| 19 | steps | 68.894 | 24 | Tek basamak etiketleri için görsel geometri incelemesi gerekli |

39 etiketi kapsayan [aday eşleme](../../ml/configs/vidvip-c39-candidate-map.json) hazırlandı. `stairs` ve `steps` aynı kaynak sınıfı değildir. Aynı merdiven kolunun basamak kutuları G02 gereği uygun geometrili tek kutuya dönüştürülmelidir. `guardrail/fence`, `signal_red/signal_blue` ve `bicycler` kapsamları da örnek görüntülerle incelenecek. Durak tabelası levhayı, kabin ayrı durak yapısını kapsar. Japon durak tabelalarının İzmir ESHOT görünümleriyle farklılığı yerel çekim gereksinimini korur.

## Özgün bölme incelemesi

Yazarın kamuya açık GitHub deposunda bulunan `train.txt`, `validation.txt`, `test.txt` örnek listeleri 31.519/4.534/1.118 benzersiz yol içeriyor. Toplam 37.171 yolun tam yol kesişimi sıfır. Bu listelerde birden çok kaynak dizini/sürümü (`c39` ve `c50` dahil) referanslanıyor; 2023 39 sınıflı indirilecek arşivin split listeleri oldukları doğrulanmadı. Örnek kaynak scripti görüntüleri rastgele train/val/test'e ayırır. Listelerin 153 kaynak üst klasöründen 152'si birden fazla bölmede görülüyor. Üst klasör çekim oturumu için aday gruptur; dosya isimleri ve yakın tekrar görsel denetimiyle doğrulanmalı. İzinli arşivde özgün bölmeleri tutarak bölmeler arası aynı oturum/tekrar gruplarında test önceliği uygulanmalı; örnek listeler otomatik olarak final split kabul edilmemeli.

## Erişim ve birleşim koşulu

[Resmî VIDVIP şartları](https://tetsuakibaba.jp/project/vidvip/terms_of_use.html) (26 Mayıs 2023), ticari olmayan araştırma kullanımını tanımlar; her kullanıcı için başvuru, üçüncü taraf aktarımı ve değişiklik için kısıtlar içerir. Madde 2, başka bir veri setiyle birleştirmeyi izin gerektiren kullanım olarak sayar. Bu proje için başvuru ve yazılı birleşim/değişiklik izni gereklidir. Colab'a yükleme ve eğitilmiş modelin araştırma/demonstrasyon paylaşımı da başvuruda açıklanmalı; doğrudan bulut yükleme izni henüz doğrulanmadı. [Resmî veri seti başvuru formu](https://forms.gle/mDZPquNswKEwhv3w8).

Başvuruya yönelik İngilizce metin [VIDVIP hazırlık rehberinde](../../ml/VIDVIP.md). Araştırma hedefleri için izin beklerken mevcut 26 sınıflı veri seti kullanılabilir. Alternatif olarak GuideCaneOD kaynağı VIDVIP/WOTR türevi örnekleri için izin aldığını beyan ediyor ve merdiven/yol babası içeriyor; kapı ve özel durak tabelası sınıfları yok, özgün görüntü kullanım/başka veri setiyle birleşim koşulları ayrıca doğrulanmalı. [GuideCaneOD](https://github.com/yolo0731/GuideCaneOD).

## Sonuç ve ilerleme

- Teknik olarak yalnız açık metadata edinildi. Görüntü bazında dağılım, koordinat kontrolü, görsel etiket denetimi, yakın tekrar ve birleşim için izinli arşiv gerekli. 28 sınıflı veri seti henüz üretilmedi.
- Mevcut 26 sınıflı adayın manifesti `coco-wotr-rod26-v1/manifest.json`; 1.090 görüntü ve 6.713 kutu. Mevcut train/val/test sınıf sayımları önceki [ROD raporunda](rod-2026-12-21.md).
- Aşama 4'ün kalan işi, başvuru/izin belgesi ve arşiv sağlandıktan sonra 39 sınıf sözlüğü ile sürüm/split eşlemesi; 26/27 yeni ID adayları ve mevcut 18/24 hedeflerine doğrulanmış kutular; kaynak oturum, orijinal dosya/etiket hash'i ve izin koşulları kaydedilerek birleşim. Sonrasında 28 sınıflı teknik denetim ve görsel kontrol yapılır.
