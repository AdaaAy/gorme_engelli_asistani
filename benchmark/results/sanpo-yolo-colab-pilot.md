# SANPO birleşik YOLO Colab pilotu

Altı ortak hedef kişi, trafik ışığı, direk, ağaç, yaya geçidi ve merdiven. COCO/WOTR/ROD kaynak 26 sınıfından bu altı sınıf süzülür. Sınıf ID eşlemesi kodda açıktır. 32 sınıflı ürün eğitimi daha sonraki aşamadır.

SANPO resmî train oturumları seed 2026 ile sıralanır, maske içeren ilk sekiz oturum seçilir. Altı oturum eğitime, iki oturum doğrulamaya; her oturumdan sekiz zaman aralıklı kare alınır. Semantik kanal sınıf, ikinci/üçüncü kanal instance kimliğini verir. Seçili nesneler panoptik maskelerden kutuya çevrilir. 20 piksel altı bölgeler filtrelenir. Görsel kutu incelemesi ve kaynaklarda eksik etiket kontrolü bekliyor. Test kaynak split'leri korunur, SANPO resmi test bu karışıma girmez.

Colab dosyası ml/guidance-lm/colab-yolo-sanpo.ipynb. Zip ml/datasets/sanpo-yolo-colab.zip. Eğitim YOLO26n hazır ağırlıktan 20 epoch, 640 px, batch 8, seed 42. Google Drive checkpoint, resume, validation ve son test hücreleri eklendi. Kullanıcı Colab eğitimini kendisi başlatacak. Yeni eğitim sonucu henüz yok.

Veri ve ağırlık Git dışında. Kaynak lisansları mevcut birleşik manifest ve SANPO CC BY 4.0 kapsamında korunur. https://github.com/google-research-datasets/sanpo_dataset
