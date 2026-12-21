# ROD veri hazırlama

Özgün [WalkSentry ROD veri sayfası](https://walksentry.com/dataset), [Kaggle arşivi](https://www.kaggle.com/datasets/abtinzandi/obstacle-detection-dataset), [Hugging Face DOI](https://doi.org/10.57967/hf/9144) ve [Zandi vd. ön baskısı](https://arxiv.org/abs/2611.00681). Yayımlanan veri MIT olarak işaretli. Kaynak 29 ortak koleksiyonu ve saha görüntülerini birleştirir; ön baskı özgün koleksiyon lisanslarının ayrıca geçerli olduğunu belirtir. Her görüntünün lisansının yeniden dağıtım ve bulut yükleme koşulu kontrol edilmelidir.

## Yeniden üretim

Depo dışındaki `bitirme_projesi/ml/datasets/rod-cache/rod.zip` dosyası 1.513.992.245 bayt. SHA-256 `34c65addb78201453346c0c25c4be7591c128bd7f1f5951cb2cd0211bb6763c8`.

```powershell
py -3.12 -m pip install Pillow PyYAML
curl.exe -L https://www.kaggle.com/api/v1/datasets/download/abtinzandi/obstacle-detection-dataset -o rod.zip
```

Arşivi açmadan kaynak etiketleri ve önceden bölünmüş örnekler okunur. `prepare_rod.py` 25 sınıfın dağılımını, poligon/kutu biçimini, sınır düzeltmelerini, özgün dosya adı gruplarını ve görsel örnek sayfalarını üretir. Kaynak `rename_map.csv` dosyasındaki `.rf.*` türevleri aynı özgün görüntü grubu olarak ele alınır. `ml/configs/rod-review-v1.json` arşiv hash'i ile görsel incelemeden geçmiş kaynak ID kararlarını saklar; böylece birleştirmede aynı örnekler seçilir. Görsel ilk tur taramalarının tamamı yerel `rod-cache/audit-v2/` altında.

İzole worktree kökünden:

```powershell
py -3.12 ml/scripts/prepare_rod.py --archive ../bitirme_projesi/ml/datasets/rod-cache/rod.zip --audit ../bitirme_projesi/ml/datasets/rod-cache/audit-v3
py -3.12 ml/scripts/merge_rod.py --archive ../bitirme_projesi/ml/datasets/rod-cache/rod.zip --base ../bitirme_projesi/ml/datasets/coco-wotr23-v1 --decisions ml/configs/rod-review-v1.json --output ../bitirme_projesi/ml/datasets/coco-wotr-rod26-v1
py -3.12 ml/scripts/review_coco17.py ../bitirme_projesi/ml/datasets/coco-wotr-rod26-v1
```

## Geometrik ve semantik kararlar

- ROD arşivinde kutuların yanında poligon kayıtları vardır. Bir poligonun en küçük eksen hizalı çevreleyen kutusu türetilir, özgün koordinatlar manifestte kalır. Kaynak sınırı aşan ≤0,01 normalize sapma kırpılır; daha büyük hatalar reddedilir. Kırpılan örnekler kayıt altındadır.
- Guard rail fiziksel bariyer olduğunda `barrier`. Yol çizgisi ve belirgin araç kamerası örnekleri elendi. ROD örnekleri ağırlıklı yol korkuluğudur; geçici yaya bariyerleri/çit çeşitliliği VIDVIP ve yerel çekimlerle tamamlanmalı.
- Stairs, `stairs`: tek basamak kutuları aynı görünür merdiven kolu için görsel olarak birleştirildi. Ayrı merdiven kolları kendi kutularını korudu.
- Manhole, `open manhole`: yalnız görünür erişim açıklığı bulunan ve kutusu uygun örneklere verildi. Kapağı kaymış/kırılmış olsa bile erişim açıklığı görünür olmalı. Açıklığı belirsiz veya kapağın dışında büyük alanı kapsayan kutular elendi. Kesin kapalı kapaklar zor negatif olarak ayrı kaydedildi; diğer durumlar açık sınıfına alınmadı.
- COCO+WOTR 0–22 kimlikleri korunur. Yeni ID: 23 barrier, 24 stairs, 25 open manhole. `Plant Pot` ve `Traffic sign` gibi geniş etiketler otomatik eşlenmedi. `Traffic Barrel` için koni/bariyer geometrisi ayrıca incelenebilir.

## Birleşim ve Colab

Aday `coco-wotr-rod26-v1/` dizininde kaynak split'leri, hash'ler, kaynak kutular/poligonlar, inceleme kararları ve 26 sınıf YAML'ı vardır. Kaynak bölmelerinde aynı özgün grup için test > val > train önceliği kullanıldı. Görsel benzerlik için seçilen görüntülerde SHA-256 ve yatay yansımaya duyarlı dHash Hamming mesafesi ≤5 kontrol edildi. Saha/oturum ve diğer kaynaklarla anlamsal yakın tekrar kontrolü ayrıca sürer.

Bu aşamada hiç YOLO modeli çalıştırılmadı. Mevcut adayda önceki kaynaklardaki yeni hedef eksik kutuları, ROD'daki diğer hedef eksikleri ve lisans incelemesi bekliyor. Eğitim için çalışma planındaki sabit İzmir test seti ayrılmalı. Colab GPU çalışma zamanında hazırlanan son veri yerel `/content` dizinine açılabilir; YAML `path` alanını oraya çevirin. Drive'da checkpoint, manifest hash'i ve deney kayıtlarını saklayın. GPU ve oturum süresi erişime bağlıdır. [Colab sınırları](https://research.google.com/colaboratory/faq.html) ve [COCO17 eğitim örneği](COCO17.md).

[ROD dağılım ve birleştirme raporu](../benchmark/results/rod-2026-12-21.md).
