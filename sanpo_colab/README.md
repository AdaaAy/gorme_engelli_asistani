# SANPO eğitimleri ve model karşılaştırması

[5. ve 6. tur ölçümleri](../docs/results/sanpo/PIDNet_05_06.md) · [Android entegrasyon planı](../docs/MIMARI.md) · [Kaynaklar](KAYNAK.txt) · [PIDNet özgün deposu](https://github.com/XuJiacong/PIDNet)

## Hangi deney?

[Pilot](SANPO_PIDNet.ipynb) 671 eğitim ve 168 doğrulama karesiyle akışı kontrol eder. [Ana deney](SANPO_Ana_PIDNet.ipynb) pilot ağırlığından devam etmez. Cityscapes ile önceden eğitilmiş PIDNet-S gövdesini alır ve son sınıflandırıcıyı sekiz sınıf için yeniler. P kolu ayrıntıyı, I kolu geniş sahne bağlamını, D kolu sınırları işler. [Model](pidnet.py) ve [ağırlık yükleme kodu](train.py) bu ayrımı takip etmek için başlangıç noktalarıdır.

| SANPO-Real göğüs sol kamera | Oturum | Kare | Amaç |
|---|---:|---:|---|
| Eğitim | 89 | 7.114 | Parametre güncelleme |
| Doğrulama | 23 | 1.870 | Tur seçimi |
| Stres | 4 | 419 | Zor sahnelerde hata analizi |

[Liste](frames.csv) oturumları ayırır. Pilot ana kümenin içindedir. Resmî test kullanılmadı. Aynı rotanın farklı kayıtları yine de benzeyebilir. [Veri kontrolü](v2_data.py) birebir kopyaları denetler ve yakın görüntüleri incelemeye sunar.

[Etiket dönüşümü](prepare.py) insan etiketli maskenin kırmızı kanalını kullanır. Kaynak 1, 3, 2, 5, 6, 30, 15 sırasıyla taşıt yolu, kaldırım, bordür, yaya geçidi, kaplamalı patika, arazi ve merdivene gider (hedef 1–7). 0 ve 17 kayıptan çıkarılır (255). Kalanlar diğer (0) olur.

## Aynı veriyle çalış

1. Windows x64 ve uv ile bu klasörde aşağıdaki komutları çalıştır. Özgün paket elindeyse doğrudan ikinci adıma geç. Betik kaynak ağırlığını ve 839 görüntü–maske çiftini indirir. [Kaynak ve kullanım bilgilerini](KAYNAK.txt) incele.

```powershell
uv run --python 3.12.6 --with pillow==13.0.0 --with numpy --with requests --with tqdm python rebuild_pilot.py
```

2. Çıktı `SANPO.zip` dosyasını Drive'ım köküne yerleştir. Defterler `f6d7b2c8d4cd6c39e08f7e1bd367d889ef66e9bac40a5bbc9f2028fd3cf6886a` özetini bekler. `pack.py` güncel dosya zamanlarını kullanır. [Yeniden oluşturma betiği](rebuild_pilot.py) özgün ZIP zamanlarını korur. Özet tutmazsa kaynak dosya, Pillow ve sıkıştırma sürümlerini kontrol et.
3. Ana defteri Colab'da aç. CPU üzerinde 1–2 ile 8.145 ek çifti hazırla ve bölümleri kontrol et. T4'e geçince 1–2'yi tekrar çalıştırıp 3–5 ile devam et. `DENEY` adını yeni koşul için değiştir. Aynı ayar ve klasör `last.pt` üzerinden devam eder.
4. [Karşılaştırma defteri](SANPO_Karsilastirma_05_06.ipynb) `SANPO_sonuclar/ana_v21/balanced_b8_ilk/` içinde `epoch_05.pt` ve `epoch_06.pt` bekler. Yeni deneye geçtiğinde `SOURCE` yolunu da değiştir. Geçmiş koşunun birebir değerlendirmesi için o koşunun iki ağırlığı gerekir. Git'te özet ölçümler var. Ağırlıklar ve ham veriler ayrı tutuluyor.
5. [Karşılaştırma kodu](compare_main.py) tur, sınıf, boyut ve yapılandırmayı denetler. Sonuç klasörü `SANPO_sonuclar/karsilastirma_05_06/` altındadır. Yeni bir eğitimin birebir aynı skorları vermesi garanti edilmez.

## Ayarlar ve yorum

[Ana defterin](make_v2.py) varsayılanları 512 × 288 RGB, ImageNet normalizasyonu, batch 8, seed 42, en çok 10 tur ve 3 tur sabır. [Eğitim](v2_model.py) yatay çevirme, ortak kırpma, parlaklık ve kontrast değişimi uygular. Maskelerde en yakın komşu kullanılır. AdamW gövde ve son katman için 0,0001 ve 0,001 temel öğrenme oranlarını kullanır. `balanced` ağırlıklı çapraz entropiye 0,4 katsayılı Dice kaybı ekler. `control` ağırlıksız çapraz entropi kullanır.

`best.pt` en yüksek doğrulama mIoU değerini izler. `candidate.pt` zirveye en fazla 1 yüzde puanı uzaktaki turlar içinde en az yol → kaldırım hatasını seçer. 5. ve 6. tur arasındaki fark 2,99 puan olduğundan 5. turu otomatik aday olarak yorumlama.

**Neden iki turu da saklıyoruz?** 6. turda doğrulama mIoU artarken alt orta bölgede yolu kaldırım sanma oranı %7,07'den %13,01'e çıkıyor. Streste 6. tur gerçek kaldırımın %96,87'sini buluyor ama kaldırım dediği piksellerin yalnız %4,00'ü doğru. Gerçek kaldırım pikselleri tek oturumda toplanıyor. Oturum bazında yanlış pozitifleri incelemeden model seçmeyelim.

[PP-MobileSeg deneyi](SANPO_PP_MobileSeg_Tiny.ipynb) aynı bölümlerde kıyas için hazırlandı. Dört karelik hazır model kontrolüyle bu eğitimin sonuçlarını tek tabloda sıralama. Defter kodunu değiştirirken ilgili `make_v2.py`, `make_compare.py` veya `make_pp.py` üreticisini güncelle ve defteri yeniden üret. `test_v2.py --skip` ve `test_compare.py` küçük örneklerle akışı sınar.

## YOLO ve SwiftNet defterleri

Yukarıdaki `SANPO.zip` paketini kullanırlar. [YOLO26n-sem](SANPO_YOLO26n_sem.ipynb) ve [SwiftNet-R18](SANPO_SwiftNet_R18.ipynb) tek başına çalıştırılabilir. [İki modeli sırayla eğiten defter](SANPO_Hizli_YOLO_Swift.ipynb) batch boyutunu cihazda ölçerek seçer. Sonuçları ayrı bir `hizli_v1` dizinine yazar. Bu defterleri yeniden üretmek için `sanpo_colab` içinde `nbformat` kurulu Python ile önce `make_sem.py`, ardından `make_fast.py` çalıştır.

## Deney durumu

- [Yerel eğitim kuyruğu](GECE.md) RTX 4070 üzerinde dört modeli sırayla çalıştırır. Model başına ayrı günlük ve kayıt tutulur.
- [x] Dört modelin [doğrulama ve stres karşılaştırması](../docs/results/sanpo/dort_model.md) tamamlandı. SwiftNet-R18 10. tur genel performans için, 9. tur doğrulamadaki yol hatası için, PIDNet 5. tur stres grubundaki yol hatası için referans.
- [x] YOLO26n-sem uzun koşusu 18. turda erken durdu. SwiftNet 10, PIDNet 5 ve PP 3 ağırlıklarından ince ayar tamamlandı. [Gece sonuçları](../docs/results/sanpo/dort_model.md) önceki SwiftNet 10 ve PIDNet 5 kayıtlarını karşılaştırmada tutmayı destekliyor.
- [ ] Yeni rotalarda ve Android cihazda önceki adayları karşılaştır. Mapillary Vistas erişimi sağlandığında PP için ayrı bir ara eğitim deneyi yap.

Model seçerken mIoU ile birlikte yol → kaldırım hatasını, alt orta bölgedeki aynı hatayı ve kaldırım yakalama oranını izle. Stres sonuçlarını ayrı raporla. Resmî test kümesini son değerlendirmeye sakla.
