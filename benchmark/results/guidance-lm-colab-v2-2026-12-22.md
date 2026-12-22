# Colab Transformer V2 – test ve hata analizi (22 Aralık 2026)

Kullanıcının Colab'dan aktardığı best.pt, history.json, tokenizer.json ve predictions-test.jsonl yerel olarak doğrulandı. Checkpoint 4. epoch, seed 42, batch 64, LR 0,0005, 598 token, 902.656 parametre. Checkpoint SHA-256: `18bfd18b6b9201c88950caa6d317d4a048e3a13f0b67bb3864e5987a78337561`. Tokenizer hash'i ve eğitim/doğrulama/test veri hash'lerinin tümü eşleşti. Test satırlarının 2.039 kimliği ve hedefleri kaynak JSONL ile aynı.

## Eğitim

| Epoch | Eğitim kaybı | Val kaybı | Karar doğruluğu | Süre (s) |
|---:|---:|---:|---:|---:|
| 1 | 1,02098 | 0,09170 | %100 | 6,77 |
| 2 | 0,07169 | 0,05927 | %100 | 6,89 |
| 3 | 0,05825 | 0,05406 | %100 | 6,39 |
| 4 | 0,05604 | 0,04941 | %100 | 7,05 |
| 5 | 0,05397 | 0,05064 | %100 | 6,73 |

En düşük val kaybı 4. epoch'ta. Toplam epoch süresi 33,84 s.

## Test

2.038/2.039 doğru karar, 1.259/2.039 tam metin eşleşmesi, 1.030/1.035 beklenen nesne adı, 2.039/2.039 EOS. Sentetik 2.000/2.000, kutu kaynaklı 38/39 doğru karar. Uyarı beklenen 1.562 senaryonun birinde NO_HAZARD_DETECTED üretildi. Bu oran gerçek dünyadaki false-safe rate ölçümü değildir.

Tek karar hatası ROD:IMG_19279. Ham kaynak etiketi Manhole; daha önce kapalı rögar olarak görsel denetimden geçmiş, açık rögar hedefinden çıkarıldığı için türetilen etiket dosyası boş. Sahne metni tek kare, takip/mesafe/yol bilgisi bilinmiyor. Beklenen STOP_AND_SCAN, tahmin NO_HAZARD_DETECTED. Kapalı rögarın kendisi açık rögar tehlikesi olarak sayılmaz; hata eksik gözlemin güvenli varsayılmasından kaynaklanır.

Eğitim ve val bölümlerinde 'Nesneler: etiket yok.' girdisi bulunmuyor; testte bir tane var. Aynı betimlemeler ayrımlar arası sızıntıyı önlemek üzere test grubunda korunmuş. Ek tanı deneyinde beş boş gözlem (tek kare, kamera kesintisi, yetersiz takip, mesafe yok, geçilebilirlik bilinmiyor) aynı yanlış NO_HAZARD_DETECTED kararını üretti. Direk içeren karşılaştırma girdisinde STOP_AND_SCAN döndü. Bu altı örnek hata teşhisi içindir.

Beklenen nesne adına uymayan beş mesajdan dördünde gerçek kutu türevi girdide başka bir mevcut nesne seçildi. Sentetik test:994 örneğinde doğrulanmış yol engeli trafik konisi iken model kamyonu güzergâh engeli olarak bildirdi. Bu, güvenlik açısından nesne ve yol ilişkisi tutarlılığını ayrı ölçmemiz gerektiğini gösterir.

## Sonraki çalışma

- Boş tespit, eksik alan, kamera yokluğu ve düşük güvene ilişkin bağımsız sentetik örnekleri eğitim/veri ayrımına ekle. Açığa çıkmış test satırını eğitim örneği olarak kullanma.
- Yeni bağımsız gerçek klipleri etiketle. Mevcut test sonuçları V2 raporu olarak dondurulur.
- Android RiskAssessor kesin güvenlik koşullarını uygular; doğrulanmış yol engeliyle tutarlı olmayan serbest metin kabul edilmez.
- Varsayılan Android modelini değiştirme kararı cihazda güvenlik ve P95 ölçümüne bağlı.

Dosyalar `ml/runs/guidance-colab-v2/` altında Git dışında saklandı. Tanı sonuçları `diagnostic-empty-observations.json` dosyasında. Bağımsız gerçek video testi, Android entegrasyonu ve cihaz ölçümü bekliyor.
