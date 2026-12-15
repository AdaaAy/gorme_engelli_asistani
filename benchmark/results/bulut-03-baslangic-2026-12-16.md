# Bulut 03 — 1. adım başlangıç kaydı

16 Aralık 2026. [Mobil teslim planının](../../docs/bulut-03-teslim-plani.md)
ilk görevi: temel APK'yı POCO X6 Pro'da açmak, mevcut akışı ve açık sorunları kaydetmek.

**Durum: hazırlık yapıldı; POCO cihaz doğrulaması bekliyor.** ADB envanterinde
yalnız Samsung SM-X210 tablet bulundu. Tablet gözlemi POCO doğrulaması yerine geçmez.
13 Aralık tarihli [POCO kaydı](bulut-0.11-poco.md) önceki kanıttır;
16 Aralık'ta yeniden yapılmış kontrol olarak değerlendirilmez.

## Başlangıç sürümü

- Kaynak: `codex/bulut-03`, commit `b336afc`.
- Çalışma dalı: `codex/bulut-03-adim-1`.
- Paket: `tr.cevre.asistan`, sürüm `0.11.0`, sürüm kodu `15`.
- APK: `bulut/app/build/outputs/apk/debug/app-debug.apk` (yerel çıktı, Git'e eklenmez).
- APK SHA-256: `648256CB0FDF2BBD4F0F3594C556ED80CCD48EE39C7BAA5EA002BC448EF9061B`.

## Yerel doğrulama

`bulut/` içinde Android Studio'nun JDK'sı ile çalıştırıldı:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Derleme başarılı. JUnit XML raporlarına göre 59 test geçti; hata, başarısız
ve atlanan test sayısı sıfır. Lint 0 hata / 79 uyarı bildirdi: 40 `SetTextI18n`,
26 `UseKtx`, 6 `GradleDependency`, 5 `NewerVersionAvailable`,
2 `AndroidGradlePluginVersion`. 13 Aralık kaydında 68 uyarı vardı; güncel
araç/bağımlılık önerileri dahil fark bu adımda düzeltilmedi. Uygulama kaynak
kodu değiştirilmedi. SDK XML sürüm uyumu ve Gradle 9 uyumluluğu hakkında
araç uyarıları da alındı; derlemeyi engellemedi.

Gerçek Google isteği gönderilmedi. Cihaz testi ve duyulabilir ses ölçümü
çalıştırılmadı. Yerel çıktı kimliği POCO'da yüklü APK'nın kimliğini kanıtlamaz.

## Mevcut akış

Aşağıdaki akış `JourneyActivity.kt` ve `JourneyService.kt` üzerinden çıkarıldı.
Bu tablo cihazda yürütülmüş bir kullanım testi değildir.

| Aşama | Mevcut davranış |
| --- | --- |
| Ana ekran | Hedef alanı, Hedefi söyle, ulaşım şekli, model seçimi ve Yolculuğu başlat bulunur. Ayarlar ve geçmiş ile Deneme kayıtları aynı ekrandadır. |
| Yazılı hedef | Boş hedefte Bir hedef girin hatası gösterilir. |
| Sesli hedef | Android konuşma tanıma ekranı açılır; ilk sonuç doğrudan hedef alanına yazılır. Tanıyıcı yoksa yazılı giriş önerilir. |
| Başlatma | Önce kayıtlı anahtar kontrol edilir; gerekirse anahtar penceresi açılır. Kamera ve isteğe bağlı konum/bildirim izinleri istenir. |
| Hazırlık | Kamera hizmeti başlar; kamera ve ses hazır olduğunda Haritalar açılır. |
| Aktif yolculuk | Durum, Haritalar'a geçiş, işaretleme, duraklatma/sürdürme ve bitirme eylemleri gösterilir. Bildirimde de yolculuk eylemleri vardır. |
| Bitiş | Hizmet ve betimleme sonlandırılır; ana ekran eylemleri geri gelir. Haritalar navigasyonu ayrıca bitirilir. |

## Açık maddeler

| Kimlik | Bulgular / doğrulama ihtiyacı | Planla bağlantı |
| --- | --- | --- |
| B01 | POCO bağlı değil; güncel APK açılışı ve ekran geçişleri yeniden denenemedi. | 16 Aralık, ilk adımın kapanış koşulu |
| B02 | Sesli hedef sonucu için ayrı doğrulama, tekrar ve iptal ekranı yok; tanıyıcı sonucu doğrudan alana yazıyor. Kod incelemesi bulgusu. | 20 Aralık |
| B03 | Ana ekranda model ve ulaşım seçimi dahil birden çok eylem var; ana eylemin bulunabilirliği TalkBack ile denenmeli. | 17–19 Aralık |
| B04 | TalkBack odağı, büyük yazıda kesilme ve gerçek dokunma alanları ölçülmedi. | 18 ve 27 Aralık |
| B05 | Haritalar öndeyken kamera, duraklat/sürdür/bitir ve iki uygulamanın ses etkileşimi bu oturumda denenmedi. | 21–22 Aralık |
| B06 | Bağlantı kesintisi, izin reddi ve gecikmiş yanıtın seslendirilmemesi POCO'da doğrulanmalı. | 23 Aralık |
| B07 | Gerçek bulut yanıtı ve ses başlangıcı ölçülmedi. Yerel testler model doğruluğunu veya saha güvenliğini göstermez. | 26 Aralık |

## POCO bağlandığında yapılacak kontrol

- [ ] Cihaz modeli, Android sürümü ve yüklü uygulama sürümünü kaydet.
- [ ] 0.11.0 APK'sını mevcut verileri koruyarak güncelle; açılışı ve hata durumunu kaydet.
- [ ] Ana ekran → Ayarlar ve geçmiş → geri → Deneme kayıtları → geri akışını dene.
- [ ] Boş hedef hatasını, yazılı hedefi, sesli hedef ve iptali gözle.
- [ ] Uygun bir sahnede yolculuk → Haritalar → uygulamaya dönüş → duraklat → sürdür → bitir akışını gözle; izin ve anahtar durumunu yalnız var/yok olarak kaydet.
- [ ] Her gözlemi geçti / başarısız / denenmedi olarak işle; duyulan sesi ve ekrandaki durumu ayır.

API anahtarı ve kişisel hedefler rapora alınmaz. Kamera üzerinden gerçek bulut
denemesi yapılırsa model, sahne, örnek sayısı ve ölçüm sınırları ayrıca kaydedilir.
