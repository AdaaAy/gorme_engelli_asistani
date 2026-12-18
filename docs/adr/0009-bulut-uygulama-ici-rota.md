# ADR 0009 — Bulut prototipinde uygulama içi harita ve rota
## Karar
Çevre Asistanı'nın bağımsız Android prototipindeki Google Haritalar uygulamasına yönlendirme, Maps SDK for Android ve Routes API ile değiştirilir. Rota önizlemesi ve etkin yolculuk haritası aynı uygulama içindedir. Harita, yeşil renk paletine göre yerel JSON stili ve çizilmiş gerçek rota ile gösterilir.

JourneyService GPS ölçümlerini JourneyHeading üzerinden alır ve rota ilerlemesini takip eder. İki farklı güncel, yeterince doğru konum ve sıralı adım geçişi gerekir. Güzergâh dışında yön tarifi askıya alınır. Yeniden hesaplama kullanıcı eylemiyle yapılır. Kamera ve bulut analizinin yaşam döngüsü rota isteğinden bağımsızdır. Navigasyon anonsları mevcut JourneyAudio ses kuyruğunu kullanır; kritik kamera uyarıları önceliklidir. Rota ve kesin konum diske yazılmaz.

## Sınırlar
Google Cloud Maps SDK ve Routes API ayrı, kısıtlı anahtarlara ve etkin faturalandırmaya ihtiyaç duyar. Doğrudan mobil REST erişiminde Android paket/SHA-1 başlıkları kullanılır; geliştirici anahtar kısıtlarının gerçekten uygulandığını doğrulamalıdır. Üretim için Routes API isteğinin güvenli sunucu üzerinden iletilmesi değerlendirilmelidir.

Yaya ve toplu taşıma güzergâhları Routes API'den gelir. GPS ile adım takibi ve Türkçe anons deneysel olup fiziksel cihazda doğrulanmalıdır. GPS yakınlığı güvenli geçiş, otobüse binme veya inme doğrulaması sağlamaz. Kamera uyarılarının P95 gecikmesi ve false-safe rate için saha ölçümü beklenmektedir.
