# Model kararı • 3 Aralık 2026

Resmî belgelerdeki özellikler aşağıdadır. Bunlar bizim doğruluk veya hız ölçümlerimiz değildir. Dört model için de standart ücretsiz katman listeleniyor. Türkiye desteklenen bölgeler arasındadır. Proje erişimi, dakika başına istek ve token sınırı, günlük kota AI Studio'dan ayrıca kontrol edilmelidir. Google'ın günlük sayacı Pasifik saatine, yerel sayaç telefon tarihine bağlıdır.

| Model kimliği | Karar | Ücretli standart giriş / çıkış, USD / milyon token |
|---|---|---:|
| gemini-3.5-flash-lite | Kararlı. Varsayılan, minimal düşünme | 0,30 / 2,50 |
| gemini-3.8-flash | Kararlı. Elle seçilebilir, low düşünme | 0,75 / 3,75 |
| gemini-robotics-er-2-preview | Önizleme. Kontrollü deney, low düşünme | 1,00 / 5,00 |
| gemini-robotics-er-2-streaming-preview | Önizleme. Deneysel WSS, sağlayıcı varsayılanı | 1,00 / 5,00 |

Ücretler 3 Aralık 2026 içindir. Google 1 Ocak 2027 için Flash 3.8 ve iki ER 2 fiyatının iki katına çıkacağını listeliyor. Dört kimlik için de inceleme tarihinde kapanış tarihi açıklanmamış. Ücretli hizmet açılmadı.

## Neden Flash-Lite?

Görüntü ve video girdisi, yapılandırılmış çıktı ve düşük düşünme yükü tek kare prototipine uygun. 3.5 Flash-Lite ile standart ER 2 minimal, low, medium ve high destekliyor. 3.8 Flash low, medium ve high destekliyor. Karşılaştırma aynı sahnelerde yapılmalı. Üç model için Android'den HTTPS POST kullanılıyor.

`https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent`

İstek x-goog-api-key başlığı, inlineData JPEG, responseMimeType ve responseJsonSchema içerir. Araç, arama, dosya depolama veya konuşma geçmişi yoktur. Varsayılan 1280 piksel ve 3 saniye aralığı uygulama tercihleridir. Modelin iç çözünürlüğünü veya kamera FPS değerini göstermez. Google'ın nesne kutusu sırası 0–1000 ölçeğinde [ymin,xmin,ymax,xmax], nokta sırası [y,x]. Model noktası bağımsız istenir. Kutu merkezi ayrıca hesaplanır.

## Robotics ER 2 nasıl kullanılıyor?

Standart ER 2 mekânsal ilişkiler, kutu, nokta ve yapılandırılmış çıktı için güçlü bir aday. Ancak sağlayıcı güvenlik açısından kritik işleri yasaklıyor. Tanınabilir kişilere dair özel bilgilendirme ve onay koşulları da var. Ücretsiz API'ye kişisel veri gönderilmemeli. 0.3 sürümünde iki ER 2 modeli de yalnız sabit, insansız araştırma sahneleri için ek onayla seçilebilir. Bu onay kullanıcı beyanıdır. Uygulama kadrajı veya hareketsizliği denetlemez. LOW düzeyi gecikmeyi sınırlamak için seçildi. v2 mekânsal görev modeller arasında ortaktır. Flash seçimi de hareket kararlarında kullanım izni veya güvenilirlik sağlamaz.

Firebase AI Logic, Robotics modellerini desteklemediğini belirtiyor. Streaming sürümü ayrı bir Live API WebSocket bağlantısı, en fazla 1 JPEG/sn ve metin çıktısı kullanıyor. Live yapılandırılmış çıktı desteklemiyor. Uygulama metinle JSON ister ve kare kodunu denetler. Her kareye ayrı yanıt veya gecikmesiz analiz beklenemez.

## Resmî kaynaklar

[Interactions ve generateContent](https://ai.google.dev/gemini-api/docs/interactions) · [Robotics ve kod yürütme](https://ai.google.dev/gemini-api/docs/robotics-agentic) · [Live mesajları](https://ai.google.dev/api/live) · [Google SDK bağlantısı](https://github.com/googleapis/python-genai/blob/main/google/genai/live.py) · [SDK anahtar başlığı](https://github.com/googleapis/python-genai/blob/main/google/genai/_api_client.py)

Erişim tarihi 3 Aralık 2026.

- [Modeller](https://ai.google.dev/gemini-api/docs/models), [3.5 Flash-Lite](https://ai.google.dev/gemini-api/docs/models/gemini-3.5-flash-lite), [3.8 Flash](https://ai.google.dev/gemini-api/docs/models/gemini-3.8-flash), [kullanım ömrü](https://ai.google.dev/gemini-api/docs/deprecations), [düşünme](https://ai.google.dev/gemini-api/docs/thinking)
- [ER 2 REST örneği](https://ai.google.dev/gemini-api/docs/generate-content/robotics-overview), [Robotics ve gizlilik bildirimi](https://ai.google.dev/gemini-api/docs/robotics-overview), [mekânsal görevler](https://ai.google.dev/gemini-api/docs/robotics-spatial), [streaming](https://ai.google.dev/gemini-api/docs/robotics-streaming), [Firebase kapsamı](https://firebase.google.com/docs/ai-logic/faq-and-troubleshooting)
- [REST](https://ai.google.dev/api/generate-content), [API alanları](https://generativelanguage.googleapis.com/$discovery/rest?version=v1beta), [JSON](https://ai.google.dev/gemini-api/docs/structured-output), [kutular](https://ai.google.dev/gemini-api/docs/image-understanding)
- [Koşullar](https://ai.google.dev/gemini-api/terms), [bölgeler](https://ai.google.dev/gemini-api/docs/available-regions), [anahtar](https://ai.google.dev/gemini-api/docs/api-key), [fiyatlar](https://ai.google.dev/gemini-api/docs/pricing), [kota](https://ai.google.dev/gemini-api/docs/rate-limits)
- [CameraX](https://developer.android.com/media/camera/camerax/analyze), [erişilebilirlik](https://developer.android.com/guide/topics/ui/accessibility), [TTS](https://developer.android.com/reference/android/speech/tts/TextToSpeech)
