"""CPU sanity check only. Four explicitly selected SANPO TRAIN sessions, no optimization."""
import urllib.request
from pathlib import Path
import numpy as np
from PIL import Image, ImageOps
import onnxruntime as ort
from ai_edge_litert.interpreter import Interpreter
import paddle.inference as paddle
from review import audit

IDS = ["k7SM64BWbyyZThK-T5fr-8lJQcvGQ8Av", "rjYpw8awPfgy-JURa4FppspZoYloY-CH",
       "SRHpBZXk_0pKjk6SK23VOhoLZGZfnKFF", "_UTPXBuzIizvDtKewwJIiK77VZU-h_cg"]
ROOT = Path("app/src/main/assets/models")
config = paddle.Config(".tools/export_367best/model.pdmodel", ".tools/export_367best/model.pdiparams")
config.disable_gpu()
config.switch_ir_optim(False)
config.disable_glog_info()
config.set_cpu_math_library_num_threads(3)
native = paddle.create_predictor(config)
pid = Interpreter(model_path=str(ROOT/"pidnet_s.tflite"), num_threads=4)
pid.allocate_tensors()
pp = ort.InferenceSession(str(ROOT/"pp-tiny.onnx"))
yolo = ort.InferenceSession(str(ROOT/"yolo26n-sem.onnx"))
report = Path("reports/sanpo")
fixture = Path('app/src/androidTest/assets/reference')
fixture.mkdir(exist_ok=True,parents=True)
run = report/"masks"
parent = report/"reference"
for sub in ["rgb","labels"]:
    (parent/sub).mkdir(exist_ok=True,parents=True)
for m in ["PP","PID","YOLO"]:
    (run/m).mkdir(exist_ok=True,parents=True)
(parent/"clip.csv").write_text("index,session\n"+"".join(f"{i},{sid}\n" for i,sid in enumerate(IDS,1)))
lines = ["# Adım · SANPO teknik kontrolü","",
         "Dört farklı eğitim oturumundan göğüs kamerası, sol görüntü, elle etiketli ilk kare. Her kare yol ve kaldırım içeriyor. Bu seçki bağımsız test sonucu değildir.",
         "Windows üzerinde FP32 çıkarım. Performans veya Android hızı ölçülmedi. Kayıt ve maske eşleşmeleri clip.csv içinde.",
         "Yol 1 ve kaldırım 3 ortak sınıflar. Etiketsiz alan 0 hariç diğer sınıflar kaldırım IoU hesabında diğer olarak sayıldı.",
         "", "| Kare | Model | Yolu kaldırım sayma | Kaldırım yakalama | Paddle eşleşmesi |", "|---|---|---:|---:|---:|"]
for number,sid in enumerate(IDS,1):
    base = "https://storage.googleapis.com/gresearch/sanpo_dataset/v0/sanpo-real/"+sid+"/camera_chest/left/"
    for folder, ext in [("video_frames", ".png"), ("segmentation_masks", ".mask")]:
        dest = Path(".tools")/(sid+ext)
        if not dest.exists():
            urllib.request.urlretrieve(base+folder+"/000000.png", dest)
    im = Image.open(".tools/"+sid+".png").convert("RGB")
    gt = np.asarray(Image.open(".tools/"+sid+".mask"))[:,:,0]
    assert im.size == gt.shape[::-1]
    stem=f'{number:04d}'
    im.save(parent/"rgb"/(stem+".jpg"), quality=95)
    gt_common = np.select([gt==0,gt==1,gt==3],[0,1,2],default=3).astype(np.uint8)
    Image.fromarray(gt_common).save(parent/"labels"/(stem+".png"))
    print(sid)
    for name, side in [("PP",512), ("PID",1024), ("YOLO",1024)]:
        scaled = ImageOps.contain(im, (side, side), Image.Resampling.BILINEAR)
        offset = ((side-scaled.width)//2, (side-scaled.height)//2)
        canvas = Image.new("RGB", (side,side), (114,114,114))
        canvas.paste(scaled, offset)
        x = np.asarray(canvas,dtype=np.float32) / 255
        if name != "YOLO":
            x = (x-np.float32([.485,.456,.406])) / np.float32([.229,.224,.225])
        x = np.ascontiguousarray(x.transpose(2,0,1)[None])
        if name == "PP":
            native.get_input_handle(native.get_input_names()[0]).copy_from_cpu(x)
            native.run()
            ref = native.get_output_handle(native.get_output_names()[0]).copy_to_cpu()
            raw = pp.run(None, {"x":x})[0]
            assert raw.shape == ref.shape
            print("Paddle/ONNX pixel agreement", (ref==raw).mean())
            assert (ref==raw).mean() >= 0.995
        elif name == "PID":
            pid.set_tensor(pid.get_input_details()[0]["index"], x)
            pid.invoke()
            raw = pid.get_tensor(pid.get_output_details()[0]["index"]).argmax(axis=1)
        else:
            raw = yolo.run(None, {"images":x})[0]
        assert len(np.unique(raw)) > 1
        # Isolate packed engine, normalization and output decoding from host/Android resize differences.
        if number == 3:
            canvas.save(fixture/f"rgb_{side}.png")
            ids = raw[0].astype('uint8')
            common_ref = ((ids==(6 if name=='PP' else 0)).astype('uint8')
                          + 2*(ids==(11 if name=='PP' else 1)).astype('uint8'))
            idx = ((np.arange(256)+.5)*ids.shape[0]/256).astype(int)
            (fixture/f"{name}.bin").write_bytes(common_ref[np.ix_(idx,idx)].tobytes())
        mask = Image.fromarray(raw[0].astype("uint8")).resize(canvas.size, Image.Resampling.NEAREST)
        a,b=offset
        pred = np.asarray(mask.crop((a,b,a+scaled.width,b+scaled.height)).resize(im.size,Image.Resampling.NEAREST))
        walk = pred == (11 if name == "PP" else 1)
        road = pred == (6 if name == "PP" else 0)
        common = (road.astype(np.uint8)+2*walk.astype(np.uint8))
        Image.fromarray(common).save(run/name/(stem+".pgm"))
        match = f"%{100*(ref==raw).mean():.4f}" if name=="PP" else "—"
        lines.append(f"| {number} | {name} | %{100*walk[gt==1].mean():.2f} | %{100*walk[gt==3].mean():.2f} | {match} |")
        print(name, "road_as_sidewalk", round(walk[gt==1].mean(),5),
              "sidewalk_recall",round(walk[gt==3].mean(),5))
lines.append("")
audit(run,parent,lines)
(report/"sonuc.md").write_text("\n".join(lines)+"\n",encoding="utf-8")

