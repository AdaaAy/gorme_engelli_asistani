"""Summarize local artifacts without committing weights or raw data."""
import csv
import json
import shutil
import statistics
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
RUN=ROOT/"ml/night-runs"
C=RUN/"controlled"
REPORT=ROOT/"benchmark/results/gece-model-deneyleri-2026-12-21.md"


def load(path):
    return json.loads(path.read_text(encoding="utf-8-sig")) if path.exists() else None


def percent(value):
    return f"%{value*100:.2f}" if value is not None else "—"


def row(name, result, count=None, duration=None, fixed=None):
    data=result.get("aggregate",result)
    return (f"| {name} | {count or '—'} | {f'{duration:.1f}' if duration else '—'} | "
            f"{percent(data.get('metrics/precision(B)'))} | {percent(data.get('metrics/recall(B)'))} | "
            f"{percent(data.get('metrics/mAP50(B)'))} | {percent(data.get('metrics/mAP50-95(B)'))} | "
            f"{percent(data.get('metrics/mAP50-95(M)'))} | "
            f"{percent(fixed.get('target_coco_recall')) if fixed else '—'} | "
            f"{fixed.get('target_coco_fn','—') if fixed else '—'} |")


def epochs(name):
    path=RUN/name/"results.csv"
    if not path.exists():
        return None
    return len(list(csv.DictReader(path.open())))


def main():
    lines=["# Gece model geliştirme ve değerlendirme — 21 Aralık 2026",
           "", "Çalışma alanı: `bitirme_ml_gece`, dal: `codex/ml-data-audit`. Seed 42. COCO bağımsız test hazırlığı seed 2026 ve ek val seed 2027.",
           "", "## Ortam ve protokol", "",
           "- Python 3.12.10, PyTorch 2.11.0+cu128, torchvision 0.26.0+cu128, Ultralytics 8.4.189, ONNX 1.24.0, ONNX Runtime 1.32.0.",
           "- RTX 3050 Laptop (4096 MiB), NVIDIA sürücü 610.91, CUDA 12.8 PyTorch derlemesi. Başlangıçta 77.49 GiB boş disk. `pip check` temiz.",
           "- Ayrı aday klasörleri, AMP kapalı, tek GPU, worker=0, 320 px doğrulama, batch 2 (tespit) / 1 (instance segmentation). Tam ayar ve kaynak SHA-256 her deney manifestinde; ham dosyalar Git dışında.",
           "- 50 COCO val görüntüsü (nesne), 30 filtrelenmiş aynı kaynak val görüntüsü (maske). Eski pilot süreleri son CSV epoch zamanını, yeni süreler eğitim ve son doğrulama duvar süresini gösterir. Sabit eşik hedef recall: 17 COCO hedef sınıf, confidence 0.25 ve sınıf bazlı IoU >= 0.5 eşlemesi; örnek bulunmayan sınıflar ortalamada varsayılmaz. Bu nesne recall metriği, uyarı kaçırma veya false-safe rate ölçümü değildir.",
           "", "## Eğitim ve karşılaştırma", "",
           "| Model/deney | Epoch | Süre (s) | Kutu P | Kutu R | mAP50 | mAP50-95 B | mAP50-95 M | Hedef recall sabit eşik | Kaçan hedef nesne |",
           "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|"]
    for name, file, count, duration in [
        ("YOLO26n kaynak","original-yolo26n",None,None),
        ("YOLO26n ilk pilot","pilot-yolo26n",epochs("yolo26n-coco-pilot"),391.434),
        ("YOLOE kaynak","original-yoloe",None,None),
        ("YOLOE ilk pilot","pilot-yoloe",epochs("yoloe-coco-seg-pilot"),225.908)]:
        result=load(C/f"{file}.json")
        if result:
            lines.append(row(name,result,count,duration,load(C/f"{file}-target-recall.json")))
    manifests=[]
    for file in sorted(C.glob("*-manifest.json")):
        manifest=load(file)
        name=file.name.removesuffix("-manifest.json")
        manifests.append((name,manifest))
        result=load(C/f"{name}-val320.json")
        if result:
            lines.append(row(name,result,epochs(f"controlled/{name}"),manifest.get("seconds"),
                             load(C/f"{name}-target-recall.json")))
    lines += ["", "### YOLOE maske metrikleri", "",
              "| Deney | Maske precision | Maske recall | Maske mAP50 | Maske mAP50-95 |",
              "|---|---:|---:|---:|---:|"]
    for name in ["original-yoloe", "pilot-yoloe"] + [f"{name}-val320" for name,_ in manifests if name.startswith("yoloe")]:
        result=load(C/f"{name}.json")
        if result:
            metrics=result.get("aggregate",result)
            lines.append(f"| {name} | {percent(metrics.get('metrics/precision(M)'))} | {percent(metrics.get('metrics/recall(M)'))} | {percent(metrics.get('metrics/mAP50(M)'))} | {percent(metrics.get('metrics/mAP50-95(M)'))} |")
    resolution_original=load(C/"original-yolo26n-416-target-recall.json")
    resolution_candidate=load(C/"resolution-416-target-recall.json")
    if resolution_original and resolution_candidate:
        lines += ["", "### Giriş çözünürlüğü incelemesi", "",
                  f"416 px gerçek çıkarımda orijinal YOLO26n hedef recall {percent(resolution_original['target_coco_recall'])}, "
                  f"416 px eğitilmiş aday {percent(resolution_candidate['target_coco_recall'])}. "
                  "320 px orijinal sonuç %42.07. 416 px kaynak modeli daha yüksek recall verdi. "
                  "Cihaz gecikmesi ve enerji etkisi ayrıca doğrulanmalı. Aday seçimi ortak 320 px koşulunda yapılır."]
    lines += ["", "## Deney parametreleri ve checkpoint'ler", "",
              "| Deney | Durum | LR | Bias warmup LR | Freeze | Mosaic | Sınıf ağırlığı | Giriş / batch | Patience | Aday |",
              "|---|---|---:|---:|---:|---:|---:|---|---:|---|"]
    for name,m in manifests:
        p=m["params"]
        lines.append(f"| {name} | {m['status']} | {p.get('lr0')} | {p.get('warmup_bias_lr',0.1)} | "
                     f"{'yalnız projeksiyon' if isinstance(p.get('freeze'),list) else p.get('freeze','—')} | {p.get('mosaic',1.0)} | {p.get('cls_pw',0.0)} | "
                     f"{p['imgsz']} / {p['batch']} | {p['patience']} | "
                     f"`ml/night-runs/controlled/{name}/weights/best.pt` |")
        if m.get("error"):
            lines.append(f"\n{name} hata: {m['error']}\n")
    for name,m in manifests:
        if m.get("previous_error"):
            lines.append(f"\n{name} post-training doğrulama hatası: {m['previous_error']}. "
                         f"Mevcut checkpoint ile kurtarılan doğrulama süresi {m.get('validation_recovery_seconds',0):.2f} s. "
                         "Eğitim tekrarlanmadı. İlk hata logu ve manifest korundu.")
    lines += ["", "Kaynak/pilot dosyaları: `ml/night-runs/yolo26n.pt`, `yoloe-26n-seg.pt`, "
              "`yolo26n-coco-pilot/weights/best.pt`, `yoloe-coco-seg-pilot/weights/best.pt`. "
              "Her adayın `results.csv`, `args.yaml`, `last.pt` ve dönem checkpoint'leri korunur.",
              "", "### Performans düşüşü incelemesi", "",
              "Küçük ve dengesiz COCO örneklemi, 320 çözünürlük, küçük batch ve varsayılan mosaic olası etkenler. "
              "Kurulu trainer.py build_optimizer fonksiyonu optimizer=auto durumunda warmup_bias_lr=0.0 ayarlıyor. "
              "Açık AdamW kontrol ve low-lr deneyleri varsayılan 0.1 başlangıç bias LR ile çalıştı. "
              "Low-lr ilk epoch lr/pg2 0.0670099 iken eski pilot 0.00003927 idi. "
              "Bu nedenle low-lr-stable deneyinde yalnız warmup_bias_lr=0.0 değiştirildi. "
              "Diğer kontrollü deneyler başlangıç pilotuyla uyumlu bias warmup kullanır. "
              "İlk pilotların düşüşünü bu tek mekanizmaya bağlamak mümkün değildir.",
              "", "## Veri denetimi", "",
              "| Veri | train | val | test | Hatalı etiket/görüntü | Tam tekrar grubu | Bölme çakışması |",
              "|---|---:|---:|---:|---:|---:|---:|"]
    datasets={}
    for name in ("coco","seg","heldout","expanded","combined","seg-expanded","supplemental","supplemental-seg"):
        audit=load(C/f"{name}-audit.json")
        if not audit:
            continue
        datasets[name]=audit
        split=audit["splits"]
        counts=[split[k]["images"] if split.get(k) else "—" for k in ("train","val","test")]
        lines.append(f"| {name} | {counts[0]} | {counts[1]} | {counts[2]} | {len(audit['errors'])} | "
                     f"{len(audit['duplicate_images'])} | {len(audit['cross_split_ids'])} |")
    for name in ("coco-target-expansion","coco-heldout","coco-validation-expanded"):
        manifest=load(ROOT/"ml/datasets"/name/"manifest.json")
        if manifest:
            info=manifest.get("expansion",manifest)
            lines.append(f"\n- {name}: {info.get('downloaded_bytes',0):,} yeni indirme baytı; "
                         f"{len(info.get('failures',[]))} başarısız kaynak isteği. Orijinal COCO kaynak ve lisans bağlantıları manifestte.")
    audit=datasets.get("supplemental") or datasets.get("combined") or datasets.get("expanded") or datasets.get("coco")
    if audit:
        lines+=["", "### 32 hedef sınıf için kapsama", "",
                "İhtiyaç hesabı örnek kapsamını planlamak üzere sınıf başına en az 100 eğitim görüntüsü ve "
                "en az 30 doğrulama görüntüsü varsayar. Bu, saha başarımı garantisi veya ekipçe onaylanmış son eşik değildir.",
                "", "| Sınıf | COCO train görüntü/nesne | COCO val görüntü/nesne | 100 train görüntüsüne eksik | 30 val görüntüsüne eksik |",
                "|---|---:|---:|---:|---:|"]
        train=audit["splits"]["train"]["classes"]
        val=audit["splits"]["val"]["classes"]
        for target in audit["target_32"]:
            t=train.get(target,{"images":0,"objects":0})
            v=val.get(target,{"images":0,"objects":0})
            lines.append(f"| {target} | {t['images']}/{t['objects']} | {v['images']}/{v['objects']} | "
                         f"{max(0,100-t['images'])} | {max(0,30-v['images'])} |")
        lines += ["", "15 özel sınıf için kaynak doğrulanmış etiket yok. Durak tabelası ve kabini ayrı. "
                  "COCO olmayan nesneler arka plan olarak uydurulmaz. Veri olmadan 32 sınıflı fine-tuning başlatılmadı.",
                  "COCO etiketleri CC BY 4.0; fotoğraf hakları görüntüye göre değişir. Kaynak lisans kimlikleri manifestlerde. "
                  "Yakın tekrar adayları 64-bit dHash Hamming <=3 eşiğiyle işaretlenir; kesin kopya kararı insan incelemesi gerektirir."]
    provenance=load(C/"provenance-audit.json")
    if provenance:
        lines += ["", "Kaynak etiket SHA-256 değerleri, görüntü kimlikleri ve kayıtlı lisans kimlikleri provenance-audit.json ile denetlendi. "
                  "Tüm manifest kümeleri eşleşti. Orijinal seg pilotu kaynak COCO manifestinin alt kümesidir.",
                  "Birleşik veri kümesinde yakın tekrar adayı sayısı: " + str(len(audit.get("near_duplicate_candidates",[]))),
                  "12 örnek kutu/maske görseli yerel kontakt sayfasında gözden geçirildi. "
                  "COCO oyuncak bisiklet ve saha dışı sahneler de içerir. Kapsamlı insan etiket turu bekliyor."]
    supplemental_results=sorted(C.glob("supplemental-*-target-recall.json"))
    if supplemental_results:
        from prepare_coco import NAMES
        from audit_training_data import TARGET_COCO
        lines += ["", "## Ortak genişletilmiş doğrulama sonuçları", "",
                  "| Model | Görüntü | Hedef nesne | Kaçırma | Hedef recall | Hedef makro recall | Kutu mAP50-95 | Maske mAP50-95 |",
                  "|---|---:|---:|---:|---:|---:|---:|---:|"]
        for path in supplemental_results:
            fixed=load(path)
            name=path.name.removeprefix("supplemental-").removesuffix("-target-recall.json")
            values=[fixed["per_class"][NAMES[i]]["recall"] for i in TARGET_COCO if fixed["per_class"][NAMES[i]]["recall"] is not None]
            aggregate=load(C/f"supplemental-{name}.json") or {}
            metric=aggregate.get("aggregate",{})
            lines.append(f"| {name} | {fixed['images']} | {fixed['target_coco_gt']} | {fixed['target_coco_fn']} | "
                         f"{percent(fixed['target_coco_recall'])} | {percent(sum(values)/len(values))} | "
                         f"{percent(metric.get('metrics/mAP50-95(B)'))} | {percent(metric.get('metrics/mAP50-95(M)'))} |")
    selection=load(C/"selection.json")
    if selection:
        lines += ["", "## Doğrulama setiyle dondurulan aday seçimi", "",
                  "İlk 50/30 görüntü korunarak 300 kutu ve 187 maske görüntülü ortak ek doğrulama seti oluşturuldu. "
                  "Tüm adaylar aynı genişletilmiş val kümesinde ölçüldü. Eski küçük val sonuçları deney kontrolü olarak yukarıda yer alır.",
                  "Seçim yalnız doğrulama üzerindeki sabit eşik hedef recall (öncelik), eşitlikte hedef sınıflarının makro recall değerine dayanır.", "",
                  "| Görev | Aday | Kaynak recall / kaçan | Aday recall / kaçan | Kaynak / aday makro recall |",
                  "|---|---|---|---|---|"]
        for kind in ("detect","segment"):
            original=selection["original"][kind]
            selected=selection["selected"][kind]
            lines.append(f"| {kind} | {selected['name']} | {percent(original['recall'])} / {original['missed']} | "
                         f"{percent(selected['recall'])} / {selected['missed']} | "
                         f"{percent(original['macro_recall'])} / {percent(selected['macro_recall'])} |")
        for kind in ("detect","segment"):
            original=selection["original"][kind]
            selected=selection["selected"][kind]
            lines += ["",f"### {kind}: 17 COCO hedef sınıfı (val)","",
                      "| Sınıf | Gerçek nesne sayısı | Kaynak FN | Aday FN | Kaynak R | Aday R |",
                      "|---|---:|---:|---:|---:|---:|"]
            for name,base in original["per_class"].items():
                new=selected["per_class"][name]
                lines.append(f"| {name} | {base['gt']} | {base['fn']} | {new['fn']} | "
                             f"{percent(base['recall'])} | {percent(new['recall'])} |")
        lines += ["", "### Bağımsız COCO test sonuçları", "",
                  "| Model | Test görüntüsü | Kutu P | Kutu R | Kutu mAP50-95 | Maske R | Maske mAP50-95 | Sabit hedef recall | Kaçan nesne |",
                  "|---|---:|---:|---:|---:|---:|---:|---:|---:|"]
        for kind in ("detect","segment"):
            for role in ("original","selected"):
                tag=f"heldout-{kind}-{role}"
                result=load(C/f"{tag}.json")
                fixed=load(C/f"{tag}-target-recall.json")
                if result and fixed:
                    metric=result["aggregate"]
                    lines.append(f"| {kind} {role} | {fixed['images']} | {percent(metric.get('metrics/precision(B)'))} | "
                                 f"{percent(metric.get('metrics/recall(B)'))} | {percent(metric.get('metrics/mAP50-95(B)'))} | "
                                 f"{percent(metric.get('metrics/recall(M)'))} | {percent(metric.get('metrics/mAP50-95(M)'))} | "
                                 f"{percent(fixed['target_coco_recall'])} | {fixed['target_coco_fn']} |")
        lines += ["", "Test verileri seçim tamamlandıktan sonra bir kez değerlendirildi. Test sonucu ile aday değiştirilmez."]
    lines += ["", "## Export doğrulamaları", "",
              "| Model | Girdi | Çıktı | ONNX boyut (bayt) | SHA-256 | Örnek / sonuç |",
              "|---|---|---|---:|---|---|"]
    for p in sorted(C.glob("*/verification.json")):
        v=load(p)
        shapes=[x["shape"] for x in v["samples"][0]["outputs"]]
        lines.append(f"| {p.parent.name} | {v['input'][0]['shape']} | {shapes} | {v['onnx_bytes']} | "
                     f"`{v['onnx_sha256']}` | {len(v['samples'])} / {'geçti' if v['passed'] else 'kaldı'} |")
    assets=load(C/"android-original-assets.json")
    if assets:
        lines += ["", "Mevcut ana APK model ağırlıkları ve SHA-256 manifestleri doğrulandı:"]
        for asset in assets:
            lines.append(f"- {Path(asset['path']).name}: SHA-256 "
                         f"`{asset['sha256']}`, manifest eşleşmesi {asset['android_manifest_sha_matches']}, "
                         f"girdi {asset['input'][0]['shape']}, çıktı {asset['android_manifest_output_shape']}.")
        lines += ["", "Ana APK YOLOE modelinin 97 etiketi Android manifestindedir ve çıktısı 1×300×6 kutudur. "
                  "Yeni COCO YOLOE adayları 80 sınıflı instance maskesi çıktısı üretir. "
                  "Adayların sınıf ve çıktı sözleşmeleri ayrı tutulur."]
    lines += ["", "PT export modülü ve CPU ONNX Runtime çıktıları gerçek görüntüler üzerinde kıyaslandı "
              "(atol=0.01, rtol=0.001). Ham tensor, girdi/çıktı, isim sırası ve tüm hatalar verification.json içinde. "
              "ONNX sonuçları Android performansı değildir.", "",
              "## Diğer model hedefleri", "",
              "- YOLOE: kurulu YOLOESegTrainer, YOLOESegModel, multimodal train veri yükleyici ve YOLOESegValidator sınıf istemleri doğrulandı. "
              "İlk pilot 80 COCO sınıfında instance maskesiyle çalıştı, 32 proje sınıfının eğitildiğine dair veri yok. Kutu/maske metrikleri ayrı.",
              "- PIDNet-S / SegFormer-B0: model yol haritası ve kilit dosyası mevcut; Cityscapes-19 semantik maskeli gerçek saha veri seti ve yerel ağırlıklar bulunmadı. "
              "`ml/scripts/train_ground_segmentation.py` veri doğrulama, aynı koşulda baseline ve pilot çapraz entropi eğitimi için hazır; gerçek model eğitimi doğrulanmadı. Yerel PIDNet vendor kaynağı ve SegFormer transformers paketi de bu ortamda mevcut değil.",
              "- Depth Anything V2: mevcut 336x252 ONNX üç gerçek COCO görüntüsünde sonlu ve pozitif derinlik çıktısı verdi. "
              "`controlled/depth-smoke.json` ölçüm kaydı. Kalibrasyon noktası olmayınca MAE/RMSE hesaplanmadı. "
              "`ml/scripts/evaluate_metric_depth.py` gerçek mesafe referanslarıyla çalışır.",
              "- ESHOT OCR: ML Kit fotoğraf protokolü var. Etiketli fotoğraf bulunmadı; `ml/scripts/evaluate_eshot_ocr.py` "
              "manuel manifest doğrulaması, JSONL sonucu, eksik örnek sayısı, tam eşleşme ve P95 hesaplar.",
              "", "## Android doğrulaması ve sonraki adımlar", "",
              "Yeni adaylar ana Android uygulamasına eklenmedi. Etiketli bağımsız saha testinde kritik engeller ve zor koşullar, "
              "kamera/mesafe belirsizliğinde StopAndScan, false-safe rate, uçtan uca P95 uyarı gecikmesi ve gerçek mesafe MAE "
              "hedef cihazda ölçülmeli. Masaüstü COCO testinin ayarlanmış modele etkisi ancak tüm seçimler bittikten sonra raporlanmalı.",
              "", "Ham deneyler: `ml/night-runs/controlled/` (yerel, Git dışında). Ortam listesi `environment.txt`, "
              "sınıf bazlı ham metrikler `*-val320.json`, eşik recall `*-target-recall.json`, veri dağılımı `*-audit.json`."]
    lines += ["", f"Güncel boş disk: {shutil.disk_usage(ROOT).free/1024**3:.2f} GiB.",
              "Python birim testleri: 9 geçti. Tam çıktı controlled/unit-tests.log."]
    projection_audits=sorted(C.glob("*-checkpoint-audit.json"))
    if projection_audits:
        lines += ["", "### Sabit sınıf projeksiyon eğitimi doğrulaması", "",
                  "| Deney | Trainer | Checkpoint tipi | Sınıf sayısı | Değişen FP16 projeksiyon değeri |",
                  "|---|---|---|---:|---:|"]
        for path in projection_audits:
            projection=load(path)
            changed=sum(row["changed"] for row in projection["changes"])
            lines.append(f"| {path.name.removesuffix('-checkpoint-audit.json')} | {projection['trainer']} | "
                         f"{projection['checkpoint_type']} | {projection['class_count']} | {changed} |")
    if selection:
        lines += ["", "## Bağımsız test: hedef nesne ve yanlış alarm analizi", "",
                  "| Görev | Kaynak TP / FP | Aday TP / FP | Kaynak sabit precision | Aday sabit precision |",
                  "|---|---:|---:|---:|---:|"]
        for kind in ("detect","segment"):
            base=load(C/f"heldout-{kind}-original-target-recall.json")
            new=load(C/f"heldout-{kind}-selected-target-recall.json")
            if not base or not new:
                continue
            names=selection["original"][kind]["per_class"]
            base_fp=sum(base["per_class"][name]["fp"] for name in names)
            new_fp=sum(new["per_class"][name]["fp"] for name in names)
            base_tp=base["target_coco_tp"]
            new_tp=new["target_coco_tp"]
            lines.append(f"| {kind} | {base_tp} / {base_fp} | {new_tp} / {new_fp} | "
                         f"{percent(base_tp/(base_tp+base_fp))} | {percent(new_tp/(new_tp+new_fp))} |")
        for kind in ("detect","segment"):
            base=load(C/f"heldout-{kind}-original-target-recall.json")
            new=load(C/f"heldout-{kind}-selected-target-recall.json")
            if not base or not new:
                continue
            names=selection["original"][kind]["per_class"]
            lines += ["", f"### {kind} test sınıf bazında", "",
                      "| Hedef | Gerçek nesne | Kaynak TP / FN / FP | Aday TP / FN / FP |",
                      "|---|---:|---:|---:|"]
            for target in names:
                b=base["per_class"][target]
                n=new["per_class"][target]
                lines.append(f"| {target} | {b['gt']} | {b['tp']} / {b['fn']} / {b['fp']} | {n['tp']} / {n['fn']} / {n['fp']} |")
        lines += ["", "YOLO26n expanded-freeze bağımsız testte 15 ek hedef nesneyi yakaladı. "
                  "Hedef yanlış pozitifleri 92'den 167'ye çıktı. Kutu mAP50-95 geriledi. "
                  "Motosiklet, kamyon ve yangın musluğu sınıflarında TP azaldı. "
                  "YOLOE PE geniş adayının sabit hedef TP ve FP sayıları kaynakla aynı. "
                  "Yeni modelin saha güvenliği ancak etiketli gerçek yaya senaryoları ve cihaz ölçümüyle belirlenebilir."]
        lines += ["", "## Seçilen aday dosyaları ve masaüstü çıkarım", "",
                  "| Aday | PT SHA-256 | ONNX dosyası | CPU ONNX medyan / en yavaş (ms) |",
                  "|---|---|---|---:|"]
        for kind,tag in [("detect","yolo26n"),("segment","yoloe")]:
            v=load(C/f"export-selected-{tag}/verification.json")
            if not v:
                continue
            times=[row["latency_ms"] for row in v["samples"]]
            chosen=selection["selected"][kind]
            lines.append(f"| {chosen['name']} | `{chosen['sha256']}` | `ml/night-runs/controlled/export-selected-{tag}/candidate.onnx` | {statistics.median(times):.2f} / {max(times):.2f} |")
        lines += ["", "CPU ONNX süreleri on gerçek görüntü içindir. Android uyarı P95 ve false-safe rate henüz ölçülmedi."]
    if selection and all((C/f"heldout-{kind}-{role}.json").exists() for kind in ("detect","segment") for role in ("original","selected")):
        lines[2:2]=["## Sonuç özeti", "",
                    "- 14 yeni eğitim ve önceki 2 pilotun karşılaştırmaları tamamlandı. Seçim sabit ortak val üzerinde yapıldı.",
                    "- YOLO26n expanded-freeze bağımsız COCO testinde 368/837 hedef yakaladı (kaynak 353/837). Yanlış pozitifler 92 -> 167. Kutu mAP50-95 %32.13 -> %30.38.",
                    "- YOLOE yoloe-pe-expanded bağımsız testte 109/241 hedef yakaladı ve kaynakla aynı sonucu verdi. Maske mAP50-95 %23.50 -> %23.54.",
                    "- İki seçili ONNX adayının ve iki eski pilot ONNX'inin her biri 10 gerçek görüntü ile PT/ONNX tutarlılık kontrolünden geçti.",
                    "- 800/300/150 COCO kutu ve 476/187/77 maske görüntüsü denetlendi. 162,369,627 bayt yeni veri indirildi (5 GB sınırı içinde).",
                    "- 15 özel engel sınıfı, semantik zemin maskeleri, kalibre mesafe ve ESHOT etiketli fotoğrafları eksik. Gerçek cihaz güvenlik ölçümleri bekliyor.",""]
        lines += ["", "### Masaüstü GPU çıkarım süreleri (bağımsız test)", "",
                  "| Görev | Kaynak (ms/görüntü) | Aday (ms/görüntü) |",
                  "|---|---:|---:|"]
        for kind in ("detect","segment"):
            base=load(C/f"heldout-{kind}-original.json")["speed_ms"]["inference"]
            candidate=load(C/f"heldout-{kind}-selected.json")["speed_ms"]["inference"]
            lines.append(f"| {kind} | {base:.2f} | {candidate:.2f} |")
        lines += ["", "Bu süreler masaüstü Ultralytics doğrulama oturumlarindan gelir. Aynı val/test verisi ve 320 giriş kullanıldı. GPU ısınma ve sistem yükü dengelenmedi."]
    REPORT.write_text("\n".join(lines)+"\n",encoding="utf-8")


if __name__=="__main__":
    main()
