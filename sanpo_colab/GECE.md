# SANPO · Yerel eğitim

[Durum sayfası](../reports/gece/durum.html) · [Son işlem](../reports/gece/sanpo_v1/durum.txt) · [Kayıtlar](../reports/gece/sanpo_v1)

Bu deney Colab kayıtlarını ve uygulama varlıklarını değiştirmez. Sonuçlar yalnızca bu bilgisayara yazılır. Yerel veri önbelleği, eğitim çıktıları ve ağırlıklar Git dışında tutulur. İnternet indirme aşaması bitene kadar gerekli. Bilgisayar açık ve prize bağlı kalmalı. Windows oturumu kilitlenebilir. Kuyruk bilgisayarı kapatmaz.

| Sıra | Başlangıç | Yeni tur sınırı | Sabır | Batch | Gövde / sınıflandırıcı öğrenme hızı |
|---|---|---:|---:|---:|---|
| YOLO26n-sem | Cityscapes, yeni uzun koşu | 30 | 5 | 64 | 1e-4 / 1e-3 |
| SwiftNet-R18 | SANPO 10. tur | 10 | 4 | 16 | 1e-5 / 4e-5 |
| PIDNet-S | SANPO 5. tur | 6 | 3 | 8 | 1e-5 / 5e-5 |
| PP-MobileSeg-Tiny | SANPO 3. tur | 7 | 3 | 8 | 2e-5 / 1e-4 |

Her yeni deney kendi AdamW durumu ve öğrenme hızı takvimiyle başlar. İnce ayar deneyleri yalnız model ağırlıklarını devralır. Eski ağırlıklar ayrıca doğrulama referansıdır. Başlangıç için YOLO 7, SwiftNet 10, PIDNet 5 ve PP 3 kayıtlarının özetleri ve veri listesi denetlenir. 7.114 eğitim, 1.870 doğrulama ve 419 stres karesi ayrı tutulur. Resmî test açılmaz. Eski kayda göre mIoU sapması 0,5 yüzde puanından büyükse ilgili koşu hata bildirir. Bir modelde hata olursa kuyruk bir sonrakine geçer.

Her klasörde `referans.csv` eski ağırlığın yeniden ölçümüdür. `metrics.csv` yeni turları içerir. `selection.json` en iyi ve aday turu belirtir. Seçim sadece yeni turlar içindedir. Eski sonuçları da ayrıca karşılaştır. `epoch_XX.pt` tek tur, `last.pt` devam kaydı, `stres.csv` seçilen turların stres sonuçlarıdır. Oranlar 0–1 aralığındadır. Gece çıktıları doğrudan Android'e aktarılmaz. `reports/gece/kontrol` yalnız kısa GPU testlerine aittir.

## Yönetim

Bu koşuyu tekrarlamak için Windows, CUDA destekli PyTorch ve önceki eğitim kayıtları gerekir. [gece.py](gece.py) içindeki `PLAN` her kaydın SHA-256 özetini belirtir. `.tools/sanpo_mobile/` altında `yolo07.pt`, `swift10.pt`, `pid05.pt` ve `pp03.pt` beklenir. Bu dosyalar Git'te yoktur. Sonuçları incelemek için eğitimi çalıştırmaya gerek yok. [Ölçümler ve tur seçimi](../docs/results/sanpo/dort_model.md) ile [tur bazında CSV](../docs/results/sanpo/gece_2026-12-24.csv) depoda bulunur.

PowerShell'de proje kökünden durum, kontrollü durdurma ve tekrar başlatma için sırasıyla aşağıdaki komutlar kullanılabilir. Çalışan kuyruğu ikinci kez başlatma.

```powershell
.\sanpo_colab\gece.ps1 -Durum
.\sanpo_colab\gece.ps1 -Durdur
.\sanpo_colab\gece.ps1
```

Kesinti olursa son tamamlanan turdan devam edilir. Aynı bilgisayarda Python yolu `reports/gece/python.txt` içindedir. Gerekirse `-PythonExe` ile CUDA destekli Python 3.12 yolu verilebilir. Bu kurulum ayrıca yerel `.tools/sem_bridge`, `.tools/sem_env`, `.tools/swift` ve `.tools/sanpo_mobile` önbelleklerini kullanır.

## Mapillary deneyi

[Mobilio çalışması](https://www.nature.com/articles/s41551-026-01772-x) PP-MobileSeg-Tiny modelini Mapillary Vistas ile özelleştiriyor. Bu kuyruk SANPO kullanıyor. SwiftNet gövdesi daha önce Mapillary Vistas ağırlıklarından başlatıldı. Sonraki kontrollü karşılaştırma için PP'de ADE20K → SANPO ile ADE20K → Mapillary Vistas → SANPO denenebilir. Mapillary etiketleri, özellikle rampa ve geçitler, sekiz SANPO sınıfıyla birebir örtüşmüyor. Sınıf eşlemesi ve veri erişimi doğrulandıktan sonra ayrı çalıştır. Önce PP'de kazanım ölç, ardından YOLO ve PIDNet için aynı ara eğitimi değerlendir.
