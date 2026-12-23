# ESHOT fotoğraf OCR pilotu

Durum: uygulama eklendi; gerçek fotoğraf ve cihaz doğrulaması bekliyor.
Bu protokol eğitim yapmaz. Paketlenmiş ML Kit Latin Text Recognition 16.0.1
ile fotoğraf hazırlama, metin okuma ve sayı adayı çıkarma başlangıcını ölçer.

## Kurulum ve kullanım

1. `android/` içinde `gradlew.bat :app:assembleBitirmeDebug` çalıştır.
   Deney her iki debug varyantında bulunur; ONNX ağırlıkları gerekmez.
2. APK'yı cihaza kur. Ana ekrandan **Fotoğraftan hat okuma deneyi** aç.
   Sistem fotoğraf seçicisi kullanılır; genel depolama izni gerekmez.
   Bu ekranda canlı kamera ve engel uyarısı çalışmaz; deney sabit yerde yapılır.
3. Tabelayı içeren fotoğrafı seç. İlk turda önceden kırpılmış tabela görüntüleri
   kullan; daha sonra aynı kaynakların tam karelerini ayrı deneyde değerlendir.
   Otomatik tabela bulma, nesne tespiti ve çok kareli doğrulama henüz yoktur.
4. Önceden belirlediğin benzersiz fotoğraf kodunu ve gerçek hat numarasını gir.
   Gerçek numarayı OCR çıktısına bakarak tahmin etme. **Örneği değerlendirmeye ekle**.
5. Sonraki fotoğrafa geç. Ekrandan çıkmadan **Sonuçları JSONL dosyasına aktar**.
   Kayıtlar bu deney ekranına aittir; dışa aktarma kalıcı sonuç dosyasını oluşturur.
   Fotoğraf ve URI dışa aktarılmaz; ham metin dışa aktarılır.

## Pilot örneklem

Önerilen başlangıç 50–100 farklı kaynak fotoğraftır; başarı garantisi değildir.
Gerçek hat numarasını kaynak fotoğraf koduyla eşleştiren yerel listeyi sakla.
Gündüz/gece, yakın/uzak, ön/yan tabela, açı, yansıma ve bulanıklık gruplarını
listeye kaydet. Okunamayan ve numarasız görüntüler için ayrıca olumsuz örnek
grubu oluştur; bunlarda gerçek numara yoksa mevcut tam eşleşme ekranına
uydurma numara girme. Bu grup şimdilik ayrı elle değerlendirilir.
Aynı videonun benzer karelerini bağımsız görüntü sayma. Ham kişisel verileri
ve fotoğrafları Git'e ekleme.

## Kayıt ve değerlendirme

Her satır: `schema_version`, `sample_id`, `sample_name`, zaman,
kaynak commit/kirli çalışma ağacı, uygulama ve OCR kitaplık sürümü,
cihaz/API, ham metin, tekilleştirilmiş sayı adayları, beklenen hat ve süre.
1–4 basamaklı bağımsız sayılar adaydır; plaka, saat veya araç numarası da
aday çıkabilir. Harfler rakama çevrilmez, uzun sayılar kesilmez.

- `EXACT_MATCH`: yalnız bir aday var ve beklenen numarayla aynen eşleşiyor.
- `AMBIGUOUS`: birden fazla farklı sayı adayı var; beklenen sayı içerse de başarı sayılmaz.
- `MISMATCH`: tek aday yanlış.
- `NO_CANDIDATE`: sayı adayı yok.

Tam eşleşme = EXACT_MATCH / kaydedilen örnek sayısı. Diğer üç sonucu ayrı
say. Okuma/erişim istisnaları ekranda hata verir ve otomatik kaydedilmez;
bu fotoğraf kodlarını ayrı hata listesine yaz, raporda toplam denenen görüntü
sayısı ve bu hataları da belirt. Başarısız örnekleri sessizce örneklemden çıkarma.

`photo_read_elapsed_ms`, fotoğrafı açma/hazırlama ve OCR'nin toplamıdır;
model başlatma etkisini içerir. Canlı uyarı P95'i veya gerçek ses başlangıcı
değildir. OCR başarısı, hat yönünü, biniş güvenliğini veya false-safe rate'i
doğrulamaz. Tekrarlanan fotoğraf kodları aynı ekran oturumunda eklenemez;
farklı oturumlarda tekrarları sonuçları birleştirirken ayıkla.

İlk raporda cihaz, sürüm, örneklem grupları, tam eşleşme/yanlış/belirsiz/boş
sonuçlar, işlem hataları ve süre dağılımını `benchmark/results/` altında yaz.
Henüz gerçek fotoğraf doğruluğu veya cihaz performansı sonucu yoktur.

Kaynak: [ML Kit Android Text Recognition](https://developers.google.com/ml-kit/vision/text-recognition/v2/android).

## Uygulama doğrulaması — 30 Kasım 2026

- `:perception:testDebugUnitTest`: 43 test, hata yok; 3 yeni sayı adayı testi dahil.
- `:app:assembleBitirmeDebug` ve `:app:lintBitirmeDebug`: başarılı.
- ADB'ye bağlı cihaz yoktu. Fotoğraf seçimi, gerçek OCR, dosya dışa aktarma
  ve TalkBack cihazda doğrulanmadı. Bunlar doğruluk ölçümünden önce denenmeli.
