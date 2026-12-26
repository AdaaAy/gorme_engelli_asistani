# 0020 — Zemin görülmediğinde, ses kısıkken ve Türkçe ses yokken verilen işaretler

Tarih: 27 Aralık 2026. Durum: kabul edildi (ekip kararı); tablette deneme bekliyor.
Bağımsız incelemenin A1-09 ve A1-10 bulgularını ve 0017'deki "ses kısıksa duyulmaz" sınırını ele alır.

## Karar (Adım Lab 0.9.21, yalnız ana yönlendirme ekranı)

- **Zemin görülmüyor:** Görüntü 2 saniye çok karanlıksa "Çok karanlık. Yolu ve kaldırımı ayırt edemiyorum." denir.
  Model hata verirse veya 5 saniye sonuç üretmezse "Zemin tanıma durdu. Yol uyarısı veremiyorum." denir. Durum sürerse
  30 saniyede bir yinelenir. Karanlıkta derinlik de yoksa körlük cümlesi "Çok karanlık. Durun ve çevreyi tarayın." olur.
- **Ses kısık:** Medya sesi %40'ın altındaysa başlatma penceresinde ve yönlendirme ekranında yazı çıkar. Başlangıçta bir kez
  uzun titreşim ve "Ses düzeyi düşük. Sesi açın." cümlesi verilir. Uygulama sesi kendisi değiştirmez.
- **Türkçe ses yok veya konuşma kapalı:** "Ölçüm başladı" yükselen üç ton, "göremiyorum" kalın iki ton ve iki uzun titreşimdir.
  Türkçe ses varsa tonlar eskisi gibidir.
- Bip ve "Dur" kuralları, eşikleri ve önceliği değişmedi. Yeni cümleler bip çalarken söylenmez ve uyarı gelince kesilir.

## Sınırlar

- Ses kısıkken söylenen cümle de kısıktır. Titreşim motoru olmayan cihazda (SM-X210) yalnız yazı ve kısık ses kalır.
- Türkçe ses yokken karanlık ve model durması yalnız ekranda görünür, ayrı bir tonu yoktur.
- Aşırı parlak veya ayrıntısız görüntüde zemin tahmini yine sessizce atılır; düz duvar karşısında sürekli konuşmamak için söylenmez.
- Karanlık eşiği (ortalama parlaklık 22/255) sahada ayarlanmadı.
