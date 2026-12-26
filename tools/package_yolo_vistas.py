"""Package the three YOLO26n-sem Vistas 62 checkpoints without changing app assets."""
import json
import shutil
import zipfile
from importlib.metadata import distribution
from pathlib import Path

import numpy as np
import torch
from torch import nn
import export_sanpo as app
from package_pp_vistas import Native, TO_SANPO, VISTAS, ToSanpo, agreement

BASE = Path("reports/yolo_vistas_sanpo")
OUT = Path("reports/yolo-vistas62-v1")
ARCH = "YOLO26n-sem"
STAGES = [
    ("yolo-vistas62", Path("reports/yolo_vistas/city_75/epoch_62.pt"), 62,
     "a4f625f2b72c7b9539c1bf6861bd7e130d98b7dab685320a5c54cee29451b1b5"),
    ("yolo-vistas62-sanpo07", BASE/"pilot_62_66_v1/vistas_62/epoch_07.pt", 7,
     "53a8d290d41531a3f5306c4b668e477e4a6cbe76b527b2b8e86021ca07137c50"),
    ("yolo-vistas62-sanpo07-mixed10", BASE/"portrait_62_66_v1/vistas_62/extra_10.pt", 17,
     "e46b2767566fced97716df0ed15e8ec68af3b2ab1d67328692f4fc8b4952ebd8"),
]


class Mobile(nn.Module):
    def __init__(self, wrapper, pure):
        super().__init__()
        self.net = wrapper.net
        self.register_buffer("mean", wrapper.mean)
        self.register_buffer("std", wrapper.std)
        self.post = ToSanpo() if pure else nn.Identity()

    def forward(self, x):
        scores = self.net((x*self.std + self.mean).clamp(0, 1))
        return self.post(app.labels(scores))


def load_net(ck, stage):
    cfg = ck["config"]
    net = app.prepare_arch(ARCH, Path(".tools/swift"))()
    if stage == 0:
        if cfg["labels"] != VISTAS or cfg["model"] != ARCH or cfg["size"] != 480:
            raise ValueError(cfg)
        head = net.net.model[-1]
        head.classifier[-1] = nn.Conv2d(head.classifier[-1].in_channels, 9, 1)
        head.nc = net.net.nc = 9
        net.net.names = dict(enumerate(VISTAS))
        net.net.load_state_dict(ck["model"], strict=True)
    else:
        if (cfg["classes"] != app.CLASSES or cfg["manifest"] != app.MANIFEST
                or cfg["architecture"] != ARCH or cfg["size"] != list(app.SIZE)
                or cfg["initial_sha"] != STAGES[stage-1][3] or cfg["source_epoch"] != 62):
            raise ValueError(cfg)
        net.load_state_dict(ck["model"], strict=True)
    for values, expected in [(net.mean, app.MEAN), (net.std, app.STD)]:
        torch.testing.assert_close(values.flatten(), torch.tensor(expected))
    return net.eval()


def validation(stage, path, digest):
    data = json.loads((BASE/"compare_stages_01/comparison.json").read_bytes())
    result = dict(frames=data["frames"], sessions=data["sessions"], crop_digest=data["crop_digest"])
    if stage == 0:
        row = data["results"]["Mapillary 62"]
        if row["sha256"] != digest or row["lut"] != TO_SANPO:
            raise ValueError("Invalid Vistas reference")
        result["portrait"] = row["metrics"]
    else:
        val = json.loads(path.with_name("val_07.json" if stage == 1 else "val_10.json").read_bytes())
        if val["portrait"]["sha256"] != digest:
            raise ValueError("Invalid SANPO reference")
        keys = ("road_to_sidewalk", "sidewalk_precision", "sidewalk_recall", "mIoU")
        for view in ("portrait", "landscape"):
            result[view] = {k: val[view][k] for k in keys}
    return result


@torch.inference_mode()
def package(stage):
    name, path, epoch, digest = STAGES[stage]
    if app.digest(path) != digest:
        raise ValueError(path)
    ck = torch.load(path, map_location="cpu", weights_only=True)
    if ck["metrics"]["epoch"] != epoch:
        raise ValueError("Unexpected epoch")
    net = load_net(ck, stage)
    pure = stage == 0
    folder = OUT/name
    (folder/"reference").mkdir(parents=True)
    full = app.export(Mobile(net, pure), torch.zeros(1, 3, 288, 512), folder/"YOLO.onnx")
    left, right = app.split_yolo(folder/"YOLO.onnx")
    if pure:
        native = app.export(Native(net.net), torch.zeros(1, 3, 480, 480), folder/"Vistas-480.onnx")
    tests = []
    for key, _, content, x in app.samples():
        source = torch.from_numpy(x)
        if pure:
            rgb = (source*net.std + net.mean).clamp(0, 1)
            expected = np.array(TO_SANPO, np.int32)[app.labels(net.net(rgb)).numpy()]
        else:
            expected = app.labels(net(source)).numpy()
        direct = full.run(None, {"rgb": x})[0]
        features = left.run(None, {"rgb": x})[0]
        split = right.run(None, {right.get_inputs()[0].name: features})[0]
        row = dict(frame=key, full=agreement(direct, expected, 8), split=agreement(split, expected, 8))
        if pure:
            square = nn.functional.interpolate(rgb, (480, 480), mode="bilinear", align_corners=False)
            row["native"] = agreement(native.run(None, {"rgb": square.numpy()})[0],
                                      Native(net.net)(square).numpy(), 9)
        tests.append(row)
        if key in ("0003", "0003_portrait"):
            w, h = content.size
            mw, mh = [round(256*d/max(w, h)) for d in (w, h)]
            xs = (512-w)//2 + ((np.arange(mw)+.5)*w/mw).astype(int)
            ys = (288-h)//2 + ((np.arange(mh)+.5)*h/mh).astype(int)
            mask = app.COMMON[expected[0][np.ix_(ys, xs)]]
            mask.tofile(folder/"reference"/("YOLO"+key[4:]+".bin"))
    if len(tests) != 8 or len(list((folder/"reference").glob("*.bin"))) != 2:
        raise ValueError("Expected four images in two orientations")
    shutil.copyfile(path, folder/"model.pt")
    dist = distribution("ultralytics")
    license_file = next(f for f in dist.files if f.name == "LICENSE" and ".dist-info" in str(f))
    shutil.copyfile(license_file.locate(), folder/"Ultralytics-LICENSE.txt")
    files = sorted(p for p in folder.rglob("*") if p.is_file())
    info = dict(name=name, source=path.name, config=ck["config"], metrics=ck["metrics"],
                validation=validation(stage, path, digest), tests=tests,
                status="Experimental. Simulated portrait. No on-device validation.",
                ultralytics=dist.version, torch=str(torch.__version__),
                app=dict(input_shape=[1, 3, 288, 512], mean=app.MEAN, std=app.STD, classes=app.CLASSES,
                         to_common=app.COMMON.tolist(), native_to_sanpo=TO_SANPO if pure else list(range(8))),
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
    print(name, len(tests), min(min(r["full"], r["split"]) for r in tests), flush=True)
    return archive


if __name__ == "__main__":
    torch.set_num_threads(4)
    OUT.mkdir(exist_ok=False)
    archives = [package(i) for i in range(len(STAGES))]
    (OUT/"SHA256SUMS").write_bytes("".join(f"{app.digest(p)}  {p.name}\n" for p in archives).encode())
