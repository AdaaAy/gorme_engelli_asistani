"""Package three PIDNet-S checkpoints from the project root without changing app assets."""
import json
import shutil
import zipfile
from pathlib import Path

import numpy as np
import torch
from torch import nn

import export_sanpo as app
from package_pp_vistas import Native, TO_SANPO, VISTAS, ToSanpo, agreement

OUT = Path("reports/pidnet-vistas57-v1")
BASELINE = Path("reports/vistas_portrait_57_41/baseline.json")
STAGES = [
    ("pidnet-vistas57", Path("reports/pidnet_vistas/boundary_city_60/inference_57.pt"), 57,
     "682305c67b4c45ee470364e918e79dc0d2870553f0cbf12cc65d150dae46b705"),
    ("pidnet-vistas57-sanpo05", Path("reports/sanpo_57_41_long25/pid57/epoch_05.pt"), 5,
     "23b4bfa1b4bc8a4779a202aa991a8b870169449a718320c614a3b83ba3e4c1cc"),
    ("pidnet-vistas57-sanpo05-portrait07", Path("reports/sanpo_portrait_v2_57_41/pid57/epoch_07.pt"), 7,
     "4e843133ea6e1281fcbd4bd1df185dbe8a304925ab5b2c7afe6bf6ca2e79fb3a"),
]


def load_net(ck, stage):
    cfg = ck["config"]
    if stage == 0:
        if cfg["classes"] != VISTAS or cfg["crop"] != 480:
            raise ValueError("Unexpected Vistas configuration")
    else:
        if (cfg["architecture"] != "PIDNet-S" or cfg["classes"] != app.CLASSES
                or cfg["size"] != list(app.SIZE) or cfg["manifest"] != app.MANIFEST
                or cfg["source_epoch"] != 57 or cfg["initial_sha"] != STAGES[stage-1][3]
                or ck["metrics"]["epoch"] != STAGES[stage][2]):
            raise ValueError("Unexpected SANPO checkpoint")
        if stage == 2 and (cfg["stage"] != "portrait_v2" or cfg["parent_epoch"] != 5
                           or cfg["parent_sha"] != STAGES[1][3]):
            raise ValueError("Unexpected portrait parent")
    net = app.PIDNet(planes=32, num_classes=len(cfg["classes"]), augment=False)
    net.load_state_dict(ck["model"], strict=True)
    return net.eval()


def validation(ck, stage):
    data = json.loads(BASELINE.read_bytes())
    base = data["results"]["pid57"]
    if (data["split"] != "val" or data["lut"] != TO_SANPO or data["classes"] != app.CLASSES
            or base["sha256"] != STAGES[0][3] or data["frames"] != 1870 or data["sessions"] != 23):
        raise ValueError("Unexpected baseline")
    if stage and ck["config"]["crop_digest"] != data["crop_digest"]:
        raise ValueError("Different validation crops")
    record = ck if stage else base
    m = np.asarray(record["confusion"], dtype=np.int64)
    if not np.array_equal(m.sum(1), np.asarray(base["confusion"]).sum(1)):
        raise ValueError("Different validation pixels")
    scores = dict(road_to_sidewalk=m[1, 2]/m[1].sum(), sidewalk_precision=m[2, 2]/m[:, 2].sum(),
                  sidewalk_recall=m[2, 2]/m[2].sum(),
                  mIoU=(m.diagonal()/(m.sum(0)+m.sum(1)-m.diagonal())).mean())
    saved = ck["metrics"] if stage else base
    np.testing.assert_allclose(list(scores.values()), [saved[k] for k in scores], atol=1e-9)
    return dict(split="val", frames=data["frames"], sessions=data["sessions"],
                crop_digest=data["crop_digest"], portrait=scores, confusion=m.tolist())


@torch.inference_mode()
def package(stage):
    name, path, epoch, digest = STAGES[stage]
    if app.digest(path) != digest:
        raise ValueError(path)
    ck = torch.load(path, map_location="cpu", weights_only=True)
    net = load_net(ck, stage)
    val = validation(ck, stage)
    folder = OUT/name
    ref = folder/"reference"
    ref.mkdir(parents=True)
    mobile = app.Classifier(net)
    if stage == 0:
        mobile = nn.Sequential(mobile, ToSanpo())
        native = app.export(Native(net), torch.zeros(1, 3, 480, 480), folder/"Vistas-480.onnx")
    full = app.export(mobile, torch.zeros(1, 3, 288, 512), folder/"PID.onnx")
    tests = []
    for key, _, content, x in app.samples():
        source = torch.from_numpy(x)
        expected = app.labels(net(source)).numpy()
        if stage == 0:
            expected = np.asarray(TO_SANPO, np.int32)[expected]
        actual = full.run(None, {"rgb": x})[0]
        row = dict(frame=key, full=agreement(actual, expected, 8))
        if stage == 0:
            square = nn.functional.interpolate(source, (480, 480), mode="bilinear", align_corners=False)
            row["native"] = agreement(native.run(None, {"rgb": square.numpy()})[0],
                                      Native(net)(square).numpy(), 9)
        tests.append(row)
        if key in ("0003", "0003_portrait"):
            w, h = content.size
            mw, mh = [round(256*d/max(w, h)) for d in (w, h)]
            xs = (512-w)//2 + ((np.arange(mw)+.5)*w/mw).astype(int)
            ys = (288-h)//2 + ((np.arange(mh)+.5)*h/mh).astype(int)
            app.COMMON[expected[0][np.ix_(ys, xs)]].tofile(ref/("PID"+key[4:]+".bin"))
    if len(tests) != 8 or len(list(ref.glob("*.bin"))) != 2:
        raise ValueError("Expected four frames in both orientations")
    shutil.copyfile(path, folder/"model.pt")
    if app.digest(folder/"model.pt") != digest:
        raise ValueError("Checkpoint copy mismatch")
    shutil.copyfile("sanpo_colab/LICENSE", folder/"PIDNet-LICENSE.txt")
    files = sorted(p for p in folder.rglob("*") if p.is_file())
    info = dict(name=name, architecture="PIDNet-S", source=path.as_posix(), stage_epoch=epoch,
                config=ck["config"], metrics=ck["metrics"], validation=val, tests=tests,
                status="Experimental. Simulated portrait. No on-device validation.",
                torch=str(torch.__version__),
                app=dict(input_shape=[1, 3, 288, 512], mean=app.MEAN, std=app.STD, classes=app.CLASSES,
                         to_common=app.COMMON.tolist(), native_to_sanpo=TO_SANPO if stage == 0 else list(range(8))),
                sha256={p.relative_to(folder).as_posix(): app.digest(p) for p in files})
    manifest = folder/"manifest.json"
    manifest.write_text(json.dumps(info, indent=2, ensure_ascii=False, allow_nan=False)+"\n", encoding="utf8")
    archive = OUT/(name+".zip")
    with zipfile.ZipFile(archive, "x", compression=zipfile.ZIP_DEFLATED, compresslevel=2) as z:
        for p in files+[manifest]:
            z.write(p, p.relative_to(OUT))
    with zipfile.ZipFile(archive) as z:
        if z.testzip() is not None:
            raise ValueError(archive)
    print(name, val["portrait"], min(r["full"] for r in tests), flush=True)
    return archive


if __name__ == "__main__":
    torch.set_num_threads(4)
    OUT.mkdir(exist_ok=False)
    archives = [package(i) for i in range(len(STAGES))]
    (OUT/"SHA256SUMS").write_bytes("".join(f"{app.digest(p)}  {p.name}\n" for p in archives).encode())
