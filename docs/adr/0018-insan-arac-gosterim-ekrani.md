# 0018 — İnsan ve araç tanıma yalnız gösterim ekranında

Tarih: 26 Aralık 2026. Durum: kabul edildi (ekip kararı). Tablete kuruldu; ekranın gerçek kamerayla denemesi bekliyor.
ADR 0012'nin "ayrı nesne modeli yok" kararına yalnız bu ekran için istisna getirir.

0.11.0 ile aynı model yürürken nesne adlarını da söyler (ADR 0022). Bu ekran ayrı ve sessiz kalır.

## Karar (Adım Lab 0.9.19)

- Ana sayfadaki "İnsan ve araç tanıma" ekranı, kamera görüntüsünde insan, otomobil, otobüs, kamyon, motosiklet ve bisikleti
  kutu içinde gösterir. Model hazır YOLO26n'dir (COCO, 320 × 320); eğitim yapılmadı. Güven eşiği 0,35'tir.
- Ekran yönlendirme oturumundan ayrıdır: uyarıya, bibe, "Dur"a ve konuşmaya bağlı değildir. Mesafe söylemez, kayıt tutmaz.
- Model dosyası depoda yoktur. `app/src/main/assets/models/yolo26n-320.onnx` 0.13.0 sonrasında zorunludur: eksikse derleme durur.

## Sınırlar

- Model yan yatmış görüntüde insanı bulamaz. 0.9.22 ile görüntü ekran yönüne değil yerçekimine göre dik tutulur; cihaz yere paralel tutulursa son yön kullanılır.
- Ekibin 45 fotoğrafında, 0,35 eşiğinde işaretlenen 62 araçtan 50'si, 5 insandan 3'ü ve 6 motosiklet veya bisikletten 1'i bulundu.
  İnsan ve motosiklet sayısı başarı oranı vermeye yetmez.
- Kutu görünmemesi önünün boş olduğunu göstermez. Direk, ağaç ve bordür bu modelin sınıflarında yoktur.
- YOLO26n ağırlığı Ultralytics AGPL-3.0 lisanslıdır; dağıtım koşulları yayın öncesi ayrıca değerlendirilmelidir.
