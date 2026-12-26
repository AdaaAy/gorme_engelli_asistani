"""Export MIT-HAN-Lab EfficientViT-B1 Cityscapes for Adım Lab 4. See ADR 0020."""
from pathlib import Path
import argparse
import hashlib
import shutil
import subprocess
import sys
import tempfile

import numpy as np
import onnxruntime as ort
from PIL import Image, ImageOps
import torch

REV = "de7d7733cc0329f391b33f1f459271562ec27bd5"
WEIGHTS = "80c305bb2a94b9217187bfe4c029618503e0a7c6651edfe2e8a6cfc226426dd4"
COMMON = np.array([1, 2] + [0]*7 + [7] + [0]*9, dtype=np.uint8)


def build(repo, checkpoint, work):
    if hashlib.sha256(checkpoint.read_bytes()).hexdigest() != WEIGHTS:
        raise ValueError("Unexpected Cityscapes checkpoint")
    if subprocess.check_output(["git", "-C", repo, "rev-parse", "HEAD"], text=True).strip() != REV:
        raise ValueError("Unexpected upstream revision")
    # Use only the upstream PyTorch inference modules in a temporary tree.
    # Avoid importing SAM, training dependencies and the CUDA-only Triton extension.
    root = work / "efficientvit"
    shutil.copytree(repo / "efficientvit", root, ignore=shutil.ignore_patterns("__pycache__"))
    nn = root / "models/nn"
    (nn / "__init__.py").write_text("from .act import *\nfrom .norm import *\nfrom .ops import *\n")
    (root / "models/efficientvit/__init__.py").write_text("from .seg import *\n")
    norm = nn / "norm.py"
    norm.write_text(norm.read_text(encoding="utf8").replace(
        "from efficientvit.models.nn.triton_rms_norm import TritonRMSNorm2dFunc",
        ""
    ).replace("return TritonRMSNorm2dFunc.apply(",
              "from efficientvit.models.nn.triton_rms_norm import TritonRMSNorm2dFunc\n        return TritonRMSNorm2dFunc.apply("),
        encoding="utf8")
    sys.path.insert(0, str(work))
    from efficientvit.seg_model_zoo import create_efficientvit_seg_model

    net = create_efficientvit_seg_model("efficientvit-seg-b1-cityscapes", pretrained=False)
    data = torch.load(checkpoint, map_location="cpu", weights_only=True)
    net.load_state_dict(data.get("state_dict", data), strict=True)
    print("Parameters", sum(p.numel() for p in net.parameters()))
    return net.eval()


class Labels(torch.nn.Module):
    def __init__(self, model, size):
        super().__init__()
        self.net, self.size = model, size

    def forward(self, x):
        logits = torch.nn.functional.interpolate(self.net(x), self.size, mode="bilinear", align_corners=False)
        return logits.argmax(1).int()


@torch.inference_mode()
def export(net, out, fixtures, w, h):
    model = Labels(net, (h, w)).eval()
    path = out / f"efficientvit-b1-cityscapes-{w}.onnx"
    torch.onnx.export(model, torch.zeros(1, 3, h, w), str(path), opset_version=17,
                      input_names=["rgb"], output_names=["labels"], dynamo=False)
    print(path.name, path.stat().st_size, hashlib.sha256(path.read_bytes()).hexdigest())
    opt = ort.SessionOptions()
    opt.intra_op_num_threads = 2
    session = ort.InferenceSession(str(path), opt, providers=["CPUExecutionProvider"])
    if not fixtures:
        return
    for suffix in ("", "_portrait"):
        frame = Image.open(fixtures / f"rgb_sanpo{suffix}.png").convert("RGB")
        rgb = ImageOps.pad(frame, (w, h), Image.Resampling.BILINEAR, color=(114, 114, 114))
        x = (np.asarray(rgb, np.float32)/255 - np.float32([.485,.456,.406])) / np.float32([.229,.224,.225])
        x = np.ascontiguousarray(x.transpose(2,0,1)[None])
        ref = model(torch.from_numpy(x)).numpy()
        actual = session.run(None, {"rgb": x})[0]
        agreement = (ref == actual).mean()
        print(suffix or "landscape", agreement, np.unique(actual))
        if (actual.shape != (1,h,w) or actual.dtype != np.int32 or
                actual.min() < 0 or actual.max() >= 19 or agreement < .999):
            raise ValueError("ONNX parity failed")
        if w == 512:
            fw, fh = frame.size
            if fh != h or fw not in (216,512):
                raise ValueError("Unexpected reference frame dimensions")
            mask = COMMON[ref[0, :, (w-fw)//2:(w+fw)//2]]
            mw, mh = [int(d*256/max(fw,fh)+.5) for d in (fw,fh)]
            xs = ((np.arange(mw)+.5)*fw/mw).astype(int)
            ys = ((np.arange(mh)+.5)*fh/mh).astype(int)
            (fixtures / f"EVIT{suffix}.bin").write_bytes(mask[np.ix_(ys,xs)].tobytes())


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("repo", type=Path)
    parser.add_argument("checkpoint", type=Path)
    parser.add_argument("--fixtures", type=Path)
    parser.add_argument("--out", type=Path, default=Path("app/src/main/assets/models"))
    args = parser.parse_args()
    args.out.mkdir(exist_ok=True, parents=True)
    torch.set_num_threads(2)
    with tempfile.TemporaryDirectory() as tmp:
        net = build(args.repo, args.checkpoint, Path(tmp))
        for size in [(512,288),(256,256)]:
            export(net, args.out, args.fixtures, *size)
