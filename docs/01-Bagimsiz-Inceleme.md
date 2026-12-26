# Adım Lab · 1/3 · Bağımsız mühendislik incelemesi

**Claude, yalnızca bu aşamayı yürüt.** Depoyu incele, mevcut testleri çalıştır ve kendi bulgularını oluştur. Bu aşamada kaynak kodunu, testleri, belgeleri ve ayarları değiştirme. Raporu sohbet içinde teslim et. Sonraki aşamaların görev metinlerini veya önceki bağımsız inceleme paketini açma.

## Hedef

Görme engelli bir yayanın hedefe giderken karşılaştığı tehlikeler konusunda uygulamadan hangi koşullarda doğru ve zamanında bilgi alabildiğini belirle. Kullanıcı telefonu farklı açılarda tutabilir, durabilir, dönebilir, farklı hızlarda yürüyebilir ve başka yardımcı araçlar kullanabilir. Yüzeyin tanınması, fiziksel geçilebilirlik ve kullanıcının uyarıyı anlaması için ayrı kanıtlar ara.

Ekipte bir kişi Android uygulamasına, bir kişi model ve saha ölçümlerine odaklanıyor. Dört-beş günlük bir teslim süresini esas al. Bu süreyi güncel ekip bilgisi varsa düzelt.

## 1. Doğru sürümü belirle

[Proje deposunda](https://github.com/AdaaAy/gorme_engelli_asistani) önce çalışma ağacını, yerel değişiklikleri, ana dalı, güncel uygulama dallarını ve aralarındaki farkları incele. Son değişikliğin tarihine bakarak otomatik seçim yapma. Uygulama sürümünü derleme tanımından doğrula.

Hazırlık sırasında `main` dalı `4ff35b0` ile 0.9.5, `claude/project-thread-1m9jzf` dalı `779b714` ile 0.9.13 sürümündeydi. Bunlar başlangıç ipuçlarıdır. Güncel karşılıklarını kontrol et. Aktif yürüyüş prototipini içeren sürümü temel al. Kaynaklar farklıysa hangi kapsam kararının hangi koda uygulandığını belirt.

- Güncel `AGENTS.md`, `CLAUDE.md`, ilgili ADR'ler, sürüm notları, deney kayıtları ve testleri oku. ADR 0012 ve 0013'ün geçerliliğini kontrol et.
- Adım Lab kökündeki `app/` ve `core/` ile ayrı `android/` projesini ayır. Model eğitim dalını uygulama sürümü sanma.
- Kullanıcının açık dalını değiştirme. Gerekirse belirli bir commit'i geçici dizine çıkar. Yerel ve yayımlanmamış işleri koru. Push, PR, birleştirme, eğitim ve cihaz kurulumu yapma.
- Git erişimin sınırlıysa erişebildiğin sürümü ve bunun sonuca etkisini açıkça bildir. Ulaşamadığın dalın içeriğini varsayma.

## 2. Kullanıcının yaptığı işlemden başlayarak kodu izle

Uygulamadaki gerçek giriş noktalarından hareket et. Hedef seçimi, oturum başlatma, yürüyüş, yön değişimi, duraklama, yeniden başlatma ve hedefe ulaşma akışlarını takip et. Kamera, ARCore, segmentasyon, GPS ve geri bildirimin hangi modlarda etkin olduğunu göster. Deney ekranı, gözlemci ekranı ve kullanıcıya ulaşan bilgi için ayrı satırlar kullan.

Her kritik karar için verinin kaynağını, zamanını, kullanan fonksiyonu, güvenilirliğini, eksik olduğundaki davranışı ve sonuçta kullanıcıya ne ulaştığını yaz. En az bir somut olayı kaynaktan kullanıcıya kadar dosya ve fonksiyon referanslarıyla izle.

| İnceleme alanı | Yanıt beklenen soru |
|---|---|
| Algılama | Sistemin gerçek dünyayı görme sınırları hangi koşullarda değişiyor? Hataları fark etmek için hangi bağımsız kanıtlar var? |
| Geometri | Kamera pozu, ölçek, vücut genişliği, zemin eğimi ve görüş alanı hesapları gerçek tutuşla uyumlu mu? |
| Model | Hangi çıktı hangi kararı değiştiriyor? Eğitim, doğrulama ve cihaz görüntüleri ne kadar karşılaştırılabilir? |
| Hareket | Kullanıcı ve çevre aynı anda hareket ettiğinde kararların dayandığı varsayımlar geçerli kalıyor mu? |
| Navigasyon | Konum belirsizliği, kullanıcı yönü, harita ve yerel çevre arasında çelişki olduğunda ne oluyor? |
| Android | İş parçacıkları, kuyruklar, kaynak kullanımı, ekran dönüşü, izinler, yaşam döngüsü ve ısınma kararı nasıl etkiliyor? |
| Erişilebilirlik | Ekrana bakmadan başlatma, anlama ve durdurma mümkün mü? TalkBack, Türkçe ses, titreşim ve kulaklık davranışı nasıl? |
| Deney kalitesi | Gerçek cihaz, sentetik test ve tekrar oynatma hangi iddiaları destekliyor? Hangi veriler eksik? |

## 3. Sistemi yanlışlayabilecek senaryolar ara

Önce kendi risk sıralamanı oluştur. En ağır sonuç doğurabilecek en az üç hata zinciri için başlangıç koşulu, tetikleyici, gözlenebilir sonuç ve hipotezi çürütecek deneyi yaz. Normal kullanımda başarılı olan bir senaryoyu da kontrol örneği olarak seç.

İncelemeye ince ve alçak engelleri, baş hizasını, saydam yüzeyleri, yükseklik değişimlerini, hareketli insanları, farklı ışık ve tutuş koşullarını dahil et. Kullanıcının sessizliği veya bir mesajı nasıl yorumlayacağını kullanıcı araştırması olmadan kesinleştirme.

Mevcut ilgili testleri izole bir kopyada çalıştır. Gerçek veri olmadan işlem yapmadan dönen testleri ayır. Eski cihaz ölçümlerini yeni çalıştırma gibi sunma. Araştırma gerekiyorsa belirsiz teknik iddiayı resmi API belgeleri, özgün çalışma veya kaynak koduyla kontrol et. Başka bir projedeki ölçümün bu cihaza aktarılabilirliğini tartış.

## 4. İlk teslim

Raporu kısa tut. Kritik bulgulara ayrıntı ayır. Aşağıdaki tabloya her bulgu için değişmeyecek bir kimlik ver.

| Kimlik | Kullanıcıya etkisi | Dosya, fonksiyon ve satır | Kanıt türü | Alternatif açıklama | Ayırt edici deney | Öncelik |
|---|---|---|---|---|---|---|

Kanıt türleri gözlem, tekrarlanmış hata, risk, tasarım tercihi ve açık sorudur. Öncelikleri P0 olası ciddi zarar veya kritik işlev kaybı, P1 temel işlev, P2 performans ve bakım, P3 araştırma olarak kullan. Etki ile kanıtın gücünü ayrı değerlendir.

**Raporun sonuna “Aşama 1 devir özeti” ekle.** İncelenen depo, dal ve tam commit kimliğini, kapsamı, çalışan test komutlarını, sonuçları, sınanamayan alanları, sıralanmış bulgu kimliklerini ve önerilen deneyleri burada topla. Kanıt referanslarıyla birlikte ikinci aşamaya aktarılabilir olsun. Bu ilk değerlendirmeyi sonradan geriye dönük değiştirme.

Bu noktada dur. Sonraki görev, ekip ikinci dosyayı verdiğinde başlayacak.
