# SANPO YOLO Kaggle uyarlaması

Durum: Kaggle için notebook ve kullanım rehberi hazır; GPU eğitim sonucu yok.
Çalışma dalı: `codex/kaggle-sanpo-notebook`. Temel: `f7f2185`.

Kaynak: `ml/guidance-lm/colab-yolo-sanpo.ipynb`; yeni dosya `ml/guidance-lm/kaggle-yolo-sanpo.ipynb`.
Colab notebook'u değiştirilmedi. Aynı paket ve model kullanılır; 799 train, 263 val, 92 test, altı sınıf; YOLO26n, 20 epoch, 640 px, batch 8, seed 42, AMP, patience 5.
Ultralytics 8.4.189 sabitlendi. Checkpoint ve çalışma ortamı kaydı `/kaggle/working/yolo-sanpo-six/pilot/` altındadır. Yeni eğitimde paket içindeki hazır ağırlık; devamda seçilen last.pt kullanılır. Hash'ler notebook çalışınca kaydedilir; ağırlık/veri Git'e girmez.

Yerel doğrulama: 12 test geçti. Kontroller: tüm kod hücrelerini derleme; sahte dosyalarla ZIP açma/YAML yolları, checkpoint seçimi ve kopyalama; sahte eğitim motoruyla yeni eğitim/devam/tamamlanmış koşu davranışı. Gerçek GPU veya Kaggle ağı kullanılmadı. Cihaz, P95 ve false-safe rate ölçülmedi.

Sonraki adım: Kaggle'a notebook ve private veri paketini ekleyip çalıştır; son epoch, GPU adı, epoch süresi ve çıktı dosyalarını kaydet. Ardından kaydedilmiş çıktıyı yeni oturuma input olarak ekleyip kesilmiş eğitimden devamı doğrula. Sonuç seçilene kadar test hücresi kapalı kalmalı.

Yerel tekrar komutu: `python -m unittest discover -s ml/guidance-lm -p test_kaggle_notebook.py`.

Kullanıcı Kaggle input yolunu `/kaggle/input/datasets/adaaayy/sanpo-yolo/manifest.json` olarak bildirdi; ilk sürüm yalnız ZIP aradığı için FileNotFoundError oluştu. Açılmış veri klasörü seçimi/otomatik bulma eklendi. Input değiştirilmeden working altına kopyalanır. ZIP ve klasör biçimleri arasında devam için içerik hash'i kaydedilir. Ek testler klasör okuma, ZIP/klasör hash eşitliği ve değişen görüntüde resume reddini doğrular. Gerçek Kaggle koşusu bekliyor.

Kullanıcının last.pt çıktısında model OrderedDict ve config vocab_size=630/layers=4 bulundu; checkpoint yönlendirme dil modeline aittir. Input içinden ada göre otomatik last.pt seçimi kaldırıldı; dış checkpoint açık yol gerektirir. Yanlış kopyayı silmeden ilerlemek için yeni varsayılan çıktı klasörü pilot-yolo26n oldu. Yerel aynı-run checkpoint devamı korunur.
