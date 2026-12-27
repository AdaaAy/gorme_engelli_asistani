# Adım Lab 4 · 0.9.21-local4

Önceki 0.9.20-local4 ve yeni debug APK aynı uygulama kimliğine ve imza sertifikasına sahip. Sürüm kodu 30’dan 31’e çıktı. APK boyutu 359.454.958 bayttan 280.219.063 bayta indi. SwiftNet’in iki grafiği çıkarıldı. Diğer dokuz ONNX dosyasının SHA-256 değerleri aynı.

| Model | Parametre | Ana ONNX (bayt) |
|---|---:|---:|
| SwiftNet-R18 SANPO 10, eski APK | 14.891.976 | 59.829.802 |
| EfficientViT-B1 Cityscapes | 4.803.443 | 19.369.730 |
| PP Vistas 50 + SANPO 9 + karma 10 | 1.455.804 | 6.068.330 |
| YOLO26n-sem Vistas 62 + SANPO 7 + karma 10 | 1.557.096 | 6.262.692 |
| PIDNet-S SANPO 5 | 7.624.296 | 30.549.188 |

Parametreler PyTorch çıkarım ağında sayıldı. Boyutlar tek parça 512 × 288 grafiğe aittir. Küçük giriş ve bölünmüş grafikler ayrı dosyalardır.

## Yerel doğrulama

- 136 çekirdek, 48 uygulama ve 25 Python rapor testi geçti. Debug APK ve Android test APK’sı derlendi.
- Dört modelin yatay ve dikey referans maskeleri masaüstünde Android uygulama koduyla karşılaştırıldı. EfficientViT-B1 yatayda %100, dikeyde %99,998 uyuştu. Diğer altı eşleşme %100. Bu oranlar dönüşüm tutarlılığını ölçer. Yol ve kaldırım doğruluğu için bağımsız etiketli örnekler gerekir.
- Windows üzerinde ONNX Runtime 1.22 CPU, dört iş parçacığı ve tek sabit yatay kareyle iki grafiği dönüşümlü çalıştırdık. Dört ısınma sonrası 20 ölçümde ortanca süre SwiftNet için 145,2 ms, EfficientViT-B1 için 136,2 ms oldu. Bilgisayarda eğitim ve derleme yükü vardı. Bu kısa ölçümle telefon hızı veya üstünlük çıkarılamaz.
- Cihaz bağlı değildi. Android hızlandırması, gerçek kamera gecikmesi, uyarıların P95 süresi, yanlış güven oranı ve saha doğruluğu henüz ölçülmedi. Prototip yalnızca gözetimli deneme içindir.
