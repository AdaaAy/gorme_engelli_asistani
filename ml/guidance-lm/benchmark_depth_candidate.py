"""Evaluate a YOLO depth candidate against the frozen SANPO ZED references."""
import argparse
import gzip
import json
import time
from pathlib import Path
import numpy as np
from PIL import Image
from ultralytics import YOLO
from compare_sanpo_depth import accumulator, accumulate, metrics
from evaluate_independent import read, write, digest

def run(args):
    args.output.mkdir(parents=True, exist_ok=False)
    model = YOLO(str(args.weights.resolve()))
    rows = read(args.data / "sanpo-manifest.json")
    stats = {name: accumulator() for name in ("all", "0-2m", "2-4m")}
    records = []
    for row in rows:
        raw = np.frombuffer(gzip.decompress((args.reference / (row["id"] + ".float16.gz")).read_bytes()), dtype="<f2")
        h, w = map(int, raw[:2])
        ref = raw[2:].reshape(h, w).astype(np.float32)
        start = time.perf_counter()
        result = model.predict(str(args.data / row["path"]), device=0, imgsz=768, verbose=False)[0]
        depth = result.depth.data.cpu().numpy().astype(np.float32)
        if depth.shape != ref.shape:
            raise ValueError("Reference alignment mismatch")
        ref = np.asarray(Image.fromarray(ref).resize((252,336), Image.Resampling.NEAREST))
        depth = np.asarray(Image.fromarray(depth).resize((252,336), Image.Resampling.BILINEAR))
        valid = np.isfinite(ref) & (ref > 0) & (ref < 80) & np.isfinite(depth) & (depth > 0)
        accumulate(stats["all"], depth[valid], ref[valid])
        for name, lo, hi in (("0-2m", 0, 2), ("2-4m", 2, 4)):
            mask = valid & (ref >= lo) & (ref < hi)
            accumulate(stats[name], depth[mask], ref[mask])
        records.append({"id": row["id"], "speed": result.speed, "total_ms": (time.perf_counter()-start)*1000})
        print(f'{len(records)}/50', flush=True)
    write(args.output / "evaluation.json", {"weights_sha256": digest(args.weights), "imgsz":768,
          "metrics": {key:metrics(value) for key,value in stats.items()}, "frames":records,
          "note":"Frozen SANPO test; no fitting or scale alignment. ZED sensor reference."})
    print(json.dumps({key:metrics(value) for key,value in stats.items()}, indent=2))

if __name__ == "__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    for name in ("data","reference","weights","output"):
        parser.add_argument("--"+name,type=Path,required=True)
    run(parser.parse_args())
