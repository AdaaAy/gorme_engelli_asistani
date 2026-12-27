"""Package the three YOLO26n-sem Vistas 41 checkpoints without changing app assets."""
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

BASELINE = Path("reports/vistas_portrait_57_41/baseline.json")
OUT = Path("reports/yolo-vistas41-v1")
ARCH = "YOLO26n-sem"
STAGES = [
    ("yolo-vistas41", Path("reports/yolo_vistas/semantic_p4_60/epoch_41.pt"), 41,
     "c6a48338dce0545b683ede13e820af3340e2daf4d64a7a872e6e1a5f4ed59514"),
    ("yolo-vistas41-sanpo03", Path("reports/sanpo_57_41_long25/yolo41/epoch_03.pt"), 3,
     "7e3a58093dec15f276a12ef063f100ff72a3a177bd8392ddeb8543be0b5f885d"),
    ("yolo-vistas41-sanpo03-portrait07", Path("reports/sanpo_portrait_v2_57_41/yolo41/epoch_07.pt"), 7,
     "f7dcf7ed39660b9a144b410d31bc092145c09fa675d947201344c03d9a322145"),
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
                or cfg["initial_sha"] != STAGES[stage-1][3] or cfg["source_epoch"] != 41):
            raise ValueError(cfg)
        if stage == 2 and (cfg["stage"] != "portrait_v2" or cfg["parent_epoch"] != 3
                           or cfg["parent_sha"] != STAGES[1][3]):
            raise ValueError("Unexpected portrait parent")
        net.load_state_dict(ck["model"], strict=True)
    for values, expected in [(net.mean, app.MEAN), (net.std, app.STD)]:
        torch.testing.assert_close(values.flatten(), torch.tensor(expected))
    return net.eval()


def validation(stage, ck):
    data = json.loads(BASELINE.read_bytes())
    base = data["results"]["yolo41"]
    if (data["split"] != "val" or data["lut"] != TO_SANPO or data["classes"] != app.CLASSES
            or base["sha256"] != STAGES[0][3] or data["frames"] != 1870 or data["sessions"] != 23):
        raise ValueError("Unexpected Vistas reference")
    if stage and ck["config"]["crop_digest"] != data["crop_digest"]:
        raise ValueError("Different validation crops")
    m = np.asarray((ck if stage else base)["confusion"], dtype=np.int64)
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
    if (ck["metrics"] if stage else ck)["epoch"] != epoch:
        raise ValueError("Unexpected epoch")
    val = validation(stage, ck)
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
    if app.digest(folder/"model.pt") != digest:
        raise ValueError("Checkpoint copy mismatch")
    dist = distribution("ultralytics")
    license_file = next(f for f in dist.files if f.name == "LICENSE" and ".dist-info" in str(f))
    shutil.copyfile(license_file.locate(), folder/"Ultralytics-LICENSE.txt")
    files = sorted(p for p in folder.rglob("*") if p.is_file())
    info = dict(name=name, architecture=ARCH, source=path.as_posix(), stage_epoch=epoch,
                config=ck["config"], metrics=ck["metrics"], validation=val, tests=tests,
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
