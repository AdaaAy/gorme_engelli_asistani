# Kaggle SANPO etiket temizliği v2

1. `kaggle-yolo-sanpo-v2.ipynb` dosyasını Kaggle'a import edin; GPU ve Internet açık olsun.
2. `sanpo-yolo-kaggle-v2.zip` dosyasını **private** yeni Dataset olarak yükleyip Add Input ile ekleyin. Eski v1 Dataset'i bu notebook'a eklemeyin; birden çok veri adayı varsa otomatik seçim yapılmaz.
3. İlk hücrede `DATA_DIR` ve `ARCHIVE_PATH` boşsa tek veri otomatik bulunur. Gerekirse `DATA_DIR` alanına yeni Dataset'in açılmış kök klasörünü (manifest.json içeren klasör) yazın. `RESUME_CHECKPOINT` ilk eğitimde boş kalsın.
4. Hücreleri sırayla çalıştırın: kurulum → yardımcılar → veri → eski modelin yeni val üzerinde referansı → yeni eğitim → yeni modelin aynı val sonucu. Son test varsayılan kapalıdır.
5. Yeni çıktı `/kaggle/working/yolo-sanpo-six/pilot-label-v2/`. Eski ve yeni sınıf CSV'leri ayrıca `reference-label-v2-val` ve `candidate-label-v2-val` klasörlerine yazılır. Eğitim sonunda iki CSV, results.csv, args.yaml, best.pt ve last.pt dosyalarını indirin. Save Version ile mevcut çıktıları da saklayın; yalnız kod taslağı checkpoint yedeği değildir.

**Devam:** Eski v1 eğitiminin last.pt dosyasını kullanmayın; etiketler değişti. Bu v2 koşusu kesilirse aynı veri ve v2 last.pt ile RESUME_CHECKPOINT yolunu ayarlayın. Yerel working klasöründe aynı koşunun last.pt dosyası varsa otomatik devam edilir; son tamamlanan epoch yüklenir. İlk epoch bitmeden kesilirse checkpoint oluşmayabilir.

**Değişiklik:** Instance ID'si 0 olan toplu direk gruplarından tek büyük kutu üretme hatası giderildi. Güvenilir nesne kutusu otomatik çıkarılamayan 22 kare tümüyle dışlandı. Kalan ağaç/direk kutuları korundu. 42 SANPO karesinin 33'ü hâlâ makine etiketlidir; tüm kaynak etiketlerin manuel doğrulandığı iddia edilmez. Test görüntü/etiketleri değişmedi. Eski 263 val skoru ile yeni 255 val skoru doğrudan karşılaştırılamaz; notebook bu yüzden eski modeli yeni val üzerinde tekrar ölçer.

Yerel 18 test ve gerçek veri hazırlık kontrolü geçti. Yeni GPU eğitimi veya Android performansı henüz ölçülmedi.
