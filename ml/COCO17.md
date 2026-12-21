# COCO 17 hazırlama

`prepare_coco17.py` kaynak train2017/val2017 ayrımını koruyarak, nadir sınıflardan başlayarak her sınıf için en az 50 train ve 15 val pozitif görüntü seçer. Bu kotalar küçük pilot içindir. Görüntüde kaynakta etiketli tüm 17 hedef kutusu korunur. Crowd içeren görüntüler çıkarılır. Sınıfların ID sırası literatür tablosunun ilk 17 satırıyla aynıdır.

```powershell
python ml/scripts/prepare_coco17.py --cache ../bitirme_projesi/ml/datasets/coco-cache --pilot ../bitirme_projesi/ml/datasets/coco-pilot --output ../bitirme_projesi/ml/datasets/coco17-v2
```

Çıktı manifestindeki görüntü bazlı lisanslar, kaynak URL'leri, etiket ve görüntü hash'leri saklanır. `review: pending` örnekleri görsel etiket denetimi bekler. Özellikle kalabalık ve küçük nesneler ile görünür fakat etiketlenmemiş hedefler kontrol edilmelidir. Kaynak dışı 15 proje hedefi burada desteklenmez.

## Colab

GPU kapasitesi ve süre değişebilir. Yerel 4 GB RTX 3050 ile küçük pilot, 640 piksel ve batch 4 denenebilir. Colab GPU daha büyük batch için adaydır; pilot tamamlanmadan tam eğitime geçilmez. Google hesabı ve yeterli Drive alanı gerekir. Kullanım koşulları izin verdiği takdirde veri arşivini Drive'a yükleyip çalışma anında `/content` içine açın; YAML `path` alanını bu dizine değiştirin. Sabit bağımsız İzmir test grubu ve veri görsel denetimi tamamlandıktan sonra, Colab GPU çalışma zamanında:

```python
from google.colab import drive
drive.mount('/content/drive')
# Ultralytics sürümünü seçip sabitleyin ve kaynak checkpoint hash'ini kaydedin.
from ultralytics import YOLO
model = YOLO('yolo11n.pt')
model.train(data='/content/coco17-v1/dataset.yaml', imgsz=640, epochs=5,
            batch=4, seed=42, cos_lr=True, amp=True, save_period=1,
            project='/content/drive/MyDrive/bitirme-runs', name='coco17-pilot')
```

Kesinti sonrası `YOLO('/content/drive/MyDrive/bitirme-runs/coco17-pilot/weights/last.pt').train(resume=True)` ile aynı veri yolu yeniden hazırlanarak devam edilir. GPU modeli, PyTorch/CUDA/Ultralytics sürümü ve manifest özeti kaydedilir. Eğitim çalıştırılmadı.

- [Colab kaynak sınırları](https://research.google.com/colaboratory/faq.html)
- [Ultralytics eğitim belgeleri](https://docs.ultralytics.com/modes/train)

## Görsel denetim

Pillow ile hazırlanan çıktıdaki her görüntüyü ve kutuları doğrulamak için `python ml/scripts/review_coco17.py <dataset-dizini>` çalıştırılır. Çıktı `review/` dizinindeki kutulu JPEG sayfaları ile review.csv inceleme listesidir. CSV satırlarının durumu ekip incelemesinde güncellenir. Tam çözünürlükte eksik veya hatalı kutuları düzeltin ve düzeltilmiş veri için manifest hash değerlerini yeniden üretin.
