# Gerçek kontroller • 0.3 • 3 Aralık 2026

- Windows, JDK 21, Android SDK 36. Gradle assembleDebug başarılı.
- testDebugUnitTest başarılı. SceneTest 9, ProtocolTest 5. Toplam 14, hata ve atlanan test yok.
- Yerel MockWebServer üzerinde HTTP başarı ve 400, 401, 403, 404, 429, 503. Yalnız test verisiyle tek WebSocket bağlantısında iki tur, hız aralığı, parçalı metin ve düşünme ayrımı kontrol edildi. Test sunucusu cihaz APK'sına dahil değildir.
- Gövde, desteklenen düzeyler, aynı test baytları, JSON şeması, koordinatlar, gecikme eşikleri, bildirim değişimleri ve dakika bütçesi sınandı. Yanlış tur kodu, kesinti, içerik engeli ve eksik yanıtlar için olumsuz testler var.
- lintDebug tamamlandı. Yerel SDK yolu düzeltildi. Son sonuç 0 hata ve 11 araç/bağımlılık güncelleme uyarısı. Derleyicinin ayrıca Gradle 9 uyumluluğu hakkında uyarısı var.
- apksigner ile v2 imzası doğrulandı. aapt paket kimliği tr.cevre.asistan, sürüm 0.3 (3), alt sınır API 26, hedef 36 ve arm64-v8a desteğini gösterdi.
- POCO X6 Pro üzerinde kurulum ve açılış doğrulandı. Kamera ve galeri dönüşümleri, gerçek API/WSS, kullanıcı kotası, ses, TalkBack, hız, doğruluk ve karşılaştırma cihazda doğrulanmadı. Yerel testlerde gerçek resim veya Google anahtarı kullanılmadı.

0.3 APK · 5.402.314 bayt · SHA-256

`64C2DED30BFB2C6F39F2BE2BA9532D2CC0D0B0B66FDD17DE6888CE0D11858014`

0.2 APK ayrı tutuldu. 0.3 yüklüyken Android daha eski sürümü doğrudan yüklemeyi reddedebilir.
