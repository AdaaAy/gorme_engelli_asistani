# WOTR ve COCO birleşik pilotu

Kaynak [WOTR yazar deposu](https://github.com/kxzr/WOTR), özgün [Drive arşivi](https://drive.google.com/file/d/11Idy50HhzedOXxpxYuoecfqMNHGcxVfj/view), [makale](https://doi.org/10.1016/j.displa.2023.102486). WOTR deposu MIT lisansı taşır (2024 Cong Yao); indirilen ZIP ayrı görüntü lisans listesi içermedi. Kaynak görüntülerin özgün kullanım/yeniden dağıtım şartları ayrıca kontrol edilmelidir.

## Hazırlama

Veriyi Git dışında `bitirme_projesi/ml/datasets/wotr-cache/` altında tut. Özgün arşiv `wotr-download.zip`, açılmış dizin `raw/WOTR/`. Kaynakta 9.056 train, 2.338 val ve 2.534 test görüntüsü var. XML `filename` alanı bazı COCO görüntülerinin özgün dosya adlarını içerir.

```powershell
py -3.12 -m pip install Pillow gdown
py -3.12 -m gdown 11Idy50HhzedOXxpxYuoecfqMNHGcxVfj -O ml/datasets/wotr-cache/wotr-download.zip
py -3.12 -m zipfile -e ml/datasets/wotr-cache/wotr-download.zip ml/datasets/wotr-cache/raw
```

Aşağıdaki komut izole worktree kökünden çalıştırılır. Tam kaynak envanteri ve sınıf örnek görselleri için `--audit-only` eklenebilir. Aday görüntü kotaları 50/15/15 pozitif train/val/test; birlikte görülme ve sızıntı elemesi son sayıların değişmesine neden olabilir.

```powershell
py -3.12 ml/scripts/prepare_wotr.py --wotr ../bitirme_projesi/ml/datasets/wotr-cache/raw/WOTR --coco ../bitirme_projesi/ml/datasets/coco17-v1 --output ../bitirme_projesi/ml/datasets/coco-wotr23-v1 --inventory ../bitirme_projesi/ml/datasets/wotr-cache/audit --archive ../bitirme_projesi/ml/datasets/wotr-cache/wotr-download.zip
py -3.12 ml/scripts/review_coco17.py ../bitirme_projesi/ml/datasets/coco-wotr23-v1
```

## Etiket eşlemesi

- COCO17 kimlikleri 0–16 korunur. Yeni geçici eğitim kimlikleri 17 pole, 18 bollard, 19 trash can, 20 traffic cone, 21 tree, 22 crosswalk.
- `warning_column` kısa dikme/baba örnekleri içerir. `roadblock` kaynak örneklerinde taş küreler ve araç engelleyen babalar görüldü. İkisi bollard adayıdır; tek tek geometri kontrolü gerekir. Bariyer hedefi ROD/VIDVIP/yerel çekimler aşamasında ele alınır.
- `red_light` ve `green_light` ortak traffic light adayına eşlenir. `sign` karışık levhaları kapsar; stop sign veya durak tabelasına otomatik eşlenmez. `blind_road` ve `tricycle` hedef listesinde bulunmadığı için dönüştürülmez.
- WOTR ağaçta çoğunlukla gövdeyi, yaya geçidinde geniş dikdörtgeni etiketler. Geometri farkları saha etiketiyle kontrol edilmelidir.

## Birleşim ve denetim

Özgün train/val/test listeleri korunur. Özgün dosya adı, SHA-256 ve 64 bit dHash (mesafe ≤5) ile seçilen örnekler arasındaki olası bölme sızıntıları engellenir. Test, ardından val önceliklidir. COCO ve WOTR aynı özgün dosya adına, boyutlara ve yakın piksel içeriğine sahipse, WOTR yeni sınıf kutuları COCO etiketine aday olarak eklenir. Kaynak kutular ve hash değerleri manifestte tutulur.

`candidate.yaml`, `manifest.json`, `images/`, `labels/` ve `review/` çıktı dizinindedir. İki kaynak farklı sınıfları etiketlediğinden bütün görüntülerde görünür fakat eksik hedef etiketleri aranmalı. `roadblock`, `warning_column`, `sign` ve ışık kutuları ayrıca incelenmeli. Aday veri setinin görsel etiket kontrolü tamamlanmadan eğitim deneyinde kullanılmamalıdır. WOTR test alt kümesi bağımsız İzmir testi yerine geçmez.

[Kaynak sınıf sayıları ve sonuçlar](../benchmark/results/wotr-2026-12-21.md).
