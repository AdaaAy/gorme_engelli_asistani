# Özgün dil modeli pilotu — 22 Aralık 2026

## Veri

Kaynak: `bitirme_projesi/ml/datasets/coco-wotr-rod26-v1`, 1.090 görüntü (751/247/92), 26 sınıf, aday incelemesi bekliyor. Manifest SHA256: `67466d7864659cd02fa5f5f3c068e8248f246cebc35c4a7fda6df0771288b778`. Tüm YOLO etiket hash'leri doğrulandı, manifest kimliklerinin görüntü hash'leri çakışmadı. Aynı metinsel betimleme yalnızca bir bölüme alındı. Kaynak görsellerin koşulları ve etiketlerin görsel incelemesi bekliyor.

| Bölüm | Sentetik | Kutu kaynaklı | Toplam |
|---|---:|---:|---:|
| train | 20.000 | 451 | 20.451 |
| val | 2.000 | 165 | 2.165 |
| test | 2.000 | 39 | 2.039 |

Kutu kaynaklı her örnek tek kare bilgisiyle STOP_AND_SCAN olarak etiketlenir. Ölçülmüş tehlike kararı mevcut değildir. Sentetik yol ilişkisi ve mesafe simülasyon varsayımıdır. 32 hedeften scooter, kaldırım kenarı, çukur, kapı, durak tabelası ve durak kabini birleşik adayda yoktur.

## Eğitim

- Python 3.12, PyTorch 2.11.0+cu128, tokenizers 0.23.3, RTX 3050 Laptop 4 GiB.
- Sıfırdan rastgele ağırlıklar, seed 42, 4 katman, 128 genişlik, 4 head, 512 FFN, context 256, dropout 0.1, AdamW LR 0.0005, batch 64.
- V1: 593 gerçek token, 902.016 parametre, 1 epoch 7,56 s. Val loss 0,05984; karar doğruluğu 1,0. V1 genel mesajlar üretir.
- V2: 598 gerçek token, 902.656 parametre. Girdiyle ilişkili nesne adı üretimi eklendi, model yeniden rastgele başlatıldı.

| V2 epoch | Eğitim kaybı | Val kaybı | Karar doğruluğu | Süre |
|---:|---:|---:|---:|---:|
| 0 | — | 6,39683 | %0 | — |
| 1 | 1,02496 | 0,09376 | %100 | 8,42 s |
| 2 | 0,07143 | 0,05656 | %100 | 8,36 s |
| 3 | 0,05913 | 0,05622 | %100 | 8,34 s |

Serbest üretim için 100 doğrulama satırı (92 sentetik, 8 kutu kaynaklı): 100 doğru karar, 64 tam mesaj eşleşmesi, 100 EOS, gerekli nesne adını 46/47 mesajda içerdi. Uyarı beklenen 77 satırda NO_HAZARD_DETECTED tahmini 0. Bir kutu kaynaklı örnek beklenen nesne adını içermedi.

Şablonlarla üretilen kararlar girdideki açık sahne bilgileriyle yakından ilişkili. Bu yüksek skorlar gerçek dünya genellemesi veya Android güvenliği kanıtı değildir. Nihai test ayrımına dokunulmadı. Bağımsız gerçek video ve geçilebilir alan etiketleri, gerçek RiskAssessor karşılaştırması, gecikme ve mobil doğrulama bekliyor.

## Çalıştırılan kontroller ve dosyalar

- 24.655 girdi benzersizliği ve kutu kaynaklı güvenli hedef kontrolü.
- Colab hücrelerinin Python söz dizimi ve zip bütünlük kontrolü.
- Causal attention kontrolünde gelecekteki token değişimi önceki üç konumun logitlerini değiştirmedi. Hedef maskesi yalnızca cevap tokenlarını kayba dahil etti.
- Eğitim, checkpoint yazımı ve serbest üretim çalıştı.
- Checkpoint ve optimizer yüklemesi aynı seed/batch/LR ile doğrulandı.
- Çalışma alanı `C:/Users/ada ay/Desktop/bitirme_guidance_lm`; dal `codex/guidance-transformer`.
- Veri: `ml/datasets/guidance-v2/`; checkpoint ve tokenizer: `ml/runs/guidance-v2/`; Colab veri + kod paketi: `ml/datasets/guidance-colab-v2.zip`.
- Sonraki komut: Colab'da `ml/guidance-lm/colab.ipynb` ve ilgili zip; 5 epoch, seed 42, batch 64. Bağımsız gerçek sahneleri hazırlamadan güvenlik veya üretim entegrasyonu kararı alınmayacak.

Veri ve checkpoint'ler Git dışında tutulur.
