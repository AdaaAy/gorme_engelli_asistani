# COCO 2017 ile ilk veri hazırlama

Amaç: genel nesne bilgisini koruyacak veri karışımı için küçük, tekrarlanabilir
bir YOLO kutu veri seti hazırlamak. Bu aşama model eğitimi veya Android entegrasyonu
değildir. Projeye özel hedeflerle birleşik eğitim ve uygulama eşlemesi ayrıca
hazırlanmalıdır.

## Çalıştırma

Depo kökünden, ek Python paketi kurmadan:

```powershell
python ml/scripts/prepare_coco.py
```

İlk çalıştırma resmî COCO 2017 train/val etiket arşivini (~241 MiB) indirir,
yalnız iki `instances` JSON dosyasını açar. Ardından varsayılan olarak
200 eğitim ve 50 doğrulama görüntüsünü tek tek indirir; tüm görüntü arşivleri
(yaklaşık 19 GB) indirilmez. JSON dosyalarının açılması için ayrıca disk ve
bellek gerekir. Kaynak adresi resmî indirme sayfasındaki HTTP adresidir;
TLS sertifika kontrolü devre dışı bırakılmaz. Manifestteki SHA-256 dosya
kimliğini kaydeder, yayıncı tarafından imzalanmış özgünlük kanıtı değildir.

Çıktı `ml/datasets/coco-pilot/` altında:

- `images/train2017/`, `images/val2017/`: görüntüler.
- `labels/train2017/`, `labels/val2017/`: normalize YOLO kutuları.
- `dataset.yaml`: YOLO eğitim girdisi, 80 sınıflı isim listesi.
- `manifest.json`: seed, kaynak etiket SHA-256'ları, görüntü kimlikleri,
  kaynak bağlantıları, lisans kimlikleri, sınıf başına kutu sayıları ve eşleme.

Kaynak önbelleği `ml/datasets/coco-cache/` altındadır. Veri ve ağırlıklar git'e
girmez. Tamamlanmış veya yarım kalmış çıktı klasörünün üzerine yazılmaz.
Kesintiden sonra farklı bir `--output` ile yeniden başlatın; indirilen etiket
önbelleği kullanılır. Yarım `.part` dosyaları tamamlanmış sayılmaz.

Farklı büyüklükte ayrı bir pilot:

```powershell
python ml/scripts/prepare_coco.py --train-count 1000 --val-count 200 --seed 42 --output ml/datasets/coco-pilot-1000
python -m unittest discover -s ml/tests -p "test_*.py"
```

## Sınıf ve bölme kuralları

COCO `category_id` değerleri kesintilidir. Örneğin COCO 6 → YOLO 5 `bus`,
COCO 62 → YOLO 56 `chair` eşlenir. Liste, standart COCO 80 YOLO sırasını
korur. Projenin seçtiği 32 sınıfa yeniden numaralama yapılmaz. Özel sınıflarla
birleşik eğitim için son sınıf sözleşmesi ayrıca kararlaştırılmalıdır.

Seçilen görüntülerdeki tüm normal nesne kutuları tutulur. YOLO kutu biçimi
COCO kalabalık (`iscrowd`) ignore bölgelerini temsil etmediği için bu pilotta
kalabalık içeren görüntünün tamamı dışlanır. Bu, dağılımı değiştirir ve
kalabalık durak senaryolarında başarımı göstermez. Hatalı kutularda hazırlık
durur; geçerli kutular görüntü sınırlarına kırpılıp normalize edilir. Maskeler
eğitim çıktısına çevrilmez; kaynak JSON içinde kalır.

Eğitim yalnız train2017'den, doğrulama yalnız val2017'den seçilir; kimlik
çakışması kontrol edilir. Seçim seed=42 ile tekrarlanabilir. Küçük rastgele
pilotun her sınıfı içermesi garanti değildir: manifestte sıfır kutulu sınıfları
kontrol edin. 80 sınıf adının bulunması tüm sınıfların öğrenildiğini veya
unutmanın önlendiğini göstermez.

## Eğitimden önce

İlk gerçek veri çalıştırması: [30 Kasım pilot sonucu](../benchmark/results/coco-pilot-2026-11-30.md).
200 eğitim / 50 doğrulama görüntüsü hazırlandı; eğitimde 75, doğrulamada 58
sınıfın örneği var. Tüm sınıflar için yeterli kapsam henüz sağlanmadı.

Görüntü/kutu örneklerini görsel inceleyin; sınıf dağılımını değerlendirin.
Ardından özel verilerle karışım oranı, son etiket sözleşmesi ve ayrı saha test
seti belirlenmeli. COCO ön eğitim bilgisi tek başına çukur, kaldırım kenarı,
durak tabelası/kabini, mesafe veya geçilebilirlik sağlamaz. Eğitim sonrası
sınıf başına recall ve unutma karşılaştırması; cihazda false-safe rate ve
P95 uyarı gecikmesi ölçülmeden uygulama başarımı iddia edilmez.

## Kaynak ve kullanım koşulları

- [COCO resmî indirme sayfası](https://cocodataset.org/#download).
- [COCO koşulları](https://cocodataset.org/dataset/termsofuse.htm): etiketler
  COCO Consortium'a aittir, CC BY 4.0 kapsamında atıf gerekir. Görüntülerin
  telif hakkı COCO'ya ait değildir; Flickr koşulları ve ilgili görüntü kullanım
  koşulları ayrıca geçerlidir. Manifest lisans kimliklerini ve kaynakları saklar,
  kullanım izni vermez.
- [Standart YOLO COCO sınıf sırası](https://github.com/ultralytics/ultralytics/blob/main/ultralytics/cfg/datasets/coco.yaml).
