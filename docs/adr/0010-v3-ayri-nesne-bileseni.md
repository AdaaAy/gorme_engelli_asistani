# ADR 0010: V3 nesne tespitini semantik modelden ayrı hazırlama

Durum: Deneysel olarak uygulandı. Tarih: 24 Aralık 2026.

## Bağlam

Adım Lab'ın semantik model entegrasyonu ekip arkadaşı tarafından sürdürülüyor.
Yüzey maskesiyle birlikte V3 nesne kutularına ihtiyaç var; aynı model ve oturum
dosyalarını iki kişinin değiştirmesi entegrasyon çatışması yaratır. İki modelin
birlikte cihaz gecikmesi ve güvenli alan doğruluğu henüz ölçülmedi.

## Karar

Kutu sözleşmesi saf Kotlin `core/objects` paketinde; ONNX çalıştırıcısı ve
Compose çizimi `app/objects` paketinde ayrı tutulur. İlk kullanım yalnız Debug
sürümünde bağımsız fotoğraf Activity'sidir. Mevcut semantik çalıştırıcı,
oturum/kamera yönetimi ve yön/ses kararları değiştirilmez. Model ve export
manifesti semantik ağırlıklardan ayrı `objects/` altında tutulur.

Alternatifler: kutuları semantik `Prediction` içine koymak sorumlulukları ve
ekip çalışmalarını birleştirir; baştan çift model kamera hattı kurmak, henüz
doğrulanmamış zamanlama ve güvenlik kararlarını bu işe ekler. İkisi ertelendi.

## Sonuç

V3 kayıtlı görüntülerle ayrıca sınanabilir. Kare kimliği, dik kaynak boyutu,
monoton zaman ve model kimliği gelecekteki sonuç eşlemesine taşınır. Geçerli
bir nesne sonucu veya kaldırım maskesi geçiş izni değildir. Bu değişiklik
uygulama tabanını değiştirmez; canlı füzyon ve cihaz/saha kabulü ayrı çalışmadır.
