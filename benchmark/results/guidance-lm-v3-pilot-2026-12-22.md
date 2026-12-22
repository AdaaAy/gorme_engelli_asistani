# V3 veri genişletme ve pilot — 22 Aralık 2026

V2 Colab modeli, veri ve hata raporu donduruldu. V3, boş gözlem ve başka nesneyi yol engeli olarak söyleme hatalarını hedefliyor.

## Veri

| Bölüm | V2 | V3 | Ek örnek |
|---|---:|---:|---:|
| Eğitim | 20.451 | 32.743 | 12.292 |
| Doğrulama | 2.165 | 3.405 | 1.240 |
| Sabit regresyon | 2.039 | 2.039 | 0 |
| Yeni sentetik challenge | — | 1.227 | 1.227 |

Eğitimde 292 boş/belirsiz gözlem, 6.000 doğrulanmış çoklu nesne engeli, 3.000 tek kare nesne önceliği ve 3.000 eksik/çelişkili gözlem eklendi. Challenge'da sırasıyla 27, 600, 300 ve 300 örnek var. Yeni çoklu nesne kombinasyonları grup bazında bölündü. Boş gözlem durum kombinasyonları da ayrı gruplara atanır. Veri şablonları sentetiktir; kaynak görüntü koşulları ve gerçek geçilebilirlik doğrulaması bekliyor.

39.414 örneğin girişleri ve kimlikleri benzersiz. V2 test dosyası byte düzeyinde değişmedi, SHA-256 `7d960527d7407feaba3b66bd29e8af9adff75298d496ee211abe33b50ca2ceda`. V3 challenge SHA-256 `938806a9c94decef2d8b4584cd7c3803c42c2d6d95de91a4d9db48b07846abb0`.

## Yerel pilot

RTX 3050 Laptop, PyTorch 2.11.0+cu128, Python 3.12, seed 42, batch 64, 5 epoch, LR 0,0005. Aynı 4 katmanlı mimari, yeni 630 tokenlı tokenizer ve 906.752 parametre. Ağırlıklar sıfırdan başlatıldı.

| Epoch | Eğitim kaybı | Val kaybı | Karar doğruluğu | Süre (s) |
|---:|---:|---:|---:|---:|
| 1 | 0,68037 | 0,06465 | %100 | 14,42 |
| 2 | 0,06171 | 0,05516 | %100 | 14,16 |
| 3 | 0,05168 | 0,04395 | %100 | 14,20 |
| 4 | 0,04743 | 0,04179 | %100 | 15,05 |
| 5 | 0,04482 | 0,03926 | %100 | 15,83 |

Serbest üretimde ilk 300 doğrulama örneğinde karar 300/300, EOS 300/300, tam mesaj 213/300, beklenen nesne 173/184. Yeni doğrulanmış engel alt grubunda hedef nesne 45/45, başka nesne adı 0/45. Tek kare öncelik alt grubunda hedef nesne 23/34; seçilen diğer adlar gözlemde mevcut. Bu sınıfın etiketi görüntüde merkez önceliği ve sınıf sırasından türetilir; gerçek tehlikeyi belirlemez. Yeni 104 doğrulama satırında girdide bulunmayan bilinen nesne adı 0/104.

Önceden açığa çıkmış beş boş gözlem hatasının beşi V3 pilotunda STOP_AND_SCAN oldu. Altıncı (direkli) kontrol de STOP_AND_SCAN olarak kaldı. V2 testindeki `synthetic:test:994` örneğinde trafik konisi doğru şekilde anıldı.

Bunlar tanı/regresyon ve doğrulama sonuçlarıdır. V3 challenge'ın sonucu Colab'da doğrulama kaybına göre seçilen adayla elde edilecek. Gerçek cihaz güvenliği, false-safe rate ve P95 henüz ölçülmedi.

## V2 referansının yeni challenge sonucu

V2 Colab checkpoint'i değişmeden yeni 1.227 örnek üzerinde çalıştırıldı. Challenge dosyası manifest hash'i ile doğrulandı. V2: 1.125/1.227 doğru karar, 69/1.227 uyarı beklenirken NO_HAZARD_DETECTED, 751/900 beklenen nesne adı, 14/1.227 girdide bulunmayan bilinen nesne adı. Boş gözlem 7/27, eksik gözlem 218/300, doğrulanmış engel 600/600, tek kare öncelik 300/300 doğru karar (öncelikli nesne 152/300). V3 Colab sonucu aynı örneklerle karşılaştırılacak. Bu kontrollü stres setinin tamamında uyarı beklenir; V2 regresyonunda engel tespit edilmeyen örnekler de bulunur.

## Dosyalar

- `ml/datasets/guidance-v3/`, `ml/datasets/guidance-colab-v3.zip`: Git dışında veri ve eğitim paketi.
- `ml/guidance-lm/colab-v3.ipynb`: Colab GPU eğitimi, dondurulmuş V2 regresyonu ve yeni challenge değerlendirmesi.
- `ml/runs/guidance-v3-pilot/`: yerel model, tokenizer, history, doğrulama ve tanı karşılaştırması.
- Sonraki adım Colab GPU, ayrı Drive klasörü `gorme-asistani/guidance-v3`. Etiketlenmiş gerçek kayıtlar ve mevcut Android RiskAssessor doğrulaması öncelikli.
