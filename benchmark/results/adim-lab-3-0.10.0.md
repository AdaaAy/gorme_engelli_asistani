# Adım Lab 3 · 0.10.0-local3

27 Aralık 2026. 0.9.21-local4 üzerine aynı sertifikayla ve aynı paket kimliğiyle kuruldu. Sürüm kodu 31’den 34’e yükseldi. İlk kurulum zamanı değişmedi. APK 249.854.028 bayt. İki EfficientViT grafiği kaldırıldı, bağımsız insan ve araç demosu eklendi. Ortak dokuz ONNX dosyasının SHA-256 özeti önceki APK ile aynı.

- 143 çekirdek, 59 uygulama ve 25 Python rapor testi geçti.
- 2311DRK48G cihazında iki Android testi geçti. CPU ile üç zemin modelinde bir yatay ve bir dikey referans karesi işlendi. Altı maskede de bilgisayarla piksel eşleşmesi %100 oldu. Bu sonuç etiket doğruluğunu ölçmez.
- Cihazda her iki derinlik modeli ve üç zemin modelinin NNAPI + CPU yolu test girdisinde çıktı üretti. Demo modeli masaüstünde iki örnekte çalıştırıldı.
- GPS rotası, gerçek kamera, sesli uyarı gecikmesi, yanlış güven oranı ve görme engelli kullanıcı deneyimi sahada doğrulanmadı. Uygulama gözetimli deneme içindir.
