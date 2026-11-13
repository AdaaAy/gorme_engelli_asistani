# Ek-3. Ölçüm protokolü

Aynı test seti, aynı metrik tanımları ve aynı sonuç şemasıyla hem mobil uygulama hem masaüstü tarafında ölçüm yapılır. Böylece "masaüstünde iyiydi, telefonda kötü" farkı görünür olur.

## Ortak test seti kategorileri

| Kategori | Örnek | Ölçülen |
|---|---|---|
| Kaldırım engelleri | direk, bank, park etmiş araç, scooter | geri çağırma, kaçırılan engel, mesafe hatası |
| Yaya trafiği | karşıdan gelen insanlar | geri çağırma, zamansal tutarlılık |
| Zor koşullar | gece, yağmur, ters ışık, cam yüzey | engel varken "temiz" denmesi oranı |
| Mesafe referansı | şerit metreyle 0,5 / 1 / 2 / 3 / 5 m işaretli engeller | mesafe hatası |
| Hat levhası | otobüs önü ve yan levha, farklı mesafe ve açı | hat numarası tam eşleşme |
| Durak takibi | gerçek hat yolculuğu konum kaydı | durak hatası |
| Durağa yaya rotası | bilinen manevra noktalı rotalar, telefon konum kaydı | manevra komutu sapması |

Her sahne için cihaz, çözünürlük, ışık koşulu, kamera yüksekliği, konum ve tarih kaydedilir. Yüz ve plaka bulanıklaştırılır, veri seti paylaşılmaz.

## Metrik tanımları

| Metrik | Tanım |
|---|---|
| Geri çağırma | Etiketli engellerden en az bir karede doğru tespit edilenlerin oranı (kesişim/birleşim oranı ≥ 0,5) |
| Kaçırılan engel | Uyarı mesafesine girdiği hâlde hiç uyarı üretilmeyen engel sayısı |
| Yanlış güvenli oranı | Gerçekte yakın engel varken sistemin "temiz" dediği karelerin oranı. En kritik metrik |
| Mesafe hatası | Uyarı verilen engellerde mutlak fark (tahmin − gerçek) ortalaması, mesafe aralığına göre ayrı raporlanır |
| P95 gecikme | Kare alımından ses çıkışının başlamasına kadar sürenin 95. yüzdeliği (en yakın sıra yöntemi). Ortalama raporlanmaz |
| Kare hızı ve pil | Sürekli çalışmada ortalama kare hızı ve 30 dakikadaki pil yüzdesi düşüşü |
| Hat numarası doğruluğu | Hat numarasının tam eşleşme oranı, ilk okunduğu mesafeyle birlikte |
| Durak hatası | İniş bildiriminin gerçek durağa göre erken ya da geç kalan durak sayısı |
| Manevra komutu doğruluğu | Komutun, gerçek manevra noktasının ±15 m çevresinde verilme oranı |

## Cihaz üzerinde gecikme kaydı

Uygulama ölçüm modunda her işlem aşaması için bir satır (JSON satırları biçimi) yazar, aşama adları yazılımdakilerle birebir aynıdır. P95 her iki tarafta da aynı yöntemle (en yakın sıra) hesaplanır. Sonuçlar ortak şablonlarda (tespit, derinlik, gecikme ve hat numarası okuma) toplanır.

## İstatistik

Oran metrikleri için Wilson aralığı, sürekli metrikler için bootstrap, eşleşik ikili karşılaştırma için McNemar, eşleşik sürekli karşılaştırma için Wilcoxon. Her metrik için yaklaşık 70 bağımsız örnek (p = 0,90, yarı genişlik 0,07). Başarı ölçütü nokta tahmininin eşiği sağlamasıdır, aralık belirsizliği göstermek için raporlanır.
