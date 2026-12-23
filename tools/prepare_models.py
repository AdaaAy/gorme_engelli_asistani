"""Rebuild the packaged, untrained-by-us baselines. Run from the project root."""
import hashlib
import sys
import sysconfig
import urllib.request
import zipfile
from pathlib import Path

import onnx
from onnx import TensorProto, helper

ROOT = Path("app/src/main/assets/models")
TMP = Path(".tools")


def verified(path, url, sha):
    path.parent.mkdir(exist_ok=True, parents=True)
    if not path.is_file() or hashlib.sha256(path.read_bytes()).hexdigest() != sha:
        temp = path.with_suffix(".part")
        urllib.request.urlretrieve(url, temp)
        if hashlib.sha256(temp.read_bytes()).hexdigest() != sha:
            raise ValueError(f"Unexpected file digest for {path}")
        temp.replace(path)


def restore_vim(model):
    # PaddleSeg pp_mobileseg.py: pred_retrieve[pred == i] = labelset[i].
    # The 1.3.1 converter loses this indexed assignment inside Loop.
    g = model.graph
    unique, = [node for node in g.node if node.op_type == "Unique"]
    idx = max(i for i, node in enumerate(g.node) if node.op_type == "ArgMax")
    pred = g.node[idx].output[0]
    ids = unique.output[0]
    assert g.node[-1].op_type == "Loop" and {ids, pred} <= set(g.node[-1].input)
    del g.node[idx + 1:]
    g.node.extend([
        helper.make_node("Gather", [ids, pred], ["ade_labels"], axis=0),
        helper.make_node("Cast", ["ade_labels"], ["labels"], to=TensorProto.INT32),
    ])
    del g.output[:]
    g.output.append(helper.make_tensor_value_info("labels", TensorProto.INT32, [1,512,512]))
    onnx.checker.check_model(model)
    return model


def main():
    verified(ROOT/"dav2-q8.onnx",
             "https://huggingface.co/onnx-community/depth-anything-v2-small/resolve/4472b7362082ad9968fee890ca0f1e5aca36b93d/onnx/model_quantized.onnx",
             "fcf51f1b230362b28690bb9d1809bf0431f29cad20534e3f589bd7285547f20d")
    verified(ROOT/"pidnet_s.tflite",
             "https://huggingface.co/litert-community/PIDNet-S-Cityscapes-LiteRT/resolve/main/pidnet_s.tflite",
             "9f11e66b223eefb9a35ca70bf1451b6a0104623e4c178e422f7cf3eb72eace26")
    verified(ROOT/"yolo26n-sem.onnx",
             "https://github.com/ultralytics/assets/releases/download/v8.4.0/yolo26n-sem.onnx",
             "7b3881f57103a42a14c40737885346f3349fa0387c9a4ecaa3cc348b3c0c4e9d")
    verified(TMP/"pp.zip",
             "https://bj.bcebos.com/paddleseg/dygraph/ade20k/pp_mobileseg_tiny/export_model.zip",
             "223e8ee24d29b7dac1db74f5d20caa58ec4f967f121a189b62f9c240773bbd7c")
    with zipfile.ZipFile(TMP/"pp.zip") as z:
        for name in ["model.pdmodel", "model.pdiparams", "deploy.yaml"]:
            z.extract("export_367best/"+name, TMP)
    sys.path.insert(0, str(Path(sysconfig.get_paths()["platlib"])/"paddle2onnx"))
    import paddle2onnx_cpp2py_export as converter
    base = str(TMP/"export_367best"/"model.")
    buf = converter.export(base+"pdmodel", base+"pdiparams", 13, True, False, True,
                           True, True, {}, "onnxruntime", "", "", False)
    onnx.save(restore_vim(onnx.load_from_string(buf)), ROOT/"pp-tiny.onnx")
    from split_models import prepare_stages
    prepare_stages(ROOT)
    for path in sorted(ROOT.iterdir()):
        print(path.name, hashlib.sha256(path.read_bytes()).hexdigest())


if __name__ == "__main__":
    main()
