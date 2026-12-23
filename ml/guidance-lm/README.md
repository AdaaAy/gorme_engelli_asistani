# Görme Asistanı – yönlendirme dil modeli

7 günlük araştırma prototipi. Model, yapılandırılmış sahne metninden karar tokenı ve Türkçe mesajı otoregresif olarak üretir. Ağırlıklar sıfırdan başlatılır. PyTorch, 4 katmanlı causal Transformer (128 boyut, 4 head, 512 FFN), ağırlığı paylaşılmış token embedding/çıkış, eğitim metinlerinden öğrenilen byte-level BPE (en fazla 2048 token).

## Veri

`prepare.py` 26 sınıflı COCO/WOTR/ROD manifesti ve YOLO etiketlerini okur; görüntü veya metrik derinlik üretmez. Kutu merkezi görüntü sol/merkez/sağ bölgesi olarak kodlanır. Tek kareden zamansal doğrulama veya geçilebilir alan çıkarılamadığı için bu örneklerde güvenli hedef STOP_AND_SCAN. Etiketlerin görsel incelemesi ve kaynak görüntü kullanım koşulları bekliyor. Sentetik örneklerde yol ilişkisi, yakınlık ve takip açıkça varsayımsal olarak tanımlanır. Yönlendirme komutu deneyin kapsamına dahil değildir.

Sabit kaynak bölümleri korunur, aynı metinsel gözlem yalnızca bir bölümde tutulur (test > val > train). Sentetik girdiler benzersizdir; otomatik şablonların genelleme ölçümü sınırlıdır. Nihai doğrulama için ekip tarafından bağımsız etiketlenmiş gerçek video sahneleri gerekir.

Depo kökünde:

```powershell
python ml/guidance-lm/prepare.py --source "C:/Users/ada ay/Desktop/bitirme_projesi/ml/datasets/coco-wotr-rod26-v1" --output ml/datasets/guidance-v2
```

## Colab ve yerel eğitim

`colab.ipynb` dosyasını Colab'a yükleyin, GPU çalışma zamanını seçin ve hücreleri sırasıyla çalıştırın. Hazır zip dosyasında yalnız kod, metinsel senaryolar ve kaynak hash'lerini içeren manifest bulunur. Ağırlıklar ve gerçek görüntüler çalışma paketinde yer almaz. Drive'daki last.pt / best.pt her epoch sonunda güncellenir. Oturum kesilirse aynı run klasörü ve eğitim ayarlarıyla --resume kullanılır; son tamamlanmış epoch'tan devam edilir.

Yerel kullanım:

```powershell
python -m pip install -r ml/guidance-lm/requirements.txt
python ml/guidance-lm/train.py train --data ml/datasets/guidance-v2 --run ml/runs/guidance-v2
python ml/guidance-lm/train.py evaluate --data ml/datasets/guidance-v2 --run ml/runs/guidance-v2
```

Test seçilen checkpoint ile en sonda çalıştırılır. Karar doğruluğu, sınıf recall, tam mesaj eşleşmesi, EOS ve uyarı beklenen senaryolarda NO_HAZARD_DETECTED tahmini ölçülür. Bunlar kontrollü metin verisi ölçümleridir. Android false-safe rate veya P95 uyarı gecikmesi değildir. Android'in mevcut acil uyarı yolu ve RiskAssessor korunur.

## V3 – boş gözlem ve doğru nesneye odaklanma

V2 eğitim/doğrulama verileri korunur. Boş gözlem, eksik bilgi, farklı nesnelerin yanında doğrulanmış yol engeli ve tek karede merkezdeki gözlemi seçme örnekleri eklenir. Aynı yeni nesne kümesinin farklı sıralama ve engel seçimleri aynı yeni veri bölümünde kalır. V2 test dosyası birebir korunur; önceki hata analizi nedeniyle regresyon olarak değerlendirilir. Yeni challenge dosyası ayrı sentetik durum gruplarındandır ve gerçek saha doğrulaması yerine geçmez.

```powershell
python ml/guidance-lm/prepare_v3.py --base ml/datasets/guidance-v2 --output ml/datasets/guidance-v3
python ml/guidance-lm/train.py train --data ml/datasets/guidance-v3 --run ml/runs/guidance-v3 --epochs 5 --batch 64
python ml/guidance-lm/train.py evaluate --data ml/datasets/guidance-v3 --run ml/runs/guidance-v3 --split test
python ml/guidance-lm/train.py evaluate --data ml/datasets/guidance-v3 --run ml/runs/guidance-v3 --split challenge
```

Colab için `colab-v3.ipynb` ve `guidance-colab-v3.zip` kullanılır. Google Drive'da `gorme-asistani/guidance-v3` ayrı bir klasördür. V3 tokenizer ve ağırlıkları sıfırdan eğitilir. Model seçimi doğrulama kaybına göre yapılır. Son iki değerlendirme hücresi dondurulmuş V2 regresyonu ve yeni challenge raporlarını ayrı üretir. Challenge'da beklenen nesne adı, doğrulanmış engel dışında başka nesne adı üretimi ve gözlemde bulunmayan nesne adı üretimi ayrıca sayılır.

V2 checkpoint'ini değiştirmeden yeni challenge üzerinde referans ölçümü almak için `evaluate --data ml/datasets/guidance-v3 --run ml/runs/guidance-colab-v2 --split challenge --reference-challenge` kullanılabilir.

## Bağımsız görüntü pilotu

Yerel veri alanı `ml/datasets/independent-v3/`. KartaView ve SANPO-Real için açık kaynak edinim betikleri `collect_independent.py` ve `collect_sanpo.py`. Mapillary için kendi istemci belirtecini yerel `MAPILLARY_TOKEN` ortam değişkenine ayarlayın; belirteç manifestlere yazılmaz. Fotoğraflar ve PNG video kareleri ham veri alanında kalır. Kaynaklara ve lisanslara [deney raporundan](../../benchmark/results/guidance-lm-independent-pilot-2026-12-22.md) ulaşabilirsiniz.

```powershell
python ml/guidance-lm/collect_independent.py --source kartaview --output ml/datasets/independent-v3
python ml/guidance-lm/collect_sanpo.py --output ml/datasets/independent-v3 --sessions 10
python ml/guidance-lm/evaluate_independent.py --data ml/datasets/independent-v3 --previous-text ml/datasets/guidance-v3 --prior-images "C:/Users/ada ay/Desktop/bitirme_projesi/ml/datasets/coco-wotr-rod26-v1" --run ml/runs/guidance-colab-v3 --output ml/runs/independent-v3
```

`visual-review.json` incelenmiş sahne betimlemelerini, `human-review.csv` bağımsız iki etiketçinin çalışma sayfasını içerir. Yeni görüntüler inceleme bekler. `evaluate_independent.py` tek kare ve güvenilmez/eksik mesafe koşulunda STOP_AND_SCAN hedefini ölçer. Bu deney YOLO tespit başarısını veya güvenli yürüyüşü kanıtlamaz. `requests` ve `Pillow` veri edinimi için, PyTorch ve tokenizers değerlendirme için gereklidir.

## Aynı görüntülerde Android ONNX modelleri ve dil modeli

`evaluate_perception.py` 53 dondurulmuş kareyi Android model manifestindeki YOLO26n, YOLOE-26n ve Depth Anything V2 ONNX ağırlıklarıyla işler. Tek karede güvenilir takip/mesafe/yol doğrulaması yapılmadığından model girdisi bu sınırı korur. `compare_sanpo_depth.py` 50 SANPO karesinin eşleşen ZED referanslarını indirip ayrı sayısal değerlendirme yapar. ONNX Runtime ve NumPy ek gereksinimlerdir.

```powershell
python ml/guidance-lm/evaluate_perception.py --data ml/datasets/independent-v3 --previous-text ml/datasets/guidance-v3 --assets "C:/Users/ada ay/Desktop/bitirme_projesi/android/model-assets" --model-manifest android/perception/src/main/assets/models.json --v3 ml/runs/guidance-colab-v3 --v2 ml/runs/guidance-colab-v2 --output ml/runs/independent-perception-v3-repeat
python ml/guidance-lm/compare_sanpo_depth.py --data ml/datasets/independent-v3 --run ml/runs/independent-perception-v3-repeat
```

[Deney sonuçları](../../benchmark/results/guidance-lm-perception-v3-2026-12-22.md) algılama, derinlik karşılaştırması, V2/V3 ve masaüstü gecikmelerini içerir.

## 7 gün

| Gün | Hedef |
|---|---|
| 1 | Mevcut veri, kaynak split, güvenli senaryo, Colab pilotu |
| 2 | Tokenizer ve Transformer pilotunu gözden geçir; tam eğitim |
| 3 | Karar, mesaj ve belirsizlik hatalarını analiz et |
| 4 | Bağımsız gerçek sahneleri çift etiketle; geliştirme örneklerini genişlet |
| 5 | Val ile aday seç; bağımsız test ve mevcut kural referansını ölç |
| 6 | ONNX CPU sayısal karşılaştırması, cihazda gölge çıkarım |
| 7 | Sunum ve rapor; gerçek cihaz P95/false-safe doğrulaması ve sınırlamalar |

Cihaz entegrasyonu önce deneysel/gölge modda yapılır. Serbest üretilen metinler doğrudan kritik anons olarak kullanılmaz. Güvenli yön önerisi için bağımsız geçilebilir alan doğrulaması gerekir.

## SANPO YOLO pilotu: Kaggle

Colab sürümünü değiştirmeyen `kaggle-yolo-sanpo.ipynb` ve
[kısa çalıştırma rehberi](KAGGLE.md) hazırlandı. Kaggle input/output yolları,
Colab veya önceki Kaggle checkpoint'inden devam ve tamamlanmış eğitim kontrolü
içerir. Gerçek Kaggle GPU doğrulaması bekliyor.

## SANPO etiket temizliği v2

`rebuild_sanpo_labels.py` tüm kaynak maskeleri denetler, instance_id=0 direk/ağaç grupları olan kareleri bütünüyle dışlar; kalan instance kutularını korur. [Denetim kaydı](../../benchmark/results/sanpo-label-audit-v2.md). Kaggle için `kaggle-yolo-sanpo-v2.ipynb` ve `sanpo-yolo-kaggle-v2.zip` kullanılır: 785 train / 255 val / 92 test. Önceki best.pt aynı yeni val üzerinde referans olarak değerlendirilir; yeni eğitim orijinal hazır YOLO26n ağırlığından başlar. V1 checkpoint'inden devam edilmez. GPU doğrulaması ve başarım karşılaştırması bekliyor.
