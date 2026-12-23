# SANPO direk/ağaç etiket denetimi ve Kaggle veri v2

## Sonuç ve sınır

64 SANPO karesinin tamamı kaynak RGB maskeleriyle programatik denetlendi. Resmî sınıf eşlemesi pole=24, tree=28; instance_id = G*256+B. 22 karede direk pikselleri instance_id=0 altında birleşiyor; önceki dönüşüm bunları tek geniş kutuya alıyordu. Ağaç için sıfır kimlikli grup bulunmadı. Pozitif kimlikli ağaçların ayrık görünür parçaları occlusion nedeniyle tek instance olarak korundu.

Bağlı bileşen kutulaması da iskele/örtülme parçalarını gerçek nesne sanabildiği için kullanılmadı. 22 belirsiz karenin TAMAMI dışlandı (14 train, 8 val); yalnız direk etiketleri silinerek yanlış negatif görüntü üretilmedi. Bu işlem manuel olarak doğru nesne kutusu çizildiği anlamına gelmez. Kalan etiketler ve tüm non-SANPO etiketleri byte düzeyinde değişmedi.

Görsel kontrol: 4 problemli karede eski kutu/bağlı bileşen önerisi karşılaştırıldı; bu öneri reddedildi. Kalan 6 oturumdan en fazla direk/ağaç içeren birer örnek, toplam 6 kare ayrıca incelendi. Bu, 64 karenin tamamının insan tarafından tek tek doğrulandığı anlamına gelmez. Kaynak makine etiketleri, küçük/örtülü nesneler ve eksik etiketler hâlâ sınırdır.

## Paket

- Train: 799 → 785 görüntü; val: 263 → 255; test: 92 → 92.
- SANPO: 64 → 42 kare; 34 train / 8 val. Kalan karelerin 9'u HUMAN_ANNOTATED, 33'ü MACHINE_ANNOTATED. Bu bilgi resmî frame_segmentation_annotation_type.json dosyalarından alındı.
- Kalan SANPO kutuları: 67 direk, 54 ağaç. Tüm kaynaklarda class id sırası person, traffic light, pole, tree, crosswalk, stairs olarak korundu.
- Test görüntü/etiket içerikleri değişmedi; hiçbir kare başka split'e taşınmadı. Train/val SANPO oturum kesişimi ve split'ler arası birebir görüntü hash kesişimi yok.
- Kaynak v1 veri ve eğitilmiş best/last dosyaları korundu.

ZIP: `ml/datasets/sanpo-yolo-kaggle-v2.zip`, 414360777 bayt. SHA-256: `52d473bf92ab8c6fbaa5128d2581b89ab51f0acec01252c3b4c6f7bcf0abad65`.

Veri içerik SHA-256: `8ecc238a55e1ca13f3644c0aac9be8bcc98891721d2bb0f7813a3a8103bc602f`. Paket içindeki `audit/label-audit.json` her karenin image/mask/label hash'lerini, dışlama nedenini, anotasyon türünü ve resmî kaynak URL/hash'lerini içerir. `reference/previous-best.pt` kullanıcının 19. epoch modeli; SHA-256 `0999b1f58977e5eeb0112d757cc6c474917cd030ec6eff45c447b41ed5345a55`. Bu dosya yalnız ortak val değerlendirmesi içindir. Hazır başlangıç ağırlığı `yolo26n.pt` v1 ZIP'ten aynen alındı.

Başlangıç ağırlığı SHA-256: `9b09cc8bf347f0fc8a5f7657480587f25db09b34bf33b0652110fb03a8ad4fef`.

## Yeniden üretme ve doğrulama

```powershell
python ml/guidance-lm/rebuild_sanpo_labels.py --source <v1-data> --output <new-v2-data> --reference <previous-best.pt>
python ml/guidance-lm/package_yolo_colab.py --data <new-v2-data> --weights <original-yolo26n.pt> --output <new-v2.zip>
python -m unittest discover -s ml/guidance-lm -p test_sanpo_boxes.py
python -m unittest discover -s ml/guidance-lm -p test_kaggle_notebook.py
```

6 mask/veri temizleme testi ve 12 notebook/checkpoint testi geçti. ZIP CRC ve sınıf/etiket aralık kontrolleri geçti. Yeni notebook'un tüm kod hücreleri derlendi; gerçek v2 verisiyle hazırlık hücresi GPU olmadan çalıştırıldı. 1.132 kalan görüntünün etiket hash'i kaynakla eşleşti. Veri/ağırlıklar Git dışında tutulur. Yeni eğitim, Kaggle GPU koşusu ve performans artışı henüz yok.

Sonraki komut/iş: `ml/guidance-lm/kaggle-yolo-sanpo-v2.ipynb` dosyasını Kaggle'a import edip private v2 Dataset'i Add Input ile ekle. Yeni koşu adı pilot-label-v2; hazır YOLO26n'den 20 epoch, 640, batch 8, seed 42, AMP, patience 5. V1 checkpoint'inden resume YAPMA; v2 koşusu kesilirse onun checkpoint'iyle devam et. Notebook eski modelin referans val ölçümünü, yeni eğitimi ve aynı val üzerindeki yeni model tablosunu ayrı hücrelerde üretir. İlk iki tablonun farkı model etkisini gösterir; eski 263 görüntülü val skoru doğrudan yeni 255 görüntülü skorla karşılaştırılamaz. Son test kapalıdır. False-safe rate ve Android P95 ölçümü bekler.

Kaynaklar: https://github.com/google-research-datasets/sanpo_dataset ; resmî labelmap.json, labeltype.json ve tensorflow_dataset.py. SANPO verisi CC BY 4.0; diğer kaynak/lisans kayıtları paket içindeki base-source-manifest.json altında korunur. Resmî metadata kopyaları audit/official altındadır.
