# 0010 - Göreve özel dil modeli deneyi

Durum: araştırma, 22 Aralık 2026.

## Bağlam

YOLO nesne kutularını üretir. Yürüyüş bağlamında nesnelerin yorumlanması, belirsizlik ve Türkçe açıklama üretimi ayrı bir problemdir. Danışman görüşmesinde özgün bir dil modeli istendi. Bir haftalık süreye uygun olarak sahne temsiliyle başlayan küçük bir model seçildi.

## Karar

Python/PyTorch ile sıfırdan başlatılan 4 katmanlı causal Transformer ve eğitim metinlerinden öğrenilen Türkçe byte-level BPE kullanılır. 26 sınıflı mevcut birleşik veri seti, etiketlenen görüntü nesnesinin görüntüdeki bölgesini tanımlar. Tek karede doğrulanamayan metrik mesafe, hareket ve geçilebilir alan bilinmiyor olarak saklanır. Sentetik sahneler açıkça ayrı işaretlenir.

Alternatifler arasında kural tabanlı metin üretimi, GRU ve hazır dil modeli uyarlaması yer aldı. Transformer seçimi sıfırdan eğitim ve otoregresif metin üretimini araştırmaya izin verir. Kural yaklaşımı karşılaştırma referansıdır.

## Sonuçlar ve sınırlar

Araştırma kodu `ml/guidance-lm/` altında bağımsızdır. Colab GPU ile tekrar eğitilebilir; checkpoint'ler epoch sonunda saklanır. Ana Android algılama ve ses yoluna bağlanmaz. Belirsizlikte StopAndScan, acil sesin doğrudan risk kararından üretilmesi ve iki cihazda bağımsız false-safe rate/P95 ölçümü entegrasyon için geçerlidir. Gerçek sahnelerde geçilebilir alan ve insan etiketleme doğrulaması tamamlanmadan yön komutu üretilmeyecektir.

[Deney raporu](../../benchmark/results/guidance-lm-pilot-2026-12-22.md).
