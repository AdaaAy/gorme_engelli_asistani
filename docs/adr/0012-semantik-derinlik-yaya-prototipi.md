# 0012 — Segmentasyon ve derinlik ile yaya destek prototipi

Tarih: 24 Aralık 2026. Durum: prototip kararı kabul edildi; fiziksel doğrulama sürüyor.

## Bağlam ve kapsam

Danışman geri bildirimiyle ayrı nesne modeli kullanımı durduruldu.
Yeni uygulama veya eğitim başlatılmayacak. Mevcut Adım Lab (`app/`, `core/`)
bu aşamanın prototip tabanıdır; ana `android/` uygulaması ve önceki deneyler
korunur. ADR 0011'deki nesne + semantik entegrasyon önceliğinin yerini bu karar
alır. V3 bağımsız çalışması silinmez, canlı prototipe bağlanmaz. Ana ürünün
toplu taşıma kapsamı değişmez; bu çalışma mevcut araştırma prototipidir.

## Tek canlı model seçimi

Prototip varsayılanı **YOLO26n-sem SANPO 7. tur**. Bu bir semantik modeldir;
kutu/nesne dedektörü değildir. PP-MobileSeg-Tiny 3. tur ve diğer araştırma
adayları karşılaştırma araçlarında korunur. Normal saha ve GPS kurulumunda
model seçimi kaldırılır; tek model kullanılır.

Gerekçe: [mevcut SANPO raporunda](../results/sanpo/dort_model.md), aynı
1.870 doğrulama / 419 stres karesinde raporlanan değerler:

| Aday | Doğrulama mIoU | Yol→kaldırım | Stres mIoU | Streste yol→kaldırım |
|---|---:|---:|---:|---:|
| YOLO 7 | %53,27 | %5,95 | %25,48 | %10,38 |
| PP 3 | %49,73 | %10,59 | %25,45 | %9,44 |

YOLO doğrulamada önde, stres yol hatasında PP daha iyi. Önceki aynı 70 karelik
tablet replay'inde toplam P95 YOLO 78,02 ms, PP 82,78 ms idi. Bu veriler
YOLO'yu tek prototip adayı yapmak için kullanıldı; güvenli bağımsız yürüyüş
veya saha başarısı onayı değildir. CSV kaynakları bu aşamada yeniden
hesaplanmadı. Stres dağılımı dengesizdir; iki adayın stres mIoU'su düşüktür.

## SANPO sınıfları ve engel sınırı

Sekiz etiket: diğer, taşıt yolu, kaldırım, bordür, yaya geçidi, kaplamalı patika,
arazi, merdiven. Yüzey/kenar tehlikelerini incelemek için uygundur; insan,
araç, direk, ağaç, baş hizası engeli ve çukur için ayrı sınıf sağlamaz.
Bu nesnelerin adlandırılması veya semantik maskeden eksiksiz bulunması
iddia edilmez. Geometrik engel/düşüş kanıtı mevcut derinlik, zemin, yerel harita
ve zamansal izleyiciden gelir. Cam, ince direk, örtülmüş zemin ve eksik derinlik
hâlâ kaçırma riskidir. Komşuluk filtresinin ince engellere etkisi etiketli
fiziksel deneyle ölçülmelidir; daha çok nokta elde etmek için eşikler gevşetilmez.

## Güvenli prototip davranışı

- Mevcut `Navigator`, `LocalMap`, `Semantics` ve zemin/koridor mantığı korunur.
  Kaldırım maskesi tek başına geçiş izni değildir. Eksik semantik kanıtla
  geometri gözlemi `OBSERVE` yerine `UNCERTAIN` kalır; geometrik kritik
  engel uyarısı semantik veya GPS olmadan da değerlendirilebilir.
- `PrototypeSafety`, uygulamada kaçınma açısı, geçiş adayı, uzun görüş önerisi,
  mesafe ve TTC'yi kapatır. Nitel kritik engel uyarıları korunur.
  `depthValidated=false` metadata'ya yazılır. Bu aşamada bir kullanıcı ayarıyla
  güvenlik kapısı açılamaz; fiziksel cihaz/mesafe doğrulaması gereklidir.
- DAv2 mevcut araştırma seçeneği olarak kalır. AR noktalarıyla ölçek uyumu,
  fiziksel mesafe doğrulaması sayılmaz; metre veya kaçınma yetkisi vermez.
- ARCore destek (Raw/Automatic), tracking/failure, görüntü/derinlik zamanları,
  eksik/tekrarlanan/uyuşmayan derinlik ve filtre aşamaları ayrı kaydedilir.
  Örnek→sıfır olmayan→aralıkta→güven eşiğini geçen→komşuluk sonrası nokta
  sayıları sayesinde sıfır çıktının hangi aşamada oluştuğu ölçülebilir.
- Model işçisi hâlâ tektir; meşgulse yeni çıkarım kuyruğa alınmaz. Normal
  termaldeki 130 ms örnekleme tabanı 80 ms'ye indirildi. Bu 10 FPS başarı
  iddiası değildir; termal uyarlama ve bağımsız derinlik yolu korunur.
- GPS 500 ms zamanlayıcıdan güncellenir; derinlik gelişini beklemez.
  Rota istisnası algılama hattını düşürmez. Rota konuşması boşta ve düşük
  öncelikle sıraya girer; kritik uyarı konuşmayı keser. Durma uyarısı sonrası
  en az üç saniye rota konuşması bastırılır. Süren veri yetersizliği için
  hatırlatma aralığı 15 saniyedir. Ses düzeyi değiştirilmez.

## Doğrulama

[Aşama raporu](../../benchmark/results/semantik-yaya-prototipi-2026-12-24.md)
model izi, testler, gerçek cihaz temel ölçümü ve kurulum engelini ayırır.
Kurulu Adım Lab ile yerel debug APK imzaları farklıdır; güncelleme reddedildi.
Kayıtları korumak için kaldırma/yeniden kurma yapılmaz. Yeni kodun cihaz testi
aynı imza anahtarıyla üretilmiş APK gerektirir. Başka uygulama kimliğiyle
ikinci uygulama oluşturmak bu görevin çözümü değildir.

## Ek: 0.9.5 denemeleri (25 Aralık 2026)

`PrototypeSafety` kapısı değişmedi. Doğrulama verisi toplamak için geliştirici araçlarına, onayla açılan iki ayrı
deneme eklendi. Engel uyarısı denemesi yön veya mesafe söylemez. Rota ve tarama denemesi açık görünen tarafı
yalnız ekranda gören gözlemciye gösterir ve kaydeder; ses, ton ve TalkBack ile vermez. Bu, kapalı kaçınma yönü
kararından bilinçli ve sınırlı bir sapmadır. Sesli yön için etiketli deneme sonuçları ve danışman onayı gerekir.
Ayrıntı: [0.9 notları](../ADIM-09.md).
