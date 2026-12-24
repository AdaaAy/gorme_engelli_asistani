# PP-MobileSeg-Tiny ile Mapillary Vistas

## İlk deneme

Bu dalda sentetik maskelerle veri okuma, eğitim, doğrulama ve kaldığı yerden devam etme sınandı. Gerçek Vistas eğitim sonucu yok. Windows üzerinde Python, NumPy ve Pillow gerekir. Eğitim için ayrıca CUDA destekli PyTorch ve [ADE20K başlangıç ağırlığı](https://bj.bcebos.com/paddleseg/dygraph/ade20k/pp_mobileseg_tiny/model.pdparams) gerekir. Dosyayı `sanpo_colab/pp_tiny_ade20k.pdparams` olarak kaydet. [Yükleyici](pp_tiny.py) dosyanın SHA-256 özetini denetler. Yerel Python yolu kayıtlı değilse her komuta `-PythonExe` ile Python çalıştırılabilir dosyasının yolunu ekle.

1. [Mapillary Vistas](https://www.mapillary.com/dataset/vistas) sayfasından `mapillary-vistas-dataset_public_v1.2.zip` dosyasını İndirilenler'e kaydet. ZIP'i açmak gerekmez. İki sürüm de varsa betik v1.2'yi seçer.
2. Proje kökünde PowerShell ile `.\sanpo_colab\vistas.ps1 -Mod check` çalıştır. Bölüm listeleri ve yapılandırma kontrol edilir. 128 eğitim ve 32 doğrulama çiftinin maskeleri okunur. Yerel `reports/vistas/pilot/kontrol.png` önizlemesinde soldan sağa görüntü, etiket ve bindirme vardır. Kaldırım, yol, geçit ve bordürün hizasını kontrol et.
3. `.\sanpo_colab\vistas.ps1 -Mod pilot` aynı küçük kümede 32 güncelleme yapar. Yalnızca çalışma kontrolüdür. Ana koşu ağırlıklarını etkilemez.
4. `.\sanpo_colab\vistas.ps1 -Mod train -Tur 3` tam veriyi hazırlar, üç tur çalışır ve durur. İlk turdan sonra gerçek süreyi ve sınıf sonuçlarını incele. Dosya farklı bir yerdeyse her komuta `-Kaynak "C:\veri\mapillary-vistas-dataset_public_v1.2.zip"` eklenebilir.
5. Aynı komutta `-Tur 10` toplam 10 tura, `-Tur 50` toplam 50 tura kadar devam eder. Takvim 225.000 adıma göre baştan sabittir. Otomatik erken durdurma yoktur. Hedefi yükseltmeden önce sekiz yüzeyin ortalama IoU değerini, yolun kaldırım sayılma oranını, kaldırım kesinliğini ve yakalama oranını birlikte değerlendir. Önceki kayıtları koru.

Bu bilgisayarın CUDA ortamı `reports/gece/python.txt` üzerinden seçilir. Başka bir ortam için `-PythonExe` verilebilir. PowerShell açık kalmalı. Yerel önbellek ve deneyler `reports/vistas` içinde tutulur. Tam koşunun `mobilio_v1` klasöründe `metrics.csv`, `best.json`, `epoch_XX.pt` ve `last.pt` bulunur. Kesinti sonrası aynı komut son tam turu yükler. Test bölümü açılmaz.

## Harvard'ın açıkladığı yöntem ve bu uyarlama

[Mobilio yöntem metni](https://www.researchgate.net/publication/405427868_Improving_outdoor_navigation_for_people_with_blindness_using_an_AI-driven_smartphone_application_and_personalized_audio_guidance) ve [uygulama kaynak kodu](https://github.com/Harvard-Slade-Lab/Mobilio/blob/main/scripts/Vision.cs) temel alındı.

- Yayında 66 kaynak kategori, 18.000 eğitim ve 2.000 doğrulama görüntüsü var. PP-MobileSeg-Tiny 480 × 480 girişle, batch 4 ve 50 turda toplam 225.000 adım eğitilmiş. Belirtilen yaklaşık 22 saat RTX 4090 için geçerli. Yerel RTX 4070 Laptop süresi ölçülmeli.
- Kısa kenar 480, rastgele kare kırpma, %50 yatay yansıtma, parlaklık, kontrast ve doygunluk için 0,5–1,5 katsayıları kullanıldı. RGB ortalama değerleri 0,4217 / 0,4606 / 0,4720 ve standart sapmaları 0,2646 / 0,2754 / 0,3035.
- Lovász-Softmax ve AdamW kullanılıyor. Ağırlık azaltma 0,01. İlk 1.500 adımda öğrenme hızı 0,000001'den 0,0006'ya çıkar ve ardından doğrusal azalır.
- Harvard uygulamasının sınıf sırasını kullanıyoruz. Bizim v1.2 eşlememizde arazi 29, yol 13, bordür 2, rampa 9, kaldırım 15, düz geçit 8, zebra 23, ızgara ve rögar 36 ile 41. Diğer etiketler arka plana gider. 65 ve 255 kayıptan çıkarılır. Ham etiketleri dönüştüren özgün eğitim betiği doğrulanamadığı için bu eşleme bir uyarlamadır.
- Yerel tercihlerimiz ADE20K başlangıç ağırlıkları, dokuz çıkışlı yeni başlık, karma hassasiyet, batch içinde bulunan sınıflarla Lovász kaybı ve doğrulamada sabit merkez kırpması. Yerel ağın 30 × 30 skor haritası kayıp ve ölçüm için 480 × 480'e büyütülür. Yayındaki mobil çıkış 120 × 120 olarak raporlanmış. Eğitim kodu ve başlangıç ağırlıkları birebir doğrulanamadı.

## İkinci deney seçeneği

[v1.2 ve v2.0 sınıf listeleri](https://github.com/open-mmlab/mmsegmentation/blob/main/mmseg/datasets/mapillary.py) farklı kimlikler kullanır. 124 etiketli sürümü v1.2 tablosuyla okumak yanlış hedefler üretir. İkinci deneyde v2.0 ile ön eğitim yapıp başlığı yenileyerek aynı dokuz çıkışa ince ayar uygulanabilir. İki modeli aynı etiketli doğrulama görüntülerinde ve aynı telefon koşullarında ölç. Vistas yüzey mIoU ve SANPO sekiz sınıf mIoU farklı hedefleri ölçer.
