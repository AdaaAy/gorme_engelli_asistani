"""Host checks on four SANPO TRAIN examples, not an independent evaluation."""
import argparse
import urllib.request
from pathlib import Path

import numpy as np
from PIL import Image, ImageOps
import onnxruntime as ort
from review import audit

IDS = ["k7SM64BWbyyZThK-T5fr-8lJQcvGQ8Av", "rjYpw8awPfgy-JURa4FppspZoYloY-CH",
       "SRHpBZXk_0pKjk6SK23VOhoLZGZfnKFF", "_UTPXBuzIizvDtKewwJIiK77VZU-h_cg"]
ROOT = Path("app/src/main/assets/models")
report = Path("reports/sanpo")
parent = report/"reference"
fixture = Path('app/src/androidTest/assets/reference')
# Raw SANPO classes are mapped to app IDs, including one generic crosswalk class.
SANPO_IDS = np.array([0,1,2,5,11,10,7,9],np.uint8)


def prepare():
    fixture.mkdir(exist_ok=True,parents=True)
    for sub in ["rgb","labels"]:
        (parent/sub).mkdir(exist_ok=True,parents=True)
    (parent/"clip.csv").write_text("index,session\n"+"".join(f"{i},{sid}\n" for i,sid in enumerate(IDS,1)))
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
        if number==3:
            for side in (512,1024):
                image=ImageOps.pad(im,(side,side),method=Image.Resampling.BILINEAR,color=(114,114,114))
                image.save(fixture/f"rgb_{side}.png")


def check():
    run = report/"masks-06"
    lines=["# Adım 0.6 · SANPO paket kontrolü","",
           "Dört eğitim karesi. JPEG girdide Windows ONNX Runtime ile yalnızca teknik denetim.",
           "Hazır YOLO ve SANPO PIDNet 5 ile PP 3. Android hızı ve bağımsız doğruluk ölçülmedi.",""]
    for name,file,size in [('PID','pidnet-sanpo-e05.onnx',(512,288)),
                           ('PP','pp-sanpo-e03.onnx',(512,288)),
                           ('YOLO','yolo26n-sem.onnx',(1024,1024))]:
        engine=ort.InferenceSession(str(ROOT/file),providers=['CPUExecutionProvider'])
        (run/name).mkdir(exist_ok=True,parents=True)

        def predict(image):
            x=np.asarray(image,dtype=np.float32)/255
            if name!='YOLO':
                x=(x-np.float32([.485,.456,.406]))/np.float32([.229,.224,.225])
            raw=engine.run(None,{engine.get_inputs()[0].name:x.transpose(2,0,1)[None].copy()})[0][0]
            if raw.shape!=size[::-1] or raw.min()<0 or raw.max()>(18 if name=='YOLO' else 7):
                raise ValueError(f"Geçersiz çıktı {name}")
            if name=='YOLO':
                return (raw==0).astype(np.uint8)+2*(raw==1).astype(np.uint8)
            return SANPO_IDS[raw]

        if name=='YOLO':
            with Image.open(fixture/'rgb_1024.png') as yolo:
                (fixture/'YOLO.bin').write_bytes(predict(yolo)[2::4,2::4].tobytes())
        for number in range(1,len(IDS)+1):
            stem=f'{number:04d}'
            with Image.open(parent/'rgb'/(stem+'.jpg')) as img:
                resized=ImageOps.contain(img,size,Image.Resampling.BILINEAR)
                left,top=(size[0]-resized.width)//2,(size[1]-resized.height)//2
                image=Image.new("RGB",size,(114,114,114))
                image.paste(resized,(left,top))
                pred=predict(image)
                if len(np.unique(pred))<2:
                    raise ValueError(f"Tek etiket {name} {stem}")
                mask=Image.fromarray(pred[top:top+resized.height,left:left+resized.width])
                mask.resize(img.size,Image.Resampling.NEAREST).save(run/name/(stem+'.pgm'))
    audit(run,parent,lines)
    (report/'sonuc-06.md').write_text("\n".join(lines)+"\n",encoding='utf8')
    print("\n".join(lines))


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument('--samples-only',action='store_true')
    args=cli.parse_args()
    prepare()
    if not args.samples_only:
        check()
