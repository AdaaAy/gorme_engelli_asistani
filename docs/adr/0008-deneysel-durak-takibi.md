# ADR 0008: Sıralı konum doğrulamasıyla deneysel durak takibi

- Durum: Kapsam dışı, yerine geçti: [0013](0013-eshot-kapsam-disi.md). Kod uygulandı, yolculukta doğrulanmadı
- Tarih: 2026-11-28
- Kapsam: İlk deneme 619, Seyrek → Ulukent Aktarma Merkezi 2

## Bağlam

ADR 0002, iniş takibini telefon konumu ve statik durak/güzergâh verisine
dayandırıyor. Mevcut transit modülünde veri sözleşmeleri var, takip yoktu.
Kullanıcı ilk deneme hattını ve yönünü 619 Seyrek → Ulukent olarak seçti.

## Karar

- Resmî ESHOT hat sayfasının 28 Kasım 2026 kopyasıyla 16 durak ve 204
  güzergâh noktası paketlenir. Veriler başlangıçta ağ erişimi gerektirmez.
  Kaynak ve kopya tarihi ekranda belirtilir. Otomatik güncelleme henüz yoktur.
- Kullanıcı biniş ve hedef duraklarını seçer, otobüste olduğunu kendisi teyit
  ederek takibi başlatır. İlk biniş durağı da telefon konumuyla doğrulanır.
  En yakın durağa veya sonraki duraklara otomatik sıçrama yapılmaz.
- Her durağın doğrulanması için farklı zamanlı en az iki güvenilir konum ve
  en az 2 saniye gerekir. İlk deneyde belirsizlik çemberinin tamamı 50 m
  durak yarıçapında olmalıdır; konum doğruluğu en fazla 25 m, güzergâh
  koridoru 100 m, konum yaşı en fazla 10 saniyedir. Bunlar doğrulanmış
  performans/güvenlik eşikleri değildir; saha ölçümüyle değerlendirilecektir.
- Tekrarlı/sırasız, gelecekteki, eski, düşük doğruluklu veya güzergâh dışı
  konumla ilerlenmez. Birbirine yakın duraklar ayırt edilemiyorsa takip
  askıya alınır. Konum gelmemesi saniyelik kontrolle fark edilir.
- Kaçırılmış durak ve makul olmayan konum sıçraması otomatik telafi edilmez;
  sıra yeniden kurulana kadar bildirim askıya alınır. Bu tutucu yöntem,
  durakta kısa kalan veya durmadan geçen otobüslerde bildirimi kaçırabilir.
- Hedeften önceki durak doğrulanınca hazırlık bildirimi, hedef durak
  doğrulanınca yakınlık bildirimi üretilir. Kapının güvenli olduğunu veya
  kullanıcının inebileceğini teyit etmez. Geri yönde kullanım desteklenmez.
- Telefon konumu transit katmanında Android türlerinden bağımsız örneğe
  çevrilir. Location.elapsedRealtimeNanos ile aynı saat tabanı kullanılır.
  Sağlayıcı ve kaynak seçimi AppContainer içindedir.
- Takip yalnız TÜBİTAK flavor'da, takip penceresi açık ve uygulama ön
  plandayken çalışır. Arka plan servisi ve arka plan konum izni eklenmez.
  Bitirme flavor'a konum izni veya takip girişi eklenmez.
- Takip penceresi kamera bileşenini kaldırmaz. Algılama transit'e bağımlı
  olmaz. Yolculuk konuşması NORMAL öncelikle istenir; kritik engel uyarısı
  mevcut ses hattında konuşmayı kesebilir. Takibi kapatmak ortak TTS'yi
  durdurmaz. Ses meşgulse yalnız güncel takip durumu daha sonra denenir.

## Sonuçlar ve doğrulama

Takip çekirdeği JVM üzerinde sınanabilir. Gerçek hat değişiklikleri, otobüs
içi GPS, kısa durak geçişleri, ekran kilidi/izin değişimi, duyulan ses ve
TalkBack cihazda doğrulanmalıdır. Canlı otobüs API'si veya tarife, eksik
konum yerine iniş kararı üretmez. ADR 0002'nin saha doğrulaması bekleyen
durumu değişmez.

Kaynak: [ESHOT 619 hat sayfası](https://www.eshot.gov.tr/tr/UlasimSaatleri/619/288).
Veri atfı: ESHOT Genel Müdürlüğü / İzmir Büyükşehir Belediyesi.
[Açık veri lisansı](https://acikveri.bizizmir.com/tr/license).
