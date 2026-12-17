# 0008 · Bulut prototipi

Buluta görüntü gönderimi ve API anahtarı gereksinimini ana uygulamadan ayrı tutmak için bulut/ bağımsız Gradle projesidir. Kendi paket kimliğiyle kurulur ve yalnız kontrollü deneylerde kullanılır.

0.10 serisinde prototip, yol tarifini Google Haritalar'a devreder. Bu seçim yürüyüş ve toplu taşıma tariflerini ayrı bir rota hizmeti kurmadan denemeyi sağlar. Kamera ve model isteği Android ön plan servisinde yürütülür. Model görünür geçiş alanını iki kare üzerinden değerlendirir. Haritalar'ın rota çizgisine erişmediği için bir nesnenin planlanan rotayı kestiğini doğrulayamaz. Bulut gecikmesi ve görüntü kesintileri, bir yorumun seslendirilip seslendirilmeyeceğini etkiler. [Uygulama akışı](../../bulut/ARCHITECTURE.md)

0.11.0 ile kullanıcı isterse etkin yolculuk sırasında Haritalar bildirimlerinden kısa süreli bir adım türü alınabilir. Uygulama bildirim metnini yerel olarak işler ve yalnızca tanınan genel adımı modele iletir. Tekrarları bastırma kararı, kesilen yorumların kaybolmaması için ses motorunun tamamlanma olayına bağlıdır. Deneme günlüğü cihazda tutulur. Görüntülü işaretleme varsayılan olarak kapalıdır.

0.12.1 sürümü AI Studio anahtarıyla çalışır. Sunucunun bildirdiği istek sınırı model bazında saklanır. Bekleme sırasında yürüyüş kamerası yeni görüntü toplamayı sürdürür. Kota izin verdiğinde en güncel uygun kare çifti gönderilir. Örnek video geçici kota beklemesinde duraklar. Bu fark nedeniyle yürüyüş ve video sonuçları ayrı karşılaştırılır. Kamera açısındaki değişim, tahmini yürüyüş eksenindeki değişimden ayrı kaydedilir.
