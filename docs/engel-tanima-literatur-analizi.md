# Engel tanıma modelleri ve veri setleri — literatür analizi

Tarih: 21 Aralık 2026. Kapsam: durağa yürüyüş sırasında engel algılama ve
görsel ulaşım işaretleri. Bu belge literatür incelemesi ve G02/G07 için veri
kaynağı değerlendirmesidir. Önerilen eğitim deneyleri [çalışma planında](model-egitimi-calisma-plani.md)
yer alır. Hedef sınıflar [etiketleme rehberindeki](../benchmark/etiketleme-rehberi.md)
32 sınıftır. Veri setleri indirilerek veya model eğitilerek doğrulanmadı.

## Akademik çalışmalar

| Çalışma | Model ve eğitim | Veri ve sonuç | Projeyle ilişkisi |
|---|---|---|---|
| SideGuide, Park vd. (2020) [1] | Nesne tespiti, örnek segmentasyonu ve stereo eşleştirme karşılaştırmaları | 350 bin kutu etiketli görüntü, bunların 100 bini poligon maskeli; 180 bin stereo çift | Yaya görüşü, örtülmeler ve derinlik araştırması. İndirme için başvuru gerekir. |
| CNN-Based Wearable Assistive System (2021) [2] | YOLOv5s, segmentasyon ve ZED 2 stereo derinlik | COCO'nun bir bölümüyle Taoyuan istasyonu çevresinden özel görüntüler birleştirildi. Küçültülen nesne kutusundaki derinliklerin medyanı kullanıldı. | Nesne tespiti ile mesafe ve risk değerlendirmesinin birleştirilmesi |
| WOTR, Xia vd. (2023) [3] | YOLOv7 tabanlı PC-YOLO. ELAN bloğu, tespit başlığı ve kutu regresyonu geliştirildi. | 13.928 görüntü, yaklaşık 190 bin nesne, 20 sınıf; WOTR ve Pascal VOC üzerinde karşılaştırma | Yaya ortamındaki genel veri setlerinde eksik sokak engelleri |
| Multi-Modal System for Walking Safety (2024) [4] | Hazır YOLOv5n/s ağırlıklarından fine-tuning, 100 epoch, batch 16, 640×640. Bulanıklık ve gürültü artırımı. | Roboflow + özgün çekim; 11.499 train, 1.085 val, 262 test. Duba, geçit ve iki yaya ışığı durumu. Jetson Nano uygulaması. | Küçük hedef veri setiyle hafif modellerin karşılaştırılması |
| XR Smart Glasses (2025) [5] | YOLOv8n, 100 epoch, batch 16, 640×640, LR 0,01; engel eğitiminde augmentation uygulanmadı. | AI Hub Walking on the Sidewalk: 296.949 engel verisi + 31.623 özgün görüntü. Duba recall 0,750, tabela 0,738, otomobil 0,914. Engel çıkarımı 155 ms, bütünleşik model 583 ms. | Sınıf bazlı kaçırma ve cihaz maliyetinin ayrı incelenmesi |
| Curb Alerting, Ruan vd. (2025) [6] | YOLOv8-Seg, 70 epoch, poligon etiketleri | New York'ta yaklaşık 3 bin yaya perspektifli kaldırım kenarı görüntüsü, katılımcılarla pilot uyarı deneyi | Kaldırım kenarı ve yüzey geometrisi için segmentasyon |
| ROD, Zandi vd. (2026, ön baskı) [7] | COCO başlangıç ağırlıkları, 6 hafif YOLO, 100 epoch, batch 128, 640×640, patience 20, cosine decay, mixed precision, seed 42 | 29 kaynak + Tahran/Toronto çekimleri; 24.326 görüntü, 40.195 kutu, 25 sınıf. YOLO12n recall 0,889, YOLO26n precision 0,925, YOLOv9t AP50 ortalaması 0,882. SAM 3 ve CVAT etiketleri insan kontrolünden geçirildi. | Veri birleştirme, yarı otomatik etiketleme ve sınıf bazlı recall karşılaştırması |
| Embedded implementation (2023) [8] | Geliştirilmiş YOLOv5, kanal budama ve eğitim sonrası nicemleme | İç/dış ortam verisi ve Xilinx gömülü platform | Android için sıkıştırma adaylarını değerlendirme gerekçesi |
| Crucial Object Recognition (2024) [9] | Yedi mevcut görsel modelin değerlendirmesi | 21 yürüyüş videosu, 90 erişilebilirlik nesnesi, odak grup. Genel modeller önemli hedefleri yeterince tanımadı. | Yerel veri ve görme engellilere özgü sınıfların gerekçesi |

WOTR için tam hiperparametreler, SideGuide için ayrıntılı sınıf eşlemesi
ve Curb Alerting görüntülerinin erişilebilirliği doğrulanmadı. ROD ön baskıdır.
Çalışmaların farklı veri, metrik, donanım ve test koşullarındaki sonuçları
doğrudan sıralama amacıyla kullanılmaz. Literatürdeki 155 ms çıkarım süresi
projenin analizden ses isteğine P95 ölçümüyle aynı kapsamda değildir.

## 32 sınıfın veri kaynaklarına eşlemesi

D = yayımlanmış sınıf adı doğrudan adaydır, K = kapsam/geometri/yerel görünüm
kontrolü gerekir, Y = özgün veri öncelikli. Bu sınıflandırma örnek sayısının
yeterliliğini veya kullanım lisansını doğrulamaz.

| Sıra | Proje sınıfı | Kaynak etiketleri (aday) | Durum |
|---:|---|---|:---:|
| 1 | Kişi | COCO person; WOTR person; VIDVIP person; ROD Person | D |
| 2 | Bisiklet | COCO bicycle; WOTR bicycle; VIDVIP bicycle; ROD Bike | D |
| 3 | Araba | COCO car; WOTR car; VIDVIP car; ROD Car | D |
| 4 | Motosiklet | COCO motorcycle; WOTR motorcycle; VIDVIP motorbike; ROD Motorcycle | D |
| 5 | Otobüs | COCO bus; WOTR bus; VIDVIP bus; ROD Bus | D |
| 6 | Kamyon | COCO truck; WOTR truck; VIDVIP truck; ROD Truck | D |
| 7 | Trafik ışığı | COCO traffic light; WOTR red_light/green_light; VIDVIP traffic_light | D |
| 8 | Yangın musluğu | COCO fire hydrant; WOTR fire_hydrant; ROD Fire hydrant | D |
| 9 | Dur levhası | COCO stop sign | D |
| 10 | Kuş | COCO bird | D |
| 11 | Kedi | COCO cat | D |
| 12 | Köpek | COCO dog; WOTR dog; ROD Dog | D |
| 13 | Valiz | COCO suitcase | D |
| 14 | Sandalye | COCO chair; ROD Chair | D |
| 15 | Kanepe | COCO couch | D |
| 16 | Saksı bitkisi | COCO potted plant; ROD Plant Pot (bitki içerdiği kontrol edilmeli) | D |
| 17 | Cep telefonu | COCO cell phone | D |
| 18 | Direk | WOTR pole; VIDVIP pole; ROD Electrical Pole | D |
| 19 | Yol babası | WOTR warning_column (kontrol); VIDVIP bollard | D |
| 20 | Çöp kutusu | WOTR ashcan; ROD Dustbin | D |
| 21 | Bariyer | WOTR roadblock; VIDVIP guardrail/fence; ROD Guard rail; kapsamı kontrol et | K |
| 22 | Trafik konisi | WOTR reflective_cone; VIDVIP safety-cone; ROD Traffic Cone | D |
| 23 | Elektrikli scooter | MicroVision e-scooter, e-scooterist (kişi ve araç ayrılır) | K |
| 24 | Merdiven | VIDVIP stairs; ROD Stairs | D |
| 25 | Kaldırım kenarı | Curb Alerting poligonları (erişim ve çizgi/kutu dönüşümü); yerel çekim | K |
| 26 | Çukur | Roadway Obstacle potholes; yerel yaya perspektifi | K |
| 27 | Açık rögar | ROD Manhole; durum kontrolü, kapalı kapak zor negatif; yerel çekim | K |
| 28 | Ağaç | WOTR tree; VIDVIP tree; ROD Tree | D |
| 29 | Kapı | VIDVIP door | D |
| 30 | Durak tabelası | VIDVIP bus_stop_sign; ESHOT yerel tabela çekimleri | K |
| 31 | Durak kabini | İzmir özgün çekimleri | Y |
| 32 | Yaya geçidi | WOTR crosswalk; VIDVIP crosswalk; ROD Pedestrian crosswalk | D |

17 hedef COCO'da doğrudan bulunur. Ek kaynaklar için 25 D, 6 K ve 1 Y
sınıfı vardır (32 toplam). ROD'un 2.501 Manhole kutusunun tamamının açık
rögar olduğu varsayılmaz. Tek bir durak etiketi tabela ve kabine otomatik
ayrılmaz. Trafik ışığı durum etiketleri ortak ışık sınıfına ancak geometri
uygunsa aktarılır. Sınıf numaraları burada tablo sırasıdır, eğitim kimliği
[G02 rehberine](../benchmark/etiketleme-rehberi.md) göre ayrıca sürümlenir.

## Veri kaynakları ve erişim

| Kaynak | Biçim/erişim | Hazırlama notu |
|---|---|---|
| COCO 2017 [10] | JSON, resmi train/val; mevcut YOLO pilotu | Görüntü bazlı lisansları sakla |
| WOTR [3] | Pascal VOC, train/val/test listeleri, yayıncı indirme bağlantısı | Etiket adlarını XML'den doğrula |
| ROD [7] | YOLO, 19.186/3.511/1.629 görüntü | Kaynak koleksiyon çakışması, sınıf durumu ve lisansları kontrol et |
| VIDVIP [11] | Darknet/YOLO, 39 sınıf sözlüğü; model sürümleri | Sürüm, erişim, sınıf sayıları ve split'i doğrula |
| MicroVision [12] | YOLO, beş sınıf | Hareketli scooter sürücüsünü ayrı kişi ve scooter olarak yeniden etiketle |
| Roadway Obstacle [13] | 3.427 görüntü, altı yüzey sınıfı | Pothole etiketleri, kamera açısı ve kapakları incele |
| SideGuide [1] | Başvuru ile erişim, kutu/mask/stereo | İzin ve sınıf kapsamı doğrulandıktan sonra değerlendir |
| Curb Alerting [6] | Makalede özel poligon seti | İndirme ve kullanım koşulları doğrulanmadı |

## Eğitim yöntemleri ve projede kullanılma gerekçeleri

| Yöntem | Literatürdeki uygulama | Planlanan deney ve gerekçe |
|---|---|---|
| Transfer öğrenme | [4], [7] hazır YOLO ağırlıkları | Görsel özellikleri yeniden kullanıp özel sınıflara uyarlamak; COCO örneklerini karışımda tutarak unutmayı ölçmek |
| Ortak etiket sözlüğü ve veri birleştirme | [2], [3], [7] genel + özel kaynaklar | Etiket kapsamı, eksik kutular ve örnek dağılımını düzelterek 32 sınıfı öğrenmek |
| Veri artırımı | [4] bulanıklık/gürültü; [5] geniş veriyle artırımsız eğitim | Hareket bulanıklığı, ışık, gürültü, ölçek, küçük dönüş, yatay çevirme; sınıfa uygun mosaic, son 10 epoch kapatmayı karşılaştır |
| Yarı otomatik etiketleme | [7] SAM 3 + insan kontrolü/CVAT | Kutu adaylarıyla iş yükünü azaltma; belirsiz geometri ve eksik nesneleri elle düzeltme |
| Segmentasyon | [1], [2], [6] kaldırım ve geometrik bilgi | Kutu modelinin kaldırım/çukur başarısı yetersizse maske/çizgi ile kontrollü karşılaştırma |
| Sıkıştırma | [8] budama ve nicemleme | ONNX FP32 referans, uygun FP16/INT8 adaylarını sınıf recall ve cihaz gecikmesiyle karşılaştır |

Sıfırdan eğitim veya katman dondurma ayrı bir deney olarak değerlendirilebilir.
İlk temel deney tüm uyumlu ağırlıklarla fine-tuning'dir. Model büyüklüğü ve
eğitim maliyetini aynı test setinde ölçmeden daha ağır mimariye geçilmez.

## Kaynakça

1. Park vd. (2020), SideGuide, IROS. [Makale, proje ve erişim](https://ytaek-oh.github.io/sideguide).
2. A CNN-Based Wearable Assistive System for Visually Impaired People Walking Outdoors (2021). [Applied Sciences 11(21), 10026](https://doi.org/10.3390/app112110026).
3. Xia vd. (2023), A dataset for the visually impaired walk on the road. [Displays 79, 102486](https://doi.org/10.1016/j.displa.2023.102486); [WOTR etiketleri](https://github.com/kxzr/WOTR).
4. Multi-Modal System for Walking Safety for the Visually Impaired (2024). [Applied Sciences 14(17), 7643](https://doi.org/10.3390/app14177643).
5. YOLOv8-Based XR Smart Glasses Mobility Assistive System (2025). [Electronics 14(3), 425](https://doi.org/10.3390/electronics14030425).
6. Ruan vd. (2025), Multi-faceted sensory substitution using wearable technology for curb alerting. [Makale](https://doi.org/10.1080/17483107.2025.2463541); [ön baskı](https://arxiv.org/abs/2408.14578).
7. Zandi vd. (2026), ROD-Dataset. [Ön baskı ve eğitim yöntemi](https://arxiv.org/html/2611.00681v1); [yazar veri seti sayfası](https://walksentry.com/dataset); [veri DOI](https://doi.org/10.57967/hf/9144).
8. Embedded implementation of an obstacle detection system for blind and visually impaired persons' assistance navigation (2023). [Computers and Electrical Engineering 108, 108714](https://doi.org/10.1016/j.compeleceng.2023.108714).
9. A Dataset for Crucial Object Recognition in Blind and Low-Vision Individuals' Navigation (2024). [Ön baskı](https://arxiv.org/abs/2407.16777).
10. [COCO resmi indirme sayfası](https://cocodataset.org/#download); [etiket sözlüğü](https://github.com/ultralytics/ultralytics/blob/main/ultralytics/cfg/datasets/coco.yaml).
11. VIDVIP (2021). [Makale](https://www.jstage.jst.go.jp/article/jrobomech/33/5/33_1135/_article/-char/en); [39 sınıf etiketi](https://github.com/TetsuakiBaba/VIDVIP/blob/main/dataset/labels/names_c39.txt).
12. MicroVision. [Akademik proje ve etiket sözlüğü](https://microlab-chalmers.github.io/microvision-dataset/).
13. Real-Time Roadway Obstacle Detection for Electric Scooters (2025). [Makale](https://arxiv.org/abs/2504.03171); [veri](https://zenodo.org/records/14583718).
14. Ultralytics. [Fine-tuning](https://docs.ultralytics.com/guides/finetuning-guide), [eğitim parametreleri](https://docs.ultralytics.com/modes/train), [veri artırımı](https://docs.ultralytics.com/guides/yolo-data-augmentation).
