"""Build independent PP experiment bundles. Run from the repository root, never writes app assets."""
import argparse
import json
import shutil
import zipfile
from pathlib import Path

import numpy as np
import torch
from torch import nn
from torch.nn import functional as F

import export_sanpo as app
from pp_tiny import PPTiny


OUT = Path("reports/pp-vistas-v1")
SOURCE = Path("reports/vistas/ade20k_50/epoch_50.pt")
SANPO = Path("reports/vistas_sanpo/pp50_s12")
PORTRAIT = Path("reports/pp_portrait/v50_s09_to10")
PORTRAIT_SHA = "825b57244dbf8602dd52066c4de73ee930d9d5d701feb138804abb1f8adc757a"
SANPO09_SHA = "13d3d7adb9fbaaa9453b297a203caa9abc4fc12562718d87a6b29fe58af43fb6"
VISTAS = ["background", "terrain", "road", "curb", "curb_cut", "sidewalk", "plain", "zebra", "covering"]
TO_SANPO = [0, 6, 1, 3, 0, 2, 4, 4, 0]
BASE_SHA = "4634230fa43ab54a0ca4b863a84ea91a36feea8ead3424eae7bc1be84d2495de"


def rgb(values):
    return torch.tensor(values, dtype=torch.float32).view(1, 3, 1, 1)


class VistasInput(nn.Module):
    def __init__(self, cfg):
        super().__init__()
        self.register_buffer("scale", rgb(app.STD) / rgb(cfg["std"]))
        self.register_buffer("offset", (rgb(app.MEAN) - rgb(cfg["mean"])) / rgb(cfg["std"]))

    def forward(self, x):
        return x * self.scale + self.offset


class ToSanpo(nn.Module):
    def __init__(self):
        super().__init__()
        self.register_buffer("ids", torch.tensor(TO_SANPO, dtype=torch.int32))

    def forward(self, ids):
        return self.ids[ids.long()]


class Native(nn.Module):
    def __init__(self, model):
        super().__init__()
        self.model = model

    def forward(self, x):
        return F.interpolate(self.model(x), (480, 480), mode="bilinear",
                             align_corners=False).argmax(1).int()


def agreement(actual, expected, classes):
    if (actual.dtype != np.int32 or actual.shape != expected.shape
            or actual.min() < 0 or actual.max() >= classes):
        raise ValueError("Invalid output tensor")
    rate = float((actual == expected).mean())
    if rate < .999:
        raise ValueError(f"ONNX mismatch: {rate}")
    return rate


@torch.inference_mode()
def package(epoch, *, portrait=False, out=OUT):
    pure = epoch == 0
    if portrait:
        if epoch != 19:
            raise ValueError("Expected SANPO 9 + 10 mixed-view epochs")
        name = "pp-vistas50-sanpo09-portrait10"
        path = PORTRAIT/"extra_10.pt"
        if app.digest(path) != PORTRAIT_SHA:
            raise ValueError(path)
    else:
        name = "vistas50" if pure else f"vistas50-sanpo{epoch:02}"
        path = SOURCE if pure else SANPO / f"epoch_{epoch:02}.pt"
        if epoch == 9:
            name = "pp-vistas50-sanpo09"
            if app.digest(path) != SANPO09_SHA:
                raise ValueError(path)
    folder = out / name
    folder.mkdir(parents=True, exist_ok=True)
    ck = torch.load(path, map_location="cpu", weights_only=True)
    cfg = ck["config"]
    if set(ck) != ({"config", "model", "metrics"} if portrait else {"config", "model", "metrics", "confusion"}):
        raise ValueError("Expected an inference checkpoint")
    if ck["metrics"]["epoch"] != (50 if pure else epoch):
        raise ValueError(path)
    if pure:
        if cfg["classes"] != VISTAS or app.digest(path) != BASE_SHA:
            raise ValueError(path)
    elif ((not portrait and cfg["reference_sha"] != BASE_SHA) or cfg["manifest"] != app.MANIFEST
          or cfg["classes"] != app.CLASSES or cfg["size"] != list(app.SIZE)
          or cfg["mean"] != app.MEAN or cfg["std"] != app.STD):
        raise ValueError(path)
    net = PPTiny(classes=len(cfg["classes"])).eval()
    net.load_state_dict(ck["model"], strict=True)
    pre = VistasInput(cfg) if pure else nn.Identity()
    post = ToSanpo() if pure else nn.Identity()
    x0 = torch.zeros(1, 3, 288, 512)
    full = app.export(nn.Sequential(pre, app.Classifier(net), post), x0, folder/"PP.onnx")
    first = nn.Sequential(pre, net.backbone.smb1, net.backbone.smb2).eval()
    left = app.export(first, x0, folder/"PP-1.onnx", dst="features")
    right = app.export(nn.Sequential(app.PPSecond(net), post), first(x0), folder/"PP-2.onnx", src="features")
    if pure:
        native = app.export(Native(net), torch.zeros(1,3,480,480), folder/"Vistas-480.onnx")
    tests = []
    for key, frame, content, x in app.samples():
        source = torch.from_numpy(x)
        if pure:
            source = ((source*rgb(app.STD)+rgb(app.MEAN))-rgb(cfg["mean"]))/rgb(cfg["std"])
        expected = app.labels(net(source)).numpy()
        if pure:
            expected = np.array(TO_SANPO, np.int32)[expected]
        direct = full.run(None, {"rgb":x})[0]
        split = right.run(None, {"features":left.run(None, {"rgb":x})[0]})[0]
        row = dict(frame=key, full=agreement(direct, expected, 8), split=agreement(split, expected, 8))
        if pure:
            square = F.interpolate(source, (480,480), mode="bilinear", align_corners=False)
            row["native"] = agreement(native.run(None, {"rgb":square.numpy()})[0], Native(net)(square).numpy(), 9)
        tests.append(row)
        if key in ("0003","0003_portrait"):
            w,h = content.size
            mw,mh = [round(256*d/max(w,h)) for d in (w,h)]
            xs = (512-w)//2 + ((np.arange(mw)+.5)*w/mw).astype(int)
            ys = (288-h)//2 + ((np.arange(mh)+.5)*h/mh).astype(int)
            mask = app.COMMON[expected[0][np.ix_(ys,xs)]]
            testdir = folder/"reference"
            testdir.mkdir(exist_ok=True)
            mask.tofile(testdir/("PP"+key[4:]+".bin"))
    if len(tests) != 8 or not (folder/"reference/PP_portrait.bin").exists():
        raise ValueError("Expect four reference images with both orientations")
    shutil.copyfile(path, folder/"model.pt")
    shutil.copyfile("sanpo_colab/PP_LICENSE.txt", folder/"PP_LICENSE.txt")
    info = dict(name=name, source=path.name, config=cfg, metrics=ck["metrics"], tests=tests,
                app=dict(input_shape=[1,3,288,512],mean=app.MEAN,std=app.STD,classes=app.CLASSES,
                         to_common=app.COMMON.tolist(),native_to_sanpo=TO_SANPO if pure else list(range(8))))
    if portrait or epoch == 9:
        val = json.loads((PORTRAIT/("val_10.json" if portrait else "val_00.json")).read_bytes())
        if val["portrait"]["sha256"] != app.digest(path):
            raise ValueError("Validation checkpoint mismatch")
        if portrait and (cfg["initial_epoch"] != 9 or cfg["initial_sha"] != SANPO09_SHA
                         or ck["metrics"]["extra"] != 10 or cfg["version"] != "pp_portrait_v1"):
            raise ValueError("Unexpected portrait experiment")
        info["display_name"] = "PP Vistas 50 + SANPO 9" + (" + Dikey" if portrait else "")
        keys = ("road_to_sidewalk", "sidewalk_recall", "sidewalk_precision", "mIoU")
        info["validation"] = {k:{m:val[k][m] for m in keys} for k in ("portrait","landscape")}
        info["status"] = "Experimental. Portrait recall below 85%. No on-device validation."
    files = [p for p in folder.rglob("*") if p.is_file() and p.name!="manifest.json"]
    info["sha256"] = {p.relative_to(folder).as_posix():app.digest(p) for p in sorted(files)}
    (folder/"manifest.json").write_text(json.dumps(info,indent=2,ensure_ascii=False,allow_nan=False)+"\n",encoding="utf8")
    archive = out/(name+".zip")
    with zipfile.ZipFile(archive, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=2) as z:
        for p in sorted(files+[folder/"manifest.json"]):
            z.write(p,p.relative_to(out))
    with zipfile.ZipFile(archive) as z:
        assert z.testzip() is None
    print(name, len(tests), min(min(r["full"],r["split"]) for r in tests), flush=True)
    return archive


if __name__=="__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--portrait", action="store_true", help="Package only Vistas 50 + SANPO 9 + 10 mixed-view epochs")
    mode.add_argument("--sanpo09", action="store_true", help="Package only Vistas 50 + SANPO 9 before mixed-view training")
    args = parser.parse_args()
    torch.set_num_threads(4)
    if args.sanpo09:
        output, epochs = Path("reports/pp-models-v1"), [9]
    elif args.portrait:
        output, epochs = Path("reports/pp-portrait-v1"), [19]
    else:
        output, epochs = OUT, [0,4,7,10,12]
    if output.exists() and any(output.iterdir()):
        raise SystemExit(f"Use an empty output directory: {output}")
    archives = [package(epoch, portrait=args.portrait, out=output) for epoch in epochs]
    (output/"SHA256SUMS").write_bytes("".join(f"{app.digest(p)}  {p.name}\n" for p in archives).encode())
