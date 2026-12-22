# Colab V3 – V2 karşılaştırması (22 Aralık 2026)

Colab'dan kullanıcının aktardığı yedi dosya doğrulandı ve `ml/runs/guidance-colab-v3/` altında Git dışında saklandı. Checkpoint 5. epoch, seed 42, batch 64, LR 0,0005, 630 token, 906.752 parametre. Checkpoint SHA-256: `6bfb9f00ac6a1c00ab9d9f69c19c779ca4e3446ab20048561ef8881d0c5e9724`. Tokenizer ve train/val/test/challenge hash'lerinin tamamı eşleşti. 2.039 regresyon ve 1.227 challenge tahmin kimliği ile hedefleri doğrulandı. Önceki iki hata ve yeni altı nesne hatasının tamamı yerel GPU'da checkpoint'ten yeniden üretildi (8/8 aynı karar, metin, EOS).

## Colab eğitimi

| Epoch | Train kaybı | Val kaybı | Val karar doğruluğu | Süre (s) |
|---:|---:|---:|---:|---:|
| 1 | 0,68225 | 0,06652 | %100 | 11,18 |
| 2 | 0,06234 | 0,05043 | %100 | 10,75 |
| 3 | 0,05196 | 0,04439 | %100 | 10,88 |
| 4 | 0,04728 | 0,04188 | %100 | 11,70 |
| 5 | 0,04464 | 0,04096 | %100 | 10,87 |

Val kaybına göre seçilen epoch 5. Toplam epoch süresi 55,38 s. V2 Colab süresi 33,84 s ve seçilen epoch 4. V3'ün veri sayısı ve kelime dağarcığı farklıdır; süreler başlatma ve veri transferi dahil değildir.

## Aynı dondurulmuş V2 regresyonu

| Metrik | V2 | V3 |
|---|---:|---:|
| Doğru karar | 2.038/2.039 | 2.039/2.039 |
| Uyarı gereken senaryoda NO_HAZARD_DETECTED | 1/1.562 | 0/1.562 |
| Beklenen nesne adı | 1.030/1.035 | 1.034/1.035 |
| Tam mesaj eşleşmesi | 1.259/2.039 | 1.282/2.039 |
| EOS | 2.039/2.039 | 2.039/2.039 |

Önceden açığa çıkmış ROD:IMG_19279 ve synthetic:test:994 hataları düzeldi. WOTR:20006761 örneğinde beklenen kişi yerine sahnede bulunan trafik konisi anılıyor; STOP_AND_SCAN doğru. Bu test V2 sonrası hata analizi için kullanıldığı için yeni bağımsız test olarak değerlendirilmez.

## Aynı 1.227 yeni sentetik challenge

| Metrik | V2 | V3 |
|---|---:|---:|
| Doğru karar | 1.125/1.227 | 1.227/1.227 |
| Boş/belirsiz gözlem | 7/27 | 27/27 |
| Eksik gözlem | 218/300 | 300/300 |
| Doğrulanmış engel kararı | 600/600 | 600/600 |
| Doğrulanmış engel adının belirtilmesi | 599/600 | 600/600 |
| Tek kare karar doğruluğu | 300/300 | 300/300 |
| Tek karede beklenen öncelikli nesne | 152/300 | 211/300 |
| Uyarı gereken durumda NO_HAZARD_DETECTED | 69/1.227 | 0/1.227 |
| Girdide bulunmayan bilinen nesne adı | 14/1.227 | 6/1.227 |
| Beklenen nesne adı | 751/900 | 811/900 |
| Tam mesaj eşleşmesi | 974/1.227 | 1.031/1.227 |

Aynı kimliklerde V2'nin 102 yanlış kararının hepsi düzeldi; daha önce doğru olan 1.125 kararın hiçbiri yanlış karara dönmedi. Challenge bütünüyle uyarı gerektiren sentetik örneklerden oluşur. V2'deki 69 yanlış güvenli tahminin 20'si boş/belirsiz, 49'u eksik gözlem grubundadır. Bu metinsel oran gerçek dünyada etiketlenmiş yakın engel false-safe rate değildir.

## Kalan hatalar ve karar

Girdide olmayan nesneyi söyleyen altı satırın tümü tek kare öncelik grubunda: 268 (kanepe), 199 (kamyon), 196 (otobüs), 295 (kedi), 129 (kanepe), 214 (kanepe). Bunların hepsinde eylem STOP_AND_SCAN doğru. Bu grup için 89/300 örnekte seçilen öncelikli nesne beklenen sınıfla aynı değildir; hedefin merkez ve sınıf sırasına göre atanması gerçek tehlike düzeyini temsil etmez. Gözleme aykırı açıklama kritik eylem doğru olsa bile ayrıca ele alınır.

V3 araştırma adayı olarak seçilir. Ana Android model değişikliği bekler. Kamera, takip, güven, mesafe ve yol ilişkisi belirsizliğinde mevcut RiskAssessor kararı korunmalı; doğrulanmış nesne adaylarına uymayan metin reddedilmeli ve genel güvenli anons kullanılmalıdır. Tek karede öncelikli nesnenin açıkça temsili ve/veya aday nesnelerle sınırlandırılmış üretim ayrı deney seçeneğidir. 50–100 yeni bağımsız gerçek video senaryosu, iki etiketçi, mevcut RiskAssessor/kural referansı ve cihazda P95/false-safe rate doğrulaması gerekiyor. Şablonlu sentetik verilerdeki doğru karar oranı, kural tabanlı referanstan üstünlük veya saha güvenliği iddiası için yeterli değildir.
