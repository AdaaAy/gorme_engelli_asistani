# Veri hazırlama ve model eğitimi çalışma planı

Tarih: 21 Aralık 2026. Durum: önerilen çalışma planı, henüz eğitim başlatılmadı.
[Geliştirme planındaki](gelistirme-ve-dogrulama-plani.md) G02, G07, G08, G09 ve
G13 görevlerini ayrıntılandırır. Kaynak seçimi ve gerekçesi
[32 sınıflı literatür analizinde](engel-tanima-literatur-analizi.md) yer alır.

## Aşama sırası ve teslim ölçütleri

| Aşama | İş | Tamamlanma ölçütü |
|---|---|---|
| 0 | Ortam ve hedef sınıfları kesinleştir | GPU/VRAM, disk, Python/PyTorch/CUDA, mevcut eğitim ağırlıkları ve ONNX modeli envanteri; 32 sınıfın sürümlü eşlemesi |
| 1 | COCO pilotunu denetle ve genişlet | 17 hedef için sınıf bazında denetlenmiş örnekler, kaynak split ve lisans manifesti |
| 2 | WOTR'yi hazırla | VOC → YOLO dönüşümü; kaynak kimlikleri, split ve gerekli sınıfların kutu/örnek sayısı |
| 3 | ROD'yi hazırla | Etiket eşlemesi, WOTR/COCO ile tekrar taraması, rögar ve bariyer durum kontrolü |
| 4 | VIDVIP'yi hazırla | Merdiven, kapı, yol babası ve durak tabelası örnekleri; sınıf sözlüklerinin uyumu |
| 5 | MicroVision ve Roadway Obstacle | Scooter ve çukur örnekleri; sürücü/araç ayrımı, kamera perspektifi denetimi |
| 6 | Özgün İzmir çekimleri | Ayrı train/val/test oturumları, öncelikli sınıflar ve zor negatifler, iki etiketçinin kontrolü |
| 7 | Birleşik veri setini üret | Eksik kutuların giderilmesi, sızıntısız split, görüntü/etiket denetimi, sınıf dağılımı ve manifest |
| 8 | Temel model ölçümü ve eğitim pilotu | Mevcut ONNX/YOLO modeliyle sabit test değerlendirmesi; küçük GPU pilotu ve kurtarılabilir checkpoint |
| 9 | Eğitim deneyleri ve hata analizi | A/B/C deneyleri, sınıf recall/precision/AP, kaçırma ve karışıklık tablosu; tekrar eden deney kaydı |
| 10 | ONNX export ve cihaz ölçümü | Girdi/çıktı şekli, sınıf sırası, sayısal karşılaştırma, model hash'i, iki cihazda false-safe rate ve P95 |

Aşama 6'nın çekimleri kaynak hazırlığıyla paralel başlayabilir. Sabit test seti
Aşama 8'den önce ayrılmalı. SideGuide ve Curb Alerting erişim koşullarına bağlı
ek kaynaklardır. Erişim alınamazsa öncelikli çekimler ve mevcut adaylar
üzerinden plan ilerler.

## Aşama 0–5: Açık veri kaynaklarının hazırlığı

Mevcut [COCO hazırlama aracı](../ml/COCO.md) 200/50 görüntülük pilot üretmiştir.
İlk komut bu aracın testleri ve mevcut manifestin denetimidir. Pilotun 80 sınıf
listesi, 32 hedefin yeterli örneğe sahip olduğu anlamına gelmez.

1. Önce COCO 17 hedef sınıfını seç; her sınıfın train/val kutu ve görüntü sayısını çıkar.
2. WOTR, ROD ve VIDVIP ile eksik sokak sınıflarını ekle.
3. MicroVision ile scooter, Roadway Obstacle ile çukur açığını azalt.
4. Her kaynakta orijinal etiket, görüntü kimliği, lisans, split, kaynak URL,
   SHA-256 ve hedef etiket eşlemesini sakla. Erişim şartı olan veri için
   koşulları ve izin durumunu kaydet.
5. Aynı görüntü, video, veya türevleri kaynaklar arasında tekrar edebilir.
   Dosya hash'i ve yakın tekrar görsel denetimiyle grup oluştur. Kaynak
   split çakışmasında test grubunu koru; eğitimdeki kopyaları çıkar.

Ham veri, model ağırlığı ve kişisel bilgiler Git dışında kalır. Yeni hazırlama
scriptleri ve yapılandırmalar sürümlenir. Görüntüde görünen ancak kaynakta
etiketlenmeyen hedef nesneler yeniden etiketlenir. Belirsiz bölgeler kabul
edilen ignore yöntemiyle temsil edilemiyorsa görüntü incelemeye ayrılır.

## Aşama 6: Özgün veri toplama

| Hedef | Önerilen başlangıç pozitif görüntü sayısı | Örnekleme |
|---|---:|---|
| Durak tabelası | 300–500 | ESHOT farklı tabela tasarımları, yaklaşma açıları, ters ışık |
| Durak kabini | 300–500 | Camlı, açık, dolu, boş ve kısmi görünümler |
| Açık rögar | 200–400 | Güvenli, izinli çekimler; açık/yarı açık/kapalı ayrımı |
| Çukur | 300–500 | Kaldırım üzerindeki farklı biçimler, gölgeler |
| Kaldırım kenarı | 300–500 | İniş/çıkış, farklı açılar ve yüzeyler |
| Bariyer | 200–400 | Sabit, geçici ve farklı malzemeler |
| Elektrikli scooter | 200–300 | Dik, yere yatmış ve üzerinde kişi bulunan scooter |

Sayılar önerilen pilot hedefleridir; aynı görüntü birden çok nesne içerebilir.
Gerçek örnek sayısı öğrenme eğrisi, doğrulama recall ve saha kapsamıyla
güncellenir. İki etiketçi aynı 20 görüntüyü bağımsız işaretler ve
[G02 kurallarına](../benchmark/etiketleme-rehberi.md) göre uyuşmazlıkları çözer.

Zor negatifleri ayrı kaydet: kapalı rögar, gölge ve su birikintileri, durak
tabelasına benzeyen reklamlar, yol çizgileri, bariyerle karışan dekoratif çit.
Pozitif ve negatif görüntülerde farklı yolculuk saatleri, kamera yüksekliği,
uzaklık, örtülme ve cihaz koşulları temsil edilir.

## Aşama 7: Veri seti sözleşmesi

- Tek sürümlü 32 sınıflı ID sözlüğü oluştur; numaralandırma ve Android eşlemesini kaydet.
- Kaynakların train/val/test ayrımını koru. Özgün çekimleri güzergâh/oturum
  bazında önerilen yaklaşık %70/%15/%15 olarak ayır. Ardışık kareler farklı
  kümelere dağılmaz.
- Bağımsız İzmir test grubunu eğitime veya eşik seçimine dahil etme.
- Veri artırımlarını yalnız eğitim grubuna uygula. Validation/test doğal görüntüleri koru.
- Her split'te sınıf görüntü/kutu sayısını, eksik sınıfları, zor negatifleri ve
  kaynaktan gelen sınıf dağılımını raporla.
- Kaldırım çizgisi/segmentasyon kutu dönüşümü ile ayrı kişi/scooter kutusu
  kurallarını G02'ye uygun biçimde denetle.
- Kullanılan görüntü ve etiket dosyalarını eşleştir; bozuk, geçersiz koordinatlı,
  çakışan ve belirsiz örnekleri raporla. Tüm veri kaynaklarının lisanslarını kaydet.

## Aşama 8–9: Eğitim deneyleri

| Deney | Model başlangıcı | Veri | Amaç |
|---|---|---|---|
| A0 | Mevcut hazır COCO modeli ve mevcut açık-kelimeli YOLOE ONNX | Sabit İzmir test seti | Eğitimsiz mevcut referansları ölç; desteklenmeyen sınıfları kaydet |
| A | COCO ön eğitimli YOLO11n | COCO 17 hedef | Genel nesne performansı referansı (diğer 15 sınıf için destek yok) |
| B | Aynı COCO ön eğitimli YOLO11n | COCO + denetlenmiş açık engel kaynakları | Açık veri katkısını ölç; eksik hedefleri raporla |
| C | Aynı COCO ön eğitimli YOLO11n | B karışımı + özgün İzmir train verisi | Yerel veri katkısını ölç |
| D | COCO ön eğitimli YOLO26n | C ile aynı 32 sınıflı veri | Hafif model adayı karşılaştırması |

Model seçimi ve eşik ayarı validation ile yapılır. Test bir kez seçilen
adaylarda son karşılaştırma için kullanılır. A/B/C aynı başlangıç checkpoint'i,
kaynak split'leri ve eğitim ayarlarıyla karşılaştırılır. Desteklenmeyen sınıflar
ayrı bildirilir; 32 sınıf makro recall raporunda kaçırma olarak ele alınır,
desteklenen sınıfların ayrı makro recall'ı da gösterilir.
Gerekirse B'den C'ye düşük öğrenme oranlı devam eğitimi ayrı deney olarak
yapılır; doğrudan C deneyinin karşılaştırılabilirliğini değiştirmez.

### Başlangıç konfigürasyonu

| Ayar | Öneri |
|---|---|
| Model | YOLO11n, karşılaştırmada YOLO26n; lisans, ağırlık ve export uyumu kontrolünden sonra |
| Çözünürlük | 640×640; mobil uygulamanın 320×320 girdisi ayrıca karşılaştırılır |
| Pilot | Küçük, her erişilebilir hedefi temsil eden alt küme; 5–10 epoch |
| Tam eğitim | 100 epoch, patience 20 |
| Batch | 16 başlangıç; VRAM sonucu ile belirlenir, aynı karşılaştırmada sabit |
| Optimizer ve LR | Pilot sonucunda belirle, gerçek optimizer ve başlangıç LR'sini kaydet |
| LR schedule | Cosine decay |
| Mixed precision | Desteklenen CUDA'da açık, aksi hâlde pilotla uyumlu |
| Seed | 42 |
| Mosaic | Eğitimde sınıfa uygun; son 10 epoch kapalı aday |
| Diğer artırımlar | Bulanıklık, gürültü, hafif dönme, parlaklık, ölçek, yatay çevirme |

ROD çalışması 100 epoch, patience 20, batch 128, 640×640 ve seed 42 kullanmıştır.
Bizim batch 16 önerimiz donanım kapasitesini gözeten pilot tercihtir.
Aşama 0 tamamlanmadan tam eğitim parametreleri kesinleşmez.

Ultralytics arayüzüyle örnek eğitim komutu (veri YAML ve ağırlıklar
hazırlandıktan sonra, kurulu sürümle uyumu kontrol edilerek çalıştırılır):

```powershell
yolo detect train model=yolo11n.pt data=ml/configs/engeller32.yaml imgsz=640 epochs=100 batch=16 patience=20 seed=42 cos_lr=True amp=True close_mosaic=10 project=ml/runs name=yolo11n_c
```

Bu YAML, ağırlıklar ve deney çıktıları planlanan artefaktlardır; mevcut
dosya oldukları varsayılmamalı. Çözünürlük, başlık ve export davranışı
seçilen sürümün [resmi eğitim dokümantasyonu](https://docs.ultralytics.com/modes/train)
ile kontrol edilir. Eğitim kesilirse aynı koşullarda son checkpoint'ten
resume edilir.

### Her deneyde kayıt altına alınacaklar

- Git commit, model adı ve kaynak checkpoint SHA-256, etiket sözlüğü sürümü
- Dataset manifest özeti, split dağılımı ve kaynak lisans bilgileri
- GPU, VRAM, OS, Python, CUDA, PyTorch, Ultralytics sürümü
- Gerçek tüm eğitim parametreleri, seed, başlangıç/bitiş ve son checkpoint yolu
- Train/val loss, precision, recall, mAP50, mAP50-95, sınıf bazlı sonuçlar
- Model boyutu, masaüstü çıkarım süresi, belirsiz ve yanlış tespit örnekleri

Hata analizinde yayaya yakın engeller, küçük nesneler, örtülme ve düşük ışık
grupları ayrı incelenir. Yeni görüntüler ve zor negatiflerle fine-tuning yapılır.
Kaldırım kenarı / çukur için kutu geometrisi yetersiz bulunursa ayrı
segmentasyon deneyi; nadir sınıf performansı yetersizse etiket düzeltmesi,
sınıf örneklemesi ve kontrollü veri artırımı denenir.

## Aşama 10: Export ve doğrulama

1. En iyi validation adayını ONNX FP32 olarak dışa aktar. Giriş şekli,
   normalizasyon, kanal sırası, çıktı/NMS biçimi ve 32 sınıf sırasını doğrula.
2. Aynı görüntülerde PyTorch ve ONNX çıktılarıyla karşılaştır. Ayrı FP16 ve
   uygun INT8 adaylarını test et; nicemleme kalibrasyonu için eğitim grubunu kullan.
3. 320 ve 640 girdilerde model başarımı ve cihaz gecikmesini ayrı karşılaştır.
4. Etiketli sahnelerle [benchmark protokolüne](../benchmark/README.md) göre
   yakın engelde false-safe rate, uyarı kaçırma, analizden ses isteğine P95,
   örnek sayısı, kaynak kullanımı ve kamera koşullarını ölç.
5. Tab A9+ ve diğer Android cihazda güvenli varsayılan, zamansal tutarlılık,
   mesafe güvenilirliği ve ses/TalkBack davranışını doğrula.
6. P95 hedefi <250 ms ve güvenlik ölçümleri uygun olduğunda G09 entegrasyon
   kararı ADR ile kaydedilir. False-safe rate kötüleşiyorsa ya da ölçülmemişse
   başarı iddiası ve varsayılan model değişikliği yapılmaz.

## İlerleme kayıtları

| Aşama | Durum |
|---|---|
| 0 | Hedef 32 sınıf taslağı var; nihai etiket turu ve ortam envanteri bekliyor |
| 1 | İlk 200/50 COCO pilotu tamamlandı; hedef sınıflara göre genişletme bekliyor |
| 2–7 | Kaynaklar araştırıldı; indirme, denetim, yerel çekim ve birleştirme bekliyor |
| 8–10 | Model eğitimi, export ve cihaz doğrulamaları bekliyor |

İlk tamamlanacak işler G02 bağımsız etiketleme turu, GPU ve checkpoint
envanteri, mevcut COCO pilotunun sınıf sayımıdır. Her deneyden sonra
`benchmark/results/` altında tarihli rapor, tam parametre/manifest ve
checkpoint yolu ile sıradaki komut kaydedilir. Ham veriler Git dışında tutulur.
