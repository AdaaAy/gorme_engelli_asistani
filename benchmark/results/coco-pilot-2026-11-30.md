# COCO 2017 veri hazırlama pilotu — 30 Kasım 2026

Durum: veri hazırlama tamamlandı; model eğitimi ve cihaz denemesi yapılmadı.

## Kurulum ve seçim

- Windows, Python 3.14.6; `python ml/scripts/prepare_coco.py`.
- Betik: `ml/scripts/prepare_coco.py`, seed=42; resmî COCO 2017 instances etiketleri.
- Eğitim yalnız train2017, doğrulama yalnız val2017 içinden seçildi.
- `iscrowd` içeren görüntüler bütünüyle dışlandı; dağılım tüm COCO'yu temsil etmez.
- Yerel çıktı: `ml/datasets/coco-pilot/`; kaynak önbelleği ve görüntüler git dışında.

## Çıktı ve doğrulama

| Bölme | Görüntü | Kutu | En az bir kutusu bulunan sınıf |
|---|---:|---:|---:|
| train2017 | 200 | 1.273 | 75 / 80 |
| val2017 | 50 | 318 | 58 / 80 |

250 görüntünün JPEG okuma kontrolü ve tüm etiketlerin beş alanlı YOLO biçimi,
0–79 sınıf kimliği, pozitif kutu boyutu ve görüntü sınırları kontrolü geçti.
Kutu toplamları manifestteki sınıf sayılarıyla eşleşti. Eğitim/doğrulama
kimlik kesişimi boş; çıktı içinde yarım `.part` dosyası yok.

`python -m unittest discover -s ml/tests -p "test_*.py"`: **6 test geçti**.
Sınıf kimlikleri, kırpma/normalizasyon, hatalı kutuyu reddetme, kesik indirme,
kalabalık görüntü dışlama, tekrarlanabilir seçim ve dosya üretimi kontrol edildi.
Bir örnek görüntü açıldı; kapsamlı görsel kutu incelemesi yapılmadı.

Kaynak etiket SHA-256 değerleri (yayıncı imzası değildir):

```text
instances_train2017.json
610fce4944abdeb15354cc765333805529359d12d88f2f711393ca586901d01d
instances_val2017.json
e8c7f7908f1d7278341fae127d0da654f102f11bd7b21d8aeefa635b8c810b6f
```

## Sınırlar ve sonraki adım

Eğitim örneği bulunmayan sınıflar: `parking meter`, `sheep`, `bed`, `toaster`,
`hair drier`. Doğrulamada `motorcycle`, `fire hydrant`, `bird` dahil 22 sınıfın
örneği yok; tam liste yerel `verification.json` ve sınıf sayıları `manifest.json`
içinde. 80 sınıf eşlemesinin korunması, 80 sınıfın eğitildiği veya unutmanın
önlendiği anlamına gelmez. Bu pilot yalnız veri hazırlama akışını doğrular.

Görsel etiket incelemesi, yeterli sınıf kapsamı, özel veriyle birleşik etiket
sözleşmesi ve karışım oranı belirlenmeli. Model başarımı, false-safe rate,
mesafe doğruluğu ve cihaz P95 uyarı gecikmesi ölçülmedi. Android'e model
aktarılmadı. Kullanım koşulları ve yeniden üretme adımları [COCO rehberinde](../../ml/COCO.md).
