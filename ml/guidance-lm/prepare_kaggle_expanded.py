"""Bind a Kaggle v3 notebook to the exact verified expanded dataset contents."""
import argparse
import hashlib
import json
from pathlib import Path

from expand_sanpo import POLICY
from rebuild_sanpo_labels import sha256


def build(data, output):
    template = Path(__file__).with_name("kaggle-yolo-sanpo-v2.ipynb")
    nb = json.loads(template.read_text(encoding="utf-8"))
    verification = json.loads((data / "audit/verification.json").read_text())
    if verification["status"] != "passed":
        raise ValueError("Dataset verification must pass first")
    summary = json.loads((data / "audit/expansion-summary.json").read_text())
    manifest = json.loads((data / "manifest.json").read_text())
    if manifest["label_policy"] != POLICY:
        raise ValueError("Expected v3 data")
    # Use the notebook's established, path-independent dataset hashing contract.
    env = dict(Path=Path, hashlib=hashlib)
    exec("".join(nb["cells"][2]["source"]), env)
    content_hash = env["dataset_sha256"](data)
    counts = verification["counts"]
    (data / "README.txt").write_text(
        "SANPO expanded six-class research dataset V3\n"
        + json.dumps(dict(counts=counts, sanpo_counts=summary["sanpo_counts"], classes=manifest["classes"],
                          dataset_sha256=content_hash, policy=POLICY), indent=2)
        + "\nNew SANPO additions are HUMAN_ANNOTATED; inherited V2 includes machine annotations. "
        "Ambiguous zero-ID target instances are excluded entirely. New frames with more than 1% unlabeled source pixels are excluded; "
        "this coverage heuristic does not guarantee complete/correct annotations. The inherited V2 data is not filtered by this new threshold. "
        "Source masks/URLs/hashes are recorded in audit files. "
        "All parent image/label bytes and the 92-image test are unchanged. frozen-v2-val.txt lists the original 255 validation images. "
        "Use expanded and frozen validation for reference/candidate comparisons; keep the test closed during selection. "
        "Start from yolo26n.pt; never resume V1/V2 last.pt on changed data. Only resume the same V3 run with matching kaggle-run.json.\n"
        "SANPO attribution: Sagar M. Waghmare et al., SANPO: A Scene Understanding Accessibility and Human Navigation Dataset, WACV 2025, pp. 7855-7864. "
        "https://github.com/google-research-datasets/sanpo_dataset . License CC BY 4.0: https://creativecommons.org/licenses/by/4.0/ . "
        "Changes: session/frame selection, panoptic-mask to six-class box conversion, JPEG quality 95 encoding, mixing with inherited sources. "
        "COCO/WOTR/ROD provenance and license records remain in base-source-manifest.json; this package is prepared for private research use. "
        "Pretrained Ultralytics model distribution terms still apply.\n"
        "Programmatic full-data verification and sampled visual review do not mean exhaustive human correction. "
        "No Kaggle GPU training or Android false-safe/P95 validation has been completed by this preparation.\n", encoding="utf-8")

    def source(index):
        return "".join(nb["cells"][index]["source"])

    def put(index, text):
        nb["cells"][index]["source"] = text.splitlines(keepends=True)
        if nb["cells"][index]["cell_type"] == "code":
            nb["cells"][index]["outputs"] = []
            nb["cells"][index]["execution_count"] = None

    put(0, """# Kaggle: genişletilmiş SANPO v3 — altı sınıf

1. GPU ve Internet açın. `sanpo-yolo-kaggle-v3.zip` dosyasını **private Dataset** olarak yükleyip Add Input ile ekleyin. ZIP veya açılmış klasör otomatik bulunur; gerekirse DATA_DIR ayarlayın.
2. Yeni koşu hazır YOLO26n ağırlığından **50 epoch, 640 px, batch 8, seed 42, patience 10** ile başlar. V1/V2 checkpoint'inden resume yapmayın. Değişen veri yüzünden yeni koşu gerekir.
3. Hücreleri sırayla çalıştırın. Önceki best.pt hem genişletilmiş val hem eski sabit val üzerinde ölçülür; yeni model aynı ayarlarla karşılaştırılır. Test varsayılan kapalıdır.
4. Kesintide yalnız bu **v3 koşusunun Output'unu** Add Input ile ekleyin; RESUME_CHECKPOINT alanına weights/last.pt yolunu yazın. Yanındaki kaggle-run.json zorunludur ve veri hash'i aynı olmalıdır.
5. Oturumu kapatmadan Save Version ile **mevcut çıktıları** koruyun; last.pt, best.pt, results.csv, args.yaml ve kaggle-run.json indirin. Save & Run All ikinci bir eğitim başlatabilir.

""" + f"SANPO: {summary['sanpo_counts']['train']} eğitim / {summary['sanpo_counts']['val']} doğrulama. Birleşik veri: {counts}. Yeni SANPO kareleri yalnız HUMAN_ANNOTATED. Eski V2 kareleri ve test dosyaları korunur.\n\n" +
        "Yeni karelerde %1 üzeri etiketlenmemiş maske alanı dışlanır; V2 mirası bu yeni eşikten geçirilmez. Programatik maske/etiket denetimi ve örneklem görsel incelemesi, tüm kutuların insanlar tarafından doğrulandığı anlamına gelmez. Bu altı sınıflı araştırma modelidir; 32 hedef sınıfı kapsamaz. Android false-safe rate ve P95 henüz ölçülmedi. Veri/kaynak lisansları paket içindedir; public yayın öncesi tüm kaynakların koşullarını kontrol edin.\n")
    text = source(1).replace("sanpo-yolo-v2", "sanpo-yolo-v3").replace("sanpo-yolo-kaggle-v2.zip", "sanpo-yolo-kaggle-v3.zip").replace("sanpo-yolo-v2", "sanpo-yolo-v3").replace("pilot-label-v2", "expanded-human-v3")
    put(1, text)
    text = source(3).replace("sanpo-six-v2-exclude-zero-id-pole-tree", POLICY).replace("Bu notebook v2 veri paketi gerektirir.", "Bu notebook genişletilmiş v3 veri paketi gerektirir.")
    text = text.replace("assert counts == {'train': 785, 'val': 255, 'test': 92}, counts", f"assert counts == {counts!r}, counts")
    text = text.replace("data_hash = dataset_sha256(ROOT)", f"data_hash = dataset_sha256(ROOT)\nassert data_hash == {content_hash!r}, 'Veri içeriği doğrulanmış v3 paketinden farklı.'")
    text += f"\nassert sha256(ROOT / 'frozen-v2-val.txt') == {sha256(data / 'frozen-v2-val.txt')!r}, 'Sabit val listesi değişmiş.'\nassert sha256(ROOT / 'reference/previous-best.pt') == {sha256(data / 'reference/previous-best.pt')!r}, 'Referans ağırlığı değişmiş.'\n"
    text = text.replace("if metadata_path.is_file():", "if resume_source and not metadata_path.is_file():\n    raise ValueError('V3 resume için aynı koşunun kaggle-run.json dosyası zorunlu; önceki Output klasörünü ekleyin.')\nif metadata_path.is_file():")
    text += "\n# Eski val listesi değişmez; doğrudan V2 karşılaştırması ayrı raporlanır.\nfrozen_config = ROOT / 'frozen-v2.yaml'\nfrozen_config.write_text(config.read_text().replace('val: images/val', 'val: ' + json.dumps(str(ROOT / 'frozen-v2-val.txt'))))\n"
    put(3, text)
    put(4, """# Eğitimden önce referans ölçümü: test kullanılmaz.
import pandas as pd
reference = ROOT / 'reference' / 'previous-best.pt'
reference_tables = {}
for scope, cfg in [('expanded', config), ('frozen-v2', frozen_config)]:
    metrics = YOLO(str(reference)).val(
        data=str(cfg), split='val', imgsz=640, batch=8, device=0, workers=2,
        conf=0.001, plots=True, project=str(RUN.parent), name=f'reference-v3-{scope}-val', exist_ok=True)
    table = pd.DataFrame(metrics.summary())
    table.to_csv(Path(metrics.save_dir) / 'class-results.csv', index=False)
    reference_tables[scope] = table
    print('Referans:', scope)
    display(table)
""")
    text = source(5).replace("epochs=20", "epochs=50").replace("patience=5", "patience=10")
    text = text.replace("'archive_sha256': archive_hash", "'dataset_policy': manifest['label_policy'], 'seed': 42, 'planned_epochs': 50,\n    'reference_checkpoint_sha256': sha256(ROOT / 'reference/previous-best.pt'),\n    'archive_sha256': archive_hash")
    text = text.replace("'source_checkpoint_sha256': resume_hash or sha256(ROOT / 'yolo26n.pt'),",
                        "'source_checkpoint_sha256': resume_hash or sha256(ROOT / 'yolo26n.pt'),\n    'initial_checkpoint_sha256': sha256(ROOT / 'yolo26n.pt'), 'resume_checkpoint_sha256': resume_hash,")
    put(5, text)
    put(6, """# Aday ve referans aynı iki val kapsamı üzerinde karşılaştırılır.
for scope, cfg in [('expanded', config), ('frozen-v2', frozen_config)]:
    metrics = YOLO(str(RUN / 'weights' / 'best.pt')).val(
        data=str(cfg), split='val', imgsz=640, batch=8, device=0, workers=2,
        conf=0.001, plots=True, project=str(RUN.parent), name=f'candidate-v3-{scope}-val', exist_ok=True)
    table = pd.DataFrame(metrics.summary())
    table.to_csv(Path(metrics.save_dir) / 'class-results.csv', index=False)
    combined = pd.concat([reference_tables[scope].assign(model='previous'), table.assign(model='candidate')])
    combined.to_csv(RUN / f'comparison-{scope}-val.csv', index=False)
    print('Aday/referans:', scope)
    display(combined)
""")
    for i, cell in enumerate(nb["cells"]):
        if cell["cell_type"] == "code":
            compile("".join(cell["source"]), f"cell-{i}", "exec")
    output.write_text(json.dumps(nb, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps(dict(notebook=str(output), dataset_sha256=content_hash, counts=counts), indent=2))
    return nb


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", type=Path, required=True)
    parser.add_argument("--output", type=Path, default=Path(__file__).with_name("kaggle-yolo-sanpo-v3.ipynb"))
    args = parser.parse_args()
    build(args.data, args.output)
