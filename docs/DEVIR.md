# Adım Lab 0.9 · 24 Aralık 2026 devir notu

**Öncelik derinlik ölçümü.** Tabletteki iki denemede takip başlamış, kullanılabilir nokta sayısı sıfır kalmış. Yeni segmentasyon sonuçları bu sorunun nedenini göstermiyor. İlk adım, derinlik verisinin hangi aşamada kaybolduğunu bulmak.

Bu not [main sürümü 77ca76f](https://github.com/AdaaAy/gorme_engelli_asistani/tree/77ca76f08e4f4e92c502ac4f2d0e8276233023a9) ile deney dalını karşılaştırıyor. Ortak taban `f7116c0`. [Ana dalın prototip kararı](https://github.com/AdaaAy/gorme_engelli_asistani/blob/77ca76f08e4f4e92c502ac4f2d0e8276233023a9/docs/adr/0012-semantik-derinlik-yaya-prototipi.md) canlı kullanım için YOLO26n-sem 7. turu seçiyor. Bu daldaki son eğitimler APK içindeki ağırlıkları değiştirmedi.

## Ayrı alınabilecek çalışmalar

| İhtiyaç | Commit | İçerik |
|---|---|---|
| Yalnızca ölçümler | [`ee6646f`](https://github.com/AdaaAy/gorme_engelli_asistani/commit/ee6646ff3c16aba78f4cc819aa4a32f343d99b66) | [Model karşılaştırması](results/sanpo/dort_model.md) ve [43 satırlık CSV](results/sanpo/gece_2026-12-24.csv). Eğitim çalıştırmadan incelenebilir. |
| Eğitimi incelemek | [`2b42b10`](https://github.com/AdaaAy/gorme_engelli_asistani/commit/2b42b1055a3dea45892838417355128bd0e786c9) | [YOLO ve SwiftNet defterleri](../sanpo_colab/README.md), yerel eğitim kuyruğu ve pilot testler. |
| Vistas deneyini incelemek | [`5d41006`](https://github.com/AdaaAy/gorme_engelli_asistani/commit/5d4100632c235545a0061ffb7743e323340ceef2) | [PP-MobileSeg-Tiny için dokuz çıkışlı uyarlama](../sanpo_colab/VISTAS.md). Sentetik maske testi geçti. Gerçek Vistas eğitimi bekliyor. |

Üç değişiklik de `77ca76f` üzerine ayrı ayrı `git apply --cached --check` kontrolünden geçti. Bu kontrol metin çakışmalarını sınar. Eğitim verileri, kişisel cihaz kayıtları, APK ve ağırlıklar bu commitlere dahil edilmedi.

**Model seçimi.** Yeni YOLO 13'te doğrulama mIoU %54,13'e çıktı. Ancak taşıt yolunu kaldırım sayma oranı YOLO 7'ye göre doğrulamada %5,95'ten %11,49'a, streste %10,38'den %12,17'ye yükseldi. Bu sonuçlar tek başına canlı modeli değiştirmeyi desteklemiyor. Stres kümesinde kaldırım yalnızca bir oturumda etiketli.

## Android tarafında hangi parçalar işe yarayabilir?

| Konu | Deney dalındaki kaynak | main ile birlikte değerlendirirken |
|---|---|---|
| Derinlik | [Ölçüm planı](ADIM-09.md), [sayaçlar](../core/src/main/kotlin/dev/adim/core/Diagnostics.kt), [testler](../core/src/test/kotlin/dev/adim/core/DiagnosticsTest.kt) | 0.9, aynı zaman damgasına sahip ham ve işlenmiş derinliğin merkez kapsamını kıyaslar. İşlenmiş değerler yalnızca tanı içindir. |
| Kamera ve model gecikmesi | [Önizleme](../app/src/main/java/dev/adim/lab/DiagnosticsPanel.kt), [hız testi](../app/src/main/java/dev/adim/lab/model/Benchmark.kt) | Kamera hızı, maske yaşı ve sesin fiziksel başlangıcı ayrı ölçülmeli. Kısa işlemci testi yalnızca model maliyetini gösterir. |
| Cihaz desteği | [ARCore durumu](../app/src/main/java/dev/adim/lab/Preferences.kt), [ana ekran](../app/src/main/java/dev/adim/lab/Home.kt) | ARCore desteklenmediğinde yalnız kamera açılır. ARCore yüklü olsa bile Raw Depth desteği oturumda ayrıca sorgulanır. |

**Android dosyalarını topluca taşımayın.** [0.8](https://github.com/AdaaAy/gorme_engelli_asistani/commit/1d8c4dbe48b47e6535cde31af65dd4eec3c78a6c) ve [0.9](https://github.com/AdaaAy/gorme_engelli_asistani/commit/423ceedeccb8eab07517be53bdefd581cbfaf906) ile ana dal aynı kamera, ses ve karar dosyalarını farklı biçimde değiştirdi. Ana daldaki `PrototypeSafety`, derinlikten bağımsız GPS güncellemesi ve kritik ses önceliği korunmalı. Bu dalda ok ve çift ton yalnızca uygun koşullarda gösterilebilir. Ana dalda kaçınma açısı ve mesafe anonsu fiziksel doğrulamaya kadar kapalı.

## Cihazda ilk kontrol

1. **Ölçüm modunu doğrula.** POCO X6 Pro 0.8 kayıtlarının beşi de `source=RGB`, `guiding=false`. Bu kayıtlar derinlik veya yönlendirme performansını ölçmüyor. [Tablet raporundaki](https://github.com/AdaaAy/gorme_engelli_asistani/blob/77ca76f08e4f4e92c502ac4f2d0e8276233023a9/benchmark/results/semantik-yaya-prototipi-2026-12-24.md) 678 ve 1.197 ölçüm eski 0.7 sürümüne ait. İmza farkı nedeniyle yeni ana dal kodu o testte kurulamadı.
2. **İlk sıfırı bul.** Ana dalda `depth_diagnostics.csv` içinde takip, zaman eşleşmesi, sıfır olmayan, aralıkta, güvenilir ve komşuluk filtresini geçen nokta sayılarını izle. 0.9'daki `diagnostics.csv` elenen pikselleri sayar ve güven filtresini mesafe aralığından önce uygular. İki dosyanın ara sayaçlarını doğrudan eşitleme.
3. **Mesafeyi doğrula.** Kullanılabilir noktalar oluşursa gözetimli, trafiğe kapalı sabit düzende 0,5 / 1 / 2 / 3 / 5 m referanslarını karşılaştır. Kapsama veya kaldırım etiketi tek başına güvenli geçiş kanıtı sağlamaz.
