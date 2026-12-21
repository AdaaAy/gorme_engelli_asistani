# VIDVIP erişimi ve aşama 4 hazırlığı

[VIDVIPo](https://tetsuakibaba.jp/project/vidvip/) 39 sınıflı nesne tespiti sürümüdür. Bu kaynakta kapı (door), durak tabelası (bus_stop_sign), yol babası (bollard), merdiven (stairs) bulunuyor. [Özgün etiket sözlüğü](https://github.com/TetsuakiBaba/VIDVIP/blob/main/dataset/labels/names_c39.txt), [aday eşleme](configs/vidvip-c39-candidate-map.json) ve [inceleme raporu](../benchmark/results/vidvip-erisim-2026-12-21.md).

[VIDVIP kullanım şartları](https://tetsuakibaba.jp/project/vidvip/terms_of_use.html) 1. ve 2. maddeleri, araştırmacı başvurularını, üçüncü taraf veri aktarımını, değişiklik ve başka veri kümeleriyle birleşimi düzenler. Proje için yazılı kullanım ve birleştirme izni istenmelidir. Gerçek arşiv dağıtım sürümü ve izin kapsamı geldiğinde dönüşüm yapılabilir.

## Başvuru

[Resmî veri seti başvuru formu](https://forms.gle/mDZPquNswKEwhv3w8). Her iki kullanıcı kendi kimliği/kurumuyla başvurmalı. Kurum ve başvuru bilgilerini gerçek bilgilerle doldurun. Kullanım amacı alanı için önerilen İngilizce metin:

> I am working on a non-commercial undergraduate graduation research project at [University / Department]. Our project develops an Android public transportation and pedestrian obstacle-awareness assistant for people with visual impairments in İzmir, Türkiye. We would like to request access to the VIDVIP Object Detection dataset (39-class release) and written permission to select and remap annotations for doors, bus-stop signs, stairs and bollards, and combine the selected samples with COCO, WOTR and ROD for a non-commercial research training dataset. The source data and modified dataset will not be publicly redistributed. We will cite the original publication and preserve source identifiers and attribution. We may train with a password-protected Google Colab/Drive workspace; please clarify whether cloud storage and training, sharing access among approved team members, and research demonstration or publication of trained model weights/results are permitted. If combining or remapping the dataset requires a separate agreement, please let us know the procedure. Thank you for considering this request.

Bu metin henüz gönderilmedi. Geliştiricinin yanıtında özellikle birleşim/dönüşüm ve olası Colab erişim kapsamını kontrol edin. Arşivi ve izin kaydını yalnız erişim hakkına sahip ekip üyelerinin kullanabildiği uygun yerel dizine koyun.

## İzinli arşiv geldiğinde

1. Orijinal arşiv özetini, sürümünü, kaynak bölme listelerini, 39 sınıf adını ve izin kapsamını kaydet.
2. Kaynak sürümünü doğrula; kapı/durak tabelası, merdiven/yol babası örneklerinin split bazlı görüntü/kutu sayısını çıkar.
3. Kaynak çekim oturumlarını, dosya kimliklerini, SHA-256 ve yakın tekrarları denetle; COCO/WOTR/ROD ile tekrarlarda test önceliğini koru.
4. Görsel örnekleri G02'ye göre incele. Sınıf eşlemesi ve geometriyi doğrula; ayrı basamak etiketlerini yalnız uygun merdiven kolu için birleştir. Durak tabelası ile direği ayrı tut.
5. Yazılı izin kapsamına uygun, 26/27 kapı ve durak tabelası ID'lerini ekleyen yeni veri sürümü hazırla. Eksik hedef kutuları ile saha/test doğrulamasını raporla.
