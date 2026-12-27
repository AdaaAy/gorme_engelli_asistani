# Adım Lab 0.13.0 · Devam notu

Tarih: 27 Aralık 2026. `main` 0.13.0 sürümündedir (PR #43). Bu not ekip arkadaşının kontrolü içindir.
**Prototip bağımsız yürüyüş için doğrulanmış değildir.** Deneme, gören bir gözlemciyle ve trafiğe kapalı alanda yapılır.

## Şu an ne çalışıyor?

| Bölüm | Ne yapar | Kaynak |
|---|---|---|
| Bip ve "Dur" | Yaklaşık 1,5 m'de bip, 1 m'de "Dur" | ARCore derinliği; yakındaki insan için ek olarak YOLO26n |
| Zemin cümleleri | Taşıt yolu, kaldırım | PP Vistas 50 + SANPO 9 + dikey 10 |
| Nesne adları | "Sol önünde sandalye" | YOLO26n COCO 320; uzaklık ARCore'dan |
| Hedefe git | Sesli dönüş tarifi | GPS ve internet |
| Açılış sorusu | "Yürüyüş başlasın mı?", "evet" başlatır | Android konuşma tanıma |

Kullanıcı ana ekrandaki **Yürü** modunu kullanır. **Kameralı yürüyüş** (Ayarlar) sunum içindir. Model seçimi ve
karşılaştırma **Geliştirici araçları** altındadır.

## Kurulum

- Model dosyaları depoda yoktur, `app/src/main/assets/models` içine konur. Beklenen adlar ve özetler `app/build.gradle.kts`
  içindeki `checkModels` görevindedir.
- Güncel `main` için [PIDNet 57 + 5 paketinden](https://github.com/AdaaAy/gorme_engelli_asistani/releases/download/pidnet-vistas57-v1/pidnet-vistas57-sanpo05.zip)
  `PID.onnx` dosyasını `pidnet-vistas57-sanpo05.onnx` adıyla bu klasöre koyun.
  [Referans maskelerini de güncelleyin](MIMARI.md#sanpo-modelleri).
- `yolo26n-320.onnx` artık zorunludur: eksikse derleme durur. Önceden nesne adları ve insan bipi sessizce kapalı kalıyordu.
- Tablettekinin üstüne kurmak için APK aynı debug anahtarıyla imzalanmalıdır. Uygulama kaldırılırsa kayıtlar silinir.

## Tablette denenenler

- Yürüyen kişiye bip 1,65 m'de, "Dur" 1,20 m'de geldi (tek deneme, boydan tahmin).
- Sandalyeye yaklaşınca "Dur" yaklaşık 1,1–1,5 m'de geldi; uzaklaşınca bip seyrekleşip sustu.
- "Evet" ile başlatma ve ses seçimi (Can, kısa deneme). `65dfaf1` düzeltmesi tablette denenmedi.

## Bilinen açıklar

1. **Yanlış bip:** Zemin henüz tanınmamışken ya da parlak fayansta yerdeki düzlük engel sanılabilir. İki çözüm denendi,
   gerçek engeli zayıflattığı için alınmadı ([ADR 0023](adr/0023-yuruyen-insan-ve-kamerali-yuruyus.md)).
2. **Kaçan alçak engel (en önemlisi):** Zemin tanınmamışken 30–90 cm öndeki alçak yatak, sehpa veya puf bip vermeyebilir.
   Yalnız yapay sahnede görüldü, tablette denenmedi.
3. **Yanlış "Dur":** Bir kayıtta görüntünün alt kenarında kamerayla taşınan bir yüzey "Dur" dedirtti. Nedeni kanıtlanmadı.
4. Baş hizası, direk ve merdiven için güvenilir uyarı yoktur.
5. Gündüz gerçek yol denemesi, TalkBack ile açılış sorusu, 15–30 dakikalık ısınma ve görme engelli kullanıcı denemesi yapılmadı.
6. Türkçe çevrimdışı konuşma paketi yoksa "evet" cevabı tanınmak için Google'a gidebilir.

## PR #41 kararı

Yürüyüşte model seçimi `main`'e alınmadı. Yürü hep PP Vistas ile çalışır; kullanıcının model seçmesi gerekmez ve ekibin
karelerinde PP yola en az "kaldırım" diyen modeldir. Modeller, Geliştirici araçları'ndaki aynı kayıtla karşılaştırmada
daha adil ölçülür. PR'dan yalnız `yolo26n-320.onnx` zorunluluğu alındı. Deney dalı kendi uygulamasında sürebilir;
aynı karelerde PP'den iyi çıkan bir model olursa `main`'deki model değiştirilir.

## Görkem için kontrol listesi

- [ ] `main`'i çek, modelleri koy, `:core:test`, `:app:testDebugUnitTest` ve `assembleDebug` çalışıyor mu?
- [ ] ARCore'suz telefonda açılıyor mu, ana ekran uyarı verilemeyeceğini söylüyor mu?
- [ ] Yukarıdaki açıklardan sunumda sınırlılık olarak anlatılacakları seç.
