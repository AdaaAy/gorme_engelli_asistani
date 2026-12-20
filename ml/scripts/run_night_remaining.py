"""Run remaining independent training experiments sequentially, with per-run evidence."""
import argparse
import json
import shutil
import subprocess
import sys
import time
from pathlib import Path

SCRIPTS = Path(__file__).resolve().parent
ROOT = SCRIPTS.parents[1]
RUNS = ROOT/"ml/night-runs"
OUTPUT = RUNS/"controlled"
DATA = ROOT.parent / "bitirme_projesi/ml/datasets/coco-pilot/dataset.yaml"
SEG = RUNS/"coco-seg-pilot/dataset.yaml"
# Conservative estimates include validation and startup overhead based on observed pilot epoch times.
ESTIMATE = {
    "augmentation": 420, "imbalance": 420, "resolution": 600, "yoloe-low-lr": 420,
    "expanded-low-lr": 1500, "expanded-freeze": 1500, "yoloe-expanded-low-lr": 1500,
    "yoloe-pe": 420, "yoloe-pe-expanded": 1500, "expanded-head-only": 1500,
}


def record(message):
    line=f"{time.strftime('%Y-%m-%d %H:%M:%S')} {message}"
    print(line,flush=True)
    with (RUNS/"PROGRESS.md").open("a",encoding="utf-8") as stream:
        stream.write(f"\n- {line}\n")


def call(script, args, log):
    with log.open("x",encoding="utf-8") as output:
        return subprocess.run([sys.executable,"-B",str(SCRIPTS/script),*map(str,args)],cwd=ROOT,
                              stdout=output,stderr=subprocess.STDOUT).returncode


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--deadline",type=float,required=True)
    parser.add_argument("stages",nargs="+",choices=list(ESTIMATE))
    args=parser.parse_args()
    for stage in args.stages:
        if time.time()+ESTIMATE[stage]+120>args.deadline:
            record(f"{stage} zaman bütçesi nedeniyle başlatılmadı.")
            continue
        if shutil.disk_usage(ROOT).free<15*1024**3:
            record(f"{stage} için 15 GiB disk sınırı nedeniyle duruldu.")
            break
        manifest=OUTPUT/f"{stage}-manifest.json"
        if manifest.exists() or (OUTPUT/stage).exists():
            record(f"{stage} mevcut deney klasörü korunuyor.")
            continue
        free=int(subprocess.check_output(["nvidia-smi","--query-gpu=memory.free","--format=csv,noheader,nounits"],
                                         text=True).strip().splitlines()[0])
        if free<3500:
            record(f"{stage} GPU belleği dolu; eşzamanlı eğitim başlatılmadı.")
            break
        record(f"{stage} başladı. Tahmin {ESTIMATE[stage]} s.")
        returncode=call("controlled_training.py",[stage],OUTPUT/f"{stage}.log")
        result=OUTPUT/f"{stage}-val320.json"
        if returncode or not result.exists():
            record(f"{stage} başarısız (exit {returncode}), log korundu. Bağımsız sonraki aşamaya geçiliyor.")
            continue
        values=json.loads(result.read_text(encoding="utf-8"))["aggregate"]
        best=OUTPUT/stage/"weights/best.pt"
        recall_file=OUTPUT/f"{stage}-target-recall.json"
        seg=stage.startswith("yoloe")
        recall_args=[best,SEG if seg else DATA,recall_file]
        if seg:
            recall_args.append("--segment")
        code=call("evaluate_target_recall.py",recall_args,OUTPUT/f"{stage}-recall.log")
        recall=json.loads(recall_file.read_text(encoding="utf-8")) if not code and recall_file.exists() else {}
        info=json.loads(manifest.read_text(encoding="utf-8"))
        record(f"{stage} tamamlandı: {info.get('seconds',0):.2f} s, kutu R {values['metrics/recall(B)']:.5f}, "
               f"mAP50-95 {values['metrics/mAP50-95(B)']:.5f}, sabit hedef recall {recall.get('target_coco_recall')}, "
               f"kaçırma {recall.get('target_coco_fn')}, kaynak {best}.")
        subprocess.run([sys.executable,"-B",str(SCRIPTS/"report_night_training.py")],cwd=ROOT,check=True)
        time.sleep(3)


if __name__=="__main__":
    main()
