# SANPO genişletilmiş altı sınıflı veri — V3

Çalışma dalı: `codex/sanpo-expanded-v3`; temel: `fd4492a` (V2 etiket denetimi).

## Amaç ve seçim

SANPO: 1.400 eğitim / 200 doğrulama karesi hazır. Kaynak V2 karışımı korunur;
yeni SANPO verisi COCO/WOTR/ROD örneklerine eklenir. Altı sınıfın sırası değişmez:
person, traffic light, pole, tree, crosswalk, stairs. Bu çalışma 32 hedef sınıflı
eğitimin tamamlanması veya Android entegrasyonu değildir.

Yeni kareler resmî SANPO-Real train oturumlarından ve yalnız `HUMAN_ANNOTATED`
etiketlerden seçilir. Eski train/val oturumları yeni seçimden çıkarılır.
Oturumlar resmî ortam/hava/eğim/görünürlük/hareket bulanıklığı/yaya trafiği
etiketlerini kapsayacak deterministik sırayla seçilir (seed 2026). Her beş yeni
oturumdan biri val için ayrılır; seçim kare etiketlerine veya model skoruna
bakılarak değiştirilmez. Bir oturum tek split ve tek kamera konumunda kalır.
Oturum başına en fazla 24 kare, kare indisleri arasında en az 18 fark kullanılır.
Bu, coğrafi veya güzergâh bazında bağımsızlık kanıtı değildir.

Altı hedef panoptik sınıfın herhangi birinde en az 20 pikseli olan sıfır instance
kimliği varsa kare tamamen dışlanır. Kalan kutular kaynak instance kimliğinden
üretilir; örtülmüş nesne parçaları ayrı nesneye dönüştürülmez. Yeni veride
makine anotasyonu kullanılmaz; V2'den miras kalan 33 makine anotasyonlu SANPO
karesi korunur. Kaynak küçük bölgeleri (<20 piksel) filtreleme sınırı devam eder.

İlk görsel örneklemde `j5QOrc58fUSYWM7vbUAn0g4NIRwfOhBg` oturumunun 84.
karesinde görünen yayalar maskede `unlabeled=0` idi; görüntünün yaklaşık %34'ü
etiketlenmemişti. `HUMAN_ANNOTATED` bilgisinin eksiksiz hedef etiketi garantisi
olmadığı görüldü. Bu oturum tamamen dışlandı. Yeni eklemelerde etiketlenmemiş
alanı %1'i aşan kareler de tamamen dışlanır; YOLO kutu kaybında bu bölgeleri
ignore olarak aktarmıyoruz. %1 eşiği muhafazakâr bir hazırlama kuralıdır;
eksik etiket olmadığına dair bir başarı metriği değildir ve kullanılabilir
örnekleri de eleyebilir. V2'den miras kalan etiketlere bu yeni eşik uygulanmaz;
bu 42 karenin 7'sinde oran %1–1,82 arasındadır ve eski veri sınırlılığı olarak
ayrıca kaydedilir. İlk 1.600 karelik taslak eğitim paketi olarak kullanılmaz.

Kaynak PNG'ler cache'de tutulur; Kaggle görüntüleri aynı çözünürlükte JPEG 95,
4:4:4 kodlanır. Kaynak PNG, maske, çıktı görüntüsü ve etiket hash'leri kaydedilir.
Birebir decoded RGB tekrarları çıkarılır; aynı yeni oturum içindeki 16×16
ortalama-hash Hamming uzaklığı ≤4 olan yakın tekrarlar dışlanır. Bu basit filtre
tüm görsel veya coğrafi benzerlikleri bulmayı garanti etmez.

Mevcut kaynak eşlemesi korunur: `pedestrian=12 → person=0`; SANPO'nun ayrı
`rider=13` etiketi bu pilotta eşlenmez. Sürücü/tekerlekli sandalye gibi kaynak
ontolojisi farkları ve tree/vegetation ayrımı bağımsız etiket değerlendirmesi
gerektirir. Bu çalışma tüm insan ve engel türlerinin eksiksiz etiketlendiğini
veya altı sınıfın saha başarımını doğrulamaz.

## Korunan değerlendirme

V2'nin tüm görüntü/etiket dosyaları byte düzeyinde korunur; val yeni SANPO
kareleriyle genişler. Eski 255 val görüntüsü `frozen-v2-val.txt` içinde ayrıca
dondurulur. Önceki best.pt ve yeni aday hem genişletilmiş hem eski sabit val
üzerinde aynı ayarlarla ölçülür. Eski 92 test görüntüsüne ekleme/çıkarma veya
etiket değişikliği yapılmaz. Bu test SANPO içermez; SANPO alanına genelleme
iddiası için bağımsız kaynak test/saha ölçümü gerekir. Resmî SANPO test
oturumları eğitime veya val'e alınmaz.

## İlerleme ve yeniden üretme

Yerel veri: `ml/datasets/sanpo-expanded-v3-clean/`.
Ham kaynak/cache: `ml/datasets/sanpo-expanded-cache/`.
İndirme ilerlemesi: veri klasöründeki `build-progress.json` ve
`ml/datasets-sanpo-v3-clean.log`. Veri hazırlığı tamamlandı; bağımsız
doğrulama `audit/verification.json` içinde `passed` durumunda.

```powershell
$python = '../bitirme_ml_gece/.ml-venv/Scripts/python.exe'
& $python ml/guidance-lm/expand_sanpo.py --parent ../bitirme_sanpo_audit/ml/datasets/sanpo-colab-six-v2 --output ml/datasets/sanpo-expanded-v3-clean --cache ml/datasets/sanpo-expanded-cache --train 1400 --val 200 --workers 12 --exclude-session j5QOrc58fUSYWM7vbUAn0g4NIRwfOhBg
& $python ml/guidance-lm/verify_expanded_sanpo.py --data ml/datasets/sanpo-expanded-v3-clean --parent ../bitirme_sanpo_audit/ml/datasets/sanpo-colab-six-v2 --cache ml/datasets/sanpo-expanded-cache
& $python ml/guidance-lm/prepare_kaggle_expanded.py --data ml/datasets/sanpo-expanded-v3-clean
& $python ml/guidance-lm/package_yolo_colab.py --data ml/datasets/sanpo-expanded-v3-clean --weights ml/datasets/sanpo-expanded-v3-clean/yolo26n.pt --output ml/datasets/sanpo-yolo-kaggle-v3.zip
& $python -m unittest discover -s ml/guidance-lm -p 'test_sanpo*.py'
```

Yeni Kaggle koşusu hazır YOLO26n'den 50 epoch / 640 / batch 8 / seed 42 / AMP /
patience 10. V1/V2 last.pt ile resume yapılmaz; kesilen aynı V3 koşusu veri
hash'i ve `kaggle-run.json` eşleşmesiyle sürdürülebilir. Test varsayılan kapalıdır.
Önceki koşunun 20 epoch hedefi de değiştiğinden olası performans farkı yalnız
veri miktarına atfedilemez; bu bir veri miktarı ablasyonu değildir.
Kaynaklar: [resmî SANPO deposu](https://github.com/google-research-datasets/sanpo_dataset),
etiket sözlükleri ve anotasyon türü JSON dosyaları. SANPO CC BY 4.0;
COCO/WOTR/ROD kaynak kayıtları `base-source-manifest.json` içinde korunur.
Paket private araştırma kullanımına hazırlanır; tüm kaynakların yayın koşulları
ayrıca doğrulanmalıdır. Ağırlıklar, ham veri ve ZIP Git'e eklenmez.

Kaggle eğitimi, model iyileşmesi ve Android false-safe rate/P95 ölçümü henüz yok.

## Nihai veri ve doğrulama

| Kaynak | Eğitim | Doğrulama | Test |
|---|---:|---:|---:|
| SANPO-Real | 1.400 | 200 | 0 |
| COCO | 507 | 151 | 0 |
| WOTR | 108 | 36 | 35 |
| ROD | 136 | 60 | 57 |
| Toplam | 2.151 | 447 | 92 |

Yeni ekleme: 1.558 `HUMAN_ANNOTATED` kare; 106 eğitim / 16 doğrulama olmak
üzere 122 yeni oturum. Kamera dağılımı 1.252 chest / 306 head; dağılım eşit
değildir. Kaynak sahne etiketleri şehir (90 oturum), park (21), banliyö (11),
kırsal (6), karlı (38) ve yağmurlu (8) ortamları içerir. Oturum etiketleri
birbirini dışlamaz. V2 dahil aktif SANPO oturum sayıları train=111 / val=17;
oturum kesişimi yoktur. V1'de dışlanmış karelerin oturumları da dahil edilerek
önceki modelin eğitim oturumlarının yeni val'e girmediği ayrıca kontrol edildi.

| Sınıf | Eğitim kutusu | Doğrulama kutusu | Test kutusu |
|---|---:|---:|---:|
| person | 2.928 | 761 | 113 |
| traffic light | 381 | 122 | 29 |
| pole | 2.256 | 328 | 80 |
| tree | 2.685 | 318 | 68 |
| crosswalk | 288 | 55 | 25 |
| stairs | 206 | 33 | 19 |

Arka plan örneği (boş hedef etiketi): train=509 / val=158 / test=41.
Sınıf dağılımı dengeli değildir; sınıf bazlı recall tabloyla ayrıca incelenmelidir.

2.690 görüntünün açılması, tüm etiket alanları/sonlu sayılar/kutu sınırları,
görüntü–etiket–manifest birebir eşleşmesi, split'ler arası decoded RGB
tekrarı ve oturum ayrımı kontrol edildi. Yeni 1.558 etiket kaynak maskelerden
bağımsız olarak tekrar üretildi ve etiket satırları eşleşti. V2'den 2.264 görüntü/
etiket dosyasının byte kimliği korundu. 249 resmî metadata dosyasının hash'i
`audit/source-metadata.json` içinde; hazırlama ortamı/sürüm/kod hash'leri
`audit/preparation-environment.json` içindedir.

Yeni seçimde 2.150 belirsiz instance, 208 fazla etiketlenmemiş alan ve 5 tekrar
kare dışlandı; ayrıca görsel incelemeyle belirtilen oturum tamamen çıkarıldı.
Bu sayılar ilk taslaktaki 204 kareyle aynı paydadan hesaplanmaz: son seçim daha
fazla oturum/kare denetledi. İlk taslak `sanpo-expanded-v3/` yalnız araştırma
izi olarak saklandı; eğitim paketi `sanpo-expanded-v3-clean/` içinden üretildi.

Görsel örneklem: 122 yeni oturumdan 124 farklı kareyi içeren 11 pano ve altı
sınıf için kutu/semantik maske karşılaştırması incelendi. 7 V2 mirası karedeki
etiketlenmemiş alanlar da ayrı görselleştirildi. İnceleme asistanın görsel
örneklemidir; tüm karelerin bağımsız insanlarca yeniden etiketlendiği anlamına
gelmez. `audit/visual-review.json`, `visual-exclusions.json` ve görseller
pakettedir. Küçük, örtülü, bulanık nesneler ve kaynak ontolojisi sınırdır.

17 maske/veri/notebook V3 testi ve 12 mevcut notebook/checkpoint testi geçti
(29 test). Notebook'un 7 kod hücresi derlendi; yardımcı ve veri hazırlama
hücreleri gerçek veriyle CPU'da çalıştırıldı. Eski 255 val yolu ve beklenen
veri hash'i doğrulandı. GPU kurulum/eğitim/çıkarım hücreleri çalıştırılmadı.

Veri içeriği SHA-256:
`019aed26b4ca970627b3abd10b319a39fe723043d7f6d0115b83dee1812fd0bb`.
Notebook bu hash'e bağlıdır; farklı veriyle yeni koşu veya resume reddedilir.
Başlangıç ağırlığı ve önceki best.pt V2 paketindeki dosyalarla aynıdır.

Paket: `ml/datasets/sanpo-yolo-kaggle-v3.zip`, **1874562585 bayt** (yaklaşık 1,87 GB). ZIP CRC kontrolü geçti.
ZIP SHA-256: `6991ef911fcc3451c6b41ee4b45f92b5a7e01b9860ef0793be867aff9c6338ef`.

Notebook: `ml/guidance-lm/kaggle-yolo-sanpo-v3.ipynb`. Sonraki adım [Kaggle V3 adımlarıyla](../../ml/guidance-lm/KAGGLE-SANPO-V3.md) private Dataset ekleyip GPU/Internet açık yeni koşu başlatmak. GPU koşusu burada başlatılmadı.
