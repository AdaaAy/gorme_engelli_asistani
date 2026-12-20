"""Controlled, sequential COCO experiments. Existing runs are never overwritten."""
import argparse
import hashlib
import json
import re
import shutil
import subprocess
import time
from pathlib import Path

import torch
import yaml
from ultralytics import YOLO, YOLOE
from ultralytics.engine.model import Model
from ultralytics.models.yolo.segment import SegmentationValidator
from ultralytics.models.yolo.yoloe import YOLOEPESegTrainer

ROOT = Path(__file__).resolve().parents[1] / "night-runs"
DATA = ROOT.parents[2] / "bitirme_projesi/ml/datasets/coco-pilot/dataset.yaml"
OUTPUT = ROOT / "controlled"
SEED = 42

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def dataset_snapshot(config):
    spec=yaml.safe_load(config.read_text(encoding="utf-8"))
    root=Path(spec["path"])
    rows=[]
    for split in ("train","val"):
        images=root/spec[split]
        labels=images.parent.parent/"labels"/images.name
        for image in sorted(images.glob("*.jpg")):
            label=labels/f"{image.stem}.txt"
            rows.append({"split":split,"image":str(image),"image_sha256":digest(image),
                         "label":str(label),"label_sha256":digest(label)})
    manifest=root/"manifest.json"
    return {"config":str(config),"config_sha256":digest(config),"manifest":str(manifest) if manifest.exists() else None,
            "manifest_sha256":digest(manifest) if manifest.exists() else None,"rows":rows}


def write_json(path, data):
    path.write_text(json.dumps(data, indent=2, default=float), encoding="utf-8")

def evaluate(weights, data, name, model_class, batch=2, split="val"):
    model = model_class(str(weights))
    options=dict(data=str(data), imgsz=320, batch=batch, device=0, split=split,
                 workers=0, seed=SEED, project=str(OUTPUT), name=name, exist_ok=False, plots=True)
    if model_class is YOLOE and model.model.model[-1].is_fused:
        # YOLOE.val supplies prompt-specific kwargs; fused PE models use the ordinary segmentation validator.
        result = Model.val(model, validator=SegmentationValidator, **options)
    else:
        result = model.val(**options)
    values = {"aggregate": result.results_dict, "checkpoint_classes": model.names,
              "evaluation_classes": yaml.safe_load(data.read_text(encoding="utf-8"))["names"],
              "split": split, "source_sha256": digest(weights),
              "speed_ms": result.speed}
    for key in ("box", "seg"):
        if hasattr(result, key):
            metric = getattr(result, key)
            values[key] = {str(int(index)): {"precision": float(metric.p[i]),
                          "recall": float(metric.r[i]), "ap50": float(metric.ap50[i]),
                          "ap50_95": float(metric.ap[i])}
                          for i, index in enumerate(metric.ap_class_index)}
    write_json(OUTPUT / f"{name}.json", values)

def run_experiment(name, overrides, segment=False, resume=False):
    directory = OUTPUT / name
    if directory.exists() and not resume:
        print(f"Existing run preserved: {directory}", flush=True)
        return
    if resume and not (directory / "weights/last.pt").is_file():
        raise RuntimeError("No last checkpoint to resume")
    if shutil.disk_usage(ROOT).free < 15 * 1024**3:
        raise RuntimeError("Less than 15 GiB free disk")
    memory = subprocess.check_output(["nvidia-smi", "--query-gpu=memory.free", "--format=csv,noheader,nounits"], text=True)
    if int(memory.strip().splitlines()[0]) < 3500:
        raise RuntimeError("Insufficient free VRAM or another GPU process")
    model_type = YOLOE if segment else YOLO
    source = ROOT / ("yoloe-26n-seg.pt" if segment else "yolo26n.pt")
    data = ROOT / "coco-seg-pilot/dataset.yaml" if segment else DATA
    if name in {"yoloe-expanded-low-lr", "yoloe-pe-expanded"}:
        data = ROOT.parent / "datasets/coco-seg-expanded/dataset.yaml"
        if not data.is_file():
            raise RuntimeError("Expanded segmentation dataset unavailable")
    if name.startswith("expanded"):
        data = ROOT.parent / "datasets/coco-target-expansion/dataset.yaml"
        if not data.is_file():
            raise RuntimeError("Expanded dataset unavailable")
    params = dict(data=str(data), imgsz=320, batch=1 if segment else 2,
                  device=0, workers=0, project=str(OUTPUT), name=name,
                  seed=SEED, epochs=10 if segment else 20, patience=5,
                  save_period=5, exist_ok=False, amp=False, optimizer="AdamW",
                  lr0=0.000119, momentum=0.9)
    params.update(overrides)
    linear_probe = name.startswith("yoloe-pe")
    projection_only = linear_probe or name == "expanded-head-only"
    model = None
    if projection_only:
        model = model_type(str(source))
        head_index = len(model.model.model) - 1
        head = model.model.model[-1]
        freeze = list(range(head_index))
        for child, _ in head.named_children():
            if child in ("cv3", "one2one_cv3"):
                freeze.extend(f"{head_index}.{child}.{scale}.{layer}" for scale in range(3) for layer in (0, 1))
            else:
                freeze.append(f"{head_index}.{child}")
        params["freeze"] = freeze
    manifest = {"source": str(source), "source_sha256": digest(source), "params": params,
                "dataset_sha256": digest(data), "status": "running", "start": time.time()}
    manifest_path = OUTPUT / f"{name}-manifest.json"
    snapshot_path=OUTPUT/f"{name}-dataset-snapshot.json"
    snapshot=dataset_snapshot(data)
    if not snapshot_path.exists():
        write_json(snapshot_path,snapshot)
    elif json.loads(snapshot_path.read_text(encoding="utf-8")) != snapshot:
        raise RuntimeError("Dataset changed since earlier stage; cannot resume")
    manifest["dataset_snapshot"]=str(snapshot_path)
    manifest["dataset_snapshot_sha256"]=digest(snapshot_path)
    if resume:
        previous = json.loads(manifest_path.read_text())
        if previous["status"] == "complete":
            raise RuntimeError("Completed experiment must be preserved")
        last = directory / "weights/last.pt"
        checkpoint = torch.load(last, map_location="cpu", weights_only=False)
        if checkpoint.get("optimizer") is None or checkpoint.get("epoch", -1) < 0:
            raise RuntimeError("Checkpoint has no resumable optimizer state")
        manifest["resume_source"] = str(last)
        manifest["previous_attempt"] = previous
    write_json(manifest_path, manifest)
    try:
        model = model_type(str(directory / "weights/last.pt" if resume else source)) if resume or model is None else model
        trainer = YOLOEPESegTrainer if linear_probe else None
        if projection_only:
            def verify_projection_only(trainer):
                trainable = [name for name, parameter in trainer.model.named_parameters() if parameter.requires_grad]
                pattern = rf"model\.{head_index}\.(?:cv3|one2one_cv3)\.[0-2]\.2\.(?:weight|bias)"
                if not trainable or any(not re.fullmatch(pattern, name) for name in trainable):
                    raise RuntimeError(f"Unexpected trainable parameters in projection-only experiment: {trainable}")
                manifest["trainable_parameters"] = trainable
                write_json(manifest_path, manifest)
            model.add_callback("on_pretrain_routine_end", verify_projection_only)
        if resume:
            model.train(trainer=trainer,resume=True)
        else:
            model.train(trainer=trainer,**params)
        best = directory / "weights/best.pt"
        manifest["trainer"] = type(model.trainer).__name__
        manifest["checkpoint_model"] = type(model.model).__name__
        evaluate(best, data, name + "-val320", model_type, params["batch"])
        manifest.update(status="complete", best=str(best), best_sha256=digest(best))
    except Exception as error:
        manifest.update(status="failed", error=repr(error))
        raise
    finally:
        manifest["seconds"] = time.time() - manifest["start"]
        write_json(manifest_path, manifest)
        torch.cuda.empty_cache()

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("stage", choices=["references", "control", "low-lr", "low-lr-stable", "freeze", "augmentation",
                                         "imbalance", "resolution", "yoloe-low-lr", "expanded-low-lr", "expanded-freeze", "yoloe-expanded-low-lr", "yoloe-pe", "yoloe-pe-expanded", "expanded-head-only"])
    parser.add_argument("--resume", action="store_true")
    args = parser.parse_args()
    OUTPUT.mkdir(exist_ok=True)
    trials = {
        "control": {},
        "low-lr": {"lr0": 0.00003},
        "low-lr-stable": {"lr0": 0.00003, "warmup_bias_lr": 0.0},
        "freeze": {"freeze": 10, "warmup_bias_lr": 0.0},
        "augmentation": {"mosaic": 0.0, "warmup_bias_lr": 0.0},
        "imbalance": {"cls_pw": 0.5, "warmup_bias_lr": 0.0},
        "resolution": {"imgsz": 416, "warmup_bias_lr": 0.0},
        "yoloe-low-lr": {"lr0": 0.00003, "warmup_bias_lr": 0.0},
        "expanded-low-lr": {"lr0": 0.00003, "warmup_bias_lr": 0.0},
        "expanded-freeze": {"lr0": 0.00003, "freeze": 10, "warmup_bias_lr": 0.0},
        "yoloe-expanded-low-lr": {"lr0": 0.00003, "epochs": 10, "warmup_bias_lr": 0.0},
        "expanded-head-only": {"lr0": 0.00003, "warmup_bias_lr": 0.0},
        "yoloe-pe": {"lr0": 0.00003, "epochs": 10, "warmup_bias_lr": 0.0},
        "yoloe-pe-expanded": {"lr0": 0.00003, "epochs": 10, "warmup_bias_lr": 0.0},
    }
    if args.stage == "references":
        for name, source, data, model, batch in [
            ("original-yolo26n", ROOT / "yolo26n.pt", DATA, YOLO, 2),
            ("pilot-yolo26n", ROOT / "yolo26n-coco-pilot/weights/best.pt", DATA, YOLO, 2),
            ("original-yoloe", ROOT / "yoloe-26n-seg.pt", ROOT / "coco-seg-pilot/dataset.yaml", YOLOE, 1),
            ("pilot-yoloe", ROOT / "yoloe-coco-seg-pilot/weights/best.pt", ROOT / "coco-seg-pilot/dataset.yaml", YOLOE, 1),
        ]:
            if not (OUTPUT / f"{name}.json").exists():
                evaluate(source, data, name, model, batch)
        return
    run_experiment(args.stage, trials[args.stage], args.stage.startswith("yoloe"), args.resume)

if __name__ == "__main__":
    main()
