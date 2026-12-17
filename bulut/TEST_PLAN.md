# Çevre Asistanı 0.11.0 deneme rehberi

## 1. Evde aynı sahneyi iki modelle deneyin

1. Güncelleme olarak kurun. **Ayarlar → Geliştirici seçenekleri → Çevreyi yorumlayan model → Gemini 3.5 Flash-Lite**, **Ayarlar → Geliştirici seçenekleri → Analiz aralığı → En hızlı** seçin. İnternet bağlantısı ve Türkçe cihaz sesi gerekiyor.
2. **Ayarlar → Geliştirici seçenekleri → Videoyla dene → Örneği oynat** yolunu izleyin. Hedef yazmanız gerekmez. 24 saniye boyunca ekranı açık tutun. Video sesi kapalıdır. Seçilen modelin yorumlarını uygulama seslendirir.
3. Minder 4. saniyede, terlikler 11. saniyede belirir. **Ayarlar → Geliştirici seçenekleri → Deneme kayıtları** içindeki en yeni oturumu açın. Sistem bu sözcüklerin geçtiği cümlelerin başlama zamanını ve tamamlanma durumunu gösterir. Farklı bir kelime kullanılması veya hatalı bir cümlede sözcüğün geçmesi sonucu etkiler.
4. Aynı videoyu **Robotics ER 2 Live** ile tekrar oynatın. Vaktiniz varsa her modelle üçer kez deneyin. **Deneme kayıtları → Modelleri karşılaştır** ekranında güncel yanıt sayısını ve ses başlangıç sürelerini birlikte okuyun. İstekleri zaman aşımına uğrayan bir model yalnızca hızlı cevaplarının ortancasıyla iyi görünebilir.

## 2. Kısa yürüyüş

İlk denemeyi görüşünüz açıkken, yanınızda bir gözlemciyle ve trafikten uzak, tanıdık bir alanda yapın. Geçişi denemek için bir engelin üzerine yürümeyin. Gözlemci yandan görünen bir nesne, daralan geçiş ve sabit sahne gibi durumları not edebilir.

1. Arka kamera kapalı kalmayacak şekilde telefonu sabitleyin. Hedefi yazın veya söyleyin. **Yürüyerek → Yolculuğu başlat** seçin. Haritalar gerekirse rotayı onaylamanızı ister. Ses paketi eksikse Türkçe ses ayarlarını kontrol edin.
2. Haritalar sesli navigasyonu üstlenir. Çevre Asistanı görünür geçişteki doğrudan engeli önce, ilgili sınırları ardından söylemeye çalışır. Yürüyüş sırasında birebir rota çizgisi, kesin uzaklık, geçiş garantisi veya sabit aralıkla yorum beklemeyin.
3. Bildirimde **İşaretle** ile önemli anları kaydedin. Özellikle kaçırılan nesne, yanlış yön, gecikme, ses kesilmesi ve gereksiz tekrarları işaretleyin. Güvenli bir yerde durup kamerayı birkaç saniye kapatın ve tekrar açın. Eski yorumun dönmemesini kontrol edin.
4. **Duraklat** ile kamera analizine ara verin, ardından sürdürün. Yolculuk sonunda **Bitir** seçin. Haritalar ayrı çalıştığından kendi navigasyonunu da kapatın.

### Haritalar ve ses odağı

- Sabit konumda, TalkBack açıkken ve %200 yazıyla yürüyüş rotası açın. Bildirimden dönüp **Harita** düğmesini seçin. Hedefin tekrar gönderilmediğini ve navigasyonun korunduğunu kontrol edin. Toplu taşıma rotasıyla tekrarlayın.
- Haritalar sesli yönlendirirken ve çevre betimlemesi sürerken iki sırayı da deneyin. Çakışma, kaçan uyarı ve bekleme sürelerini not edin. Odak kaybında `AUDIO_FOCUS_LOST`, beklemede `FOCUS_TRANSIENT_LOSS` kayıtlarını inceleyin. Eski uyarının yeniden başlamadığını kontrol edin.
- Haritalar konuşurken duraklatın ve bitirin. Ses odağı geri geldiğinde eski betimlemenin başlamadığını doğrulayın. Serbest yürüyüşte Haritalar açılmamalı.

### Yürüyüşte hata ve toparlanma

- Sabit bir deneme sahnesinde ses beklerken bağlantıyı kesin. Kadrajı değiştirip bağlantıyı geri getirin. Kesinti öncesindeki nesne okunmamalı. Yeni yorum gelmeden analiz etkin görünmemeli.
- Kota için gerçek kotayı tüketmeden 429 test yanıtı kullanın. İlk yeniden deneme 60 saniye sonra olmalı. Aynı hata her denemede yeniden seslendirilmemeli.
- Kamera akışını kesip aynı sahneyle devam ettirin. Görüntü kaybı uyarısı bağlantı mesajından önce gelmeli. Kesinti 20 saniyeyi aşarsa yolculuk kapanmalı. Karanlık görüntüyü ayrıca deneyin.
- TalkBack ile hata metinlerini, %200 yazıda mesajları ve duraklatma/bitirme eylemlerini kontrol edin.

### İsteğe bağlı iki ayar

- **Haritalar adımları** açılırsa Android bildirim erişimi gerekir. Desteklenen bir yönlendirme bildiriminden genel adım çıkarılabilirse modele iletilir. Bu özelliği önce kapalı, sonra açık deneyerek kayıt içindeki rota olaylarını karşılaştırabilirsiniz.
- **İşaretlere görüntü ekle** kapalı başlar. Açıkken yalnızca işaret anında güncel kare çifti ve varsa son 7 saniyedeki model girdisi kaydedilir. Özel bilgi içermeyen bir alanda kullanın. 12 görüntülü işaretten sonra metin işaretleri sürer.

## 3. Sonuçları okuyun

| Gözlem | Kayıtta bakılacak alan |
| --- | --- |
| Hiç ses gelmedi | İstek, güncel yanıt, geciken veya değişen görüntü, ses motoru ve odak olayları |
| Engel bildirimi yarıda kaldı | Ses başladı, ses sonucu ve kesinti nedeni |
| Aynı engel tekrar söylendi | İlk sesin tamamlanması, konum, sayı ve geçişi kaplama değişimi |
| Bir engel kayıtta bile yok | İşaret anındaki sahne, varsa model girdisi, gözlemci notu |
| Sadece Haritalar konuştu | Çevre seslerini sistem ve rota bildirimlerinden ayrı kontrol edin |

**Deneme kayıtları → Oturum → İşaretleri ve örnek olayları incele** bölümünden olayı seçin. “Kaçırdı”, “Yanlış”, “Kesildi” gibi bir etiket ve kısa bir not ekleyin. **JSON olarak kaydet** teknik inceleme için yeterlidir. Görüntülü işaret varsa **Görüntülerle birlikte ZIP kaydet** seçildiğinde `report.json`, işaret anı için `mark-N.jpg` ve varsa son model girdisi için `input-N.jpg` bulunur. N, olay sıra numarasıdır.

Kareden ses başlangıcına ölçümü, modele verilen son görüntünün zamanından başlar. Engel daha önce ortaya çıkmış olabilir. Ses motorunun tamamlanma kaydı kişinin duyduğunu veya modelin doğru yorum yaptığını kanıtlamaz. Zaman aşımını ve sessiz geçen denemeleri de rapora katın.

## Eski sürümlerin deneyleri

### 0.4 kullanım denemesi

1. Geliştirici önce sabit konumda ve elde sabit telefonla 30 sn yerel ölçüm alır. Aynı yerde telefonu yavaşça çevirerek tekrarlar. İki özeti ayrı kaydedin. Değişen, benzer ve eksik pencereleri birlikte raporlayın.
2. Sabit, insansız sahnelerde üç otomatik kare alın. Bir denemede kadraj sabit kalsın, diğerinde yanıt beklenirken kutu çıkarılsın. Önceden beklenen bulguları yazın. Sessiz kalan kareleri de değerlendirin.
3. Katılımcının onayıyla oturarak kısa oturumlar yapın. Gerekirse araştırmacı katılımcının söylediği seçenekleri kaydetsin. Denemeyi değerlendir ile kare başına birden çok etiket seçin. Yeni kişi veya senaryo öncesi ölçümü kaydedip değerlendirmeleri temizleyin.
4. Ses motorunun tamamlanma oranını başlayan bildirimler içinde, geç veya değişmiş kadraj oranını bütün geçerli otomatik yanıtlar içinde hesaplayın. Kullanıcı görüşlerini ve gözlemcinin kaçırılan nesne sayımını ayrı raporlayın. Hatalı API istekleri değerlendirme ekranına girmez, ayrıca sayılmalıdır.
5. Katılımcılı hareket çalışması öncesi kurumun etik ve güvenlik sürecini tamamlayın. Önce ekiple kapalı, engelsiz alanda refakatli, sessiz yerel ölçüm yapın. Bulut/Robotics'i hareket kararlarına dahil etmeyin. Hareket desteği ve durdurma yetkisi katılımcıda kalır.

# Birlikte yapılacak kontroller

1. İzin reddi, izin verme, yerel önizleme ve Türkçe ses. TalkBack ve büyük yazıyla başlat/durdur erişilebilir olmalı.
2. Tek kutu ile gerçek JSON, Türkçe bildirim ve geliştirici paneli. Telefon dönünce eski kutu canlı sahneye taşınmamalı. Otomatikte 8, hızlı tek karede 20, diğer manuel modlarda 45 saniyeden sonra tekrar engellenmeli.
3. Otomatik analizde aynı nesne, nesneyi kaldırma ve yeni engel. Durdur, arka plan ve bağlantı kesintisi sonrasında yeni istek veya geç yanıt sesi olmamalı.
4. Geçersiz anahtar, 429 ve bozuk JSON sonrası anlaşılır hata ve durma. 429 için kotayı tüketmeden test yanıtı kullanın. Varsayılan 12 istek, 120 saniye, günlük 40, dakikada 5 ve değiştirilmiş cihaz sınırlarını kontrol edin.
5. Robotics seçildiğinde ek onay olmadan bulutun etkinleşmediğini doğrulayın. Üç model için sabit kadrajda aynı 15 sahneyi değerlendirin. 45 denemeyi günlük 40 sınırını ve Google kotasını gözeterek farklı günlere yayın. Kutu, sandalye, direk, duba, basamak, kapı, kaldırım, düzensiz yüzey, sarkan nesne, bisiklet, tanımsız nesne, düşük ışık, bulanıklık, kalabalık nesne grubu ve boş sahne. İnsan veya kişisel veri kullanmayın.

Her sahnede beklenen nesne, ilişki, bölge ve kutuyu önceden etiketleyin. Bulunan, kaçırılan ve yanlış bildirilen engelleri ayrı sayın. Eşleşenlerde konum doğruluğu ve kutu kesişim/birleşim oranını hesaplayın. Her model için kareden yanıta ve ses başlangıcına süreleri, eksik sesleri, hata ve iptalleri kaydedin. Karşılaştırma özelliğinde JPEG özetinin eşitliğini, model sürümünü, promptu ve düşünme seviyesini kaydedin. Önce üç REST modelini LOW ile karşılaştırın. Live ölçümlerinde ilk bağlantıyı ve sonraki turları ayırın. Live dahil edilirse 15 sahne için toplam 60 gönderim gerekir.
