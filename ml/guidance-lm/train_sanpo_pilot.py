"""Prepare a six-class SANPO/COCO/WOTR/ROD pilot, then train a small YOLO."""
import argparse, concurrent.futures, hashlib, io, json, random, shutil
from pathlib import Path
import requests, numpy as np
from PIL import Image
from sanpo_boxes import AmbiguousInstanceError, yolo_lines

ROOT="sanpo_dataset/v0/sanpo-real/"
URL="https://storage.googleapis.com/gresearch/"
LIST="https://storage.googleapis.com/storage/v1/b/gresearch/o"
CLASSES=["person","traffic light","pole","tree","crosswalk","stairs"]
BASE={0:0,6:1,17:2,21:3,22:4,24:5}

def get(url,**kwargs):
 r=requests.get(url,timeout=40,**kwargs);r.raise_for_status();return r

def listfiles(prefix):
 j=get(LIST,params={"prefix":prefix,"maxResults":1000}).json()
 return [r["name"] for r in j.get("items",[]) if r["name"].endswith(".png")]

def download(row):
 target,url=row
 if not target.exists():
  r=get(url);target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(r.content)
 return target

def prepare(args):
 out=args.output
 out.mkdir(parents=True,exist_ok=False)
 for split in ("train","val","test"):
  (out/"images"/split).mkdir(parents=True);(out/"labels"/split).mkdir(parents=True)
 manifest=json.loads((args.base/"manifest.json").read_text(encoding="utf-8"))
 provenance=[]
 excluded=[]
 for split,entries in manifest["splits"].items():
  for row in entries["images"]:
   name=Path(row["file"]).stem
   source=args.base/"labels"/split/(name+".txt")
   if hashlib.sha256(source.read_bytes()).hexdigest()!=row["label_sha256"]:raise ValueError("base label hash")
   lines=[]
   for line in source.read_text().splitlines():
    fields=line.split(); c=int(fields[0])
    if c in BASE:lines.append(str(BASE[c])+" "+" ".join(fields[1:]))
   shutil.copy2(args.base/"images"/split/row["file"],out/"images"/split/row["file"])
   (out/"labels"/split/(name+".txt")).write_text("\n".join(lines),encoding="utf-8")
   provenance.append({"id":row["file"],"source":row["source"],"split":split})
 sessions=get(URL+ROOT+"splits/train_session_ids.txt").text.splitlines()
 test=set(get(URL+ROOT+"splits/test_session_ids.txt").text.splitlines())
 assert not set(sessions)&test
 random.Random(2026).shuffle(sessions)
 selected=[]
 for session in sessions:
  for camera in ("camera_head","camera_chest"):
   prefix=ROOT+session+"/"+camera+"/left/"
   masks=listfiles(prefix+"segmentation_masks/")
   if not masks:continue
   selected.append((session,camera,masks));break
  if len(selected)==8:break
 if len(selected)<8:raise ValueError("Not enough annotated sessions")
 for n,(session,camera,masks) in enumerate(selected):
  split="val" if n>=6 else "train"
  indexes=sorted(set(round((len(masks)-1)*x/7) for x in range(8)))
  for idx in indexes:
   maskname=masks[idx];filename=maskname.rsplit("/",1)[-1]
   rgbname=maskname.replace("/segmentation_masks/","/video_frames/")
   stem="sanpo_"+session+"_"+filename[:-4]
   maskpath=download((out/"source-masks"/(stem+".png"),URL+maskname))
   imgpath=download((out/"images"/split/(stem+".png"),URL+rgbname))
   mask=np.asarray(Image.open(maskpath).convert("RGB"));w,h=Image.open(imgpath).size
   if mask.shape[:2]!=(h,w):raise ValueError("Mask mismatch")
   try:
    lines=yolo_lines(mask)
   except AmbiguousInstanceError as error:
    # Remove the entire frame from detector data, not just its ambiguous boxes.
    quarantine=out/"excluded-images";quarantine.mkdir(exist_ok=True)
    imgpath.rename(quarantine/imgpath.name)
    excluded.append({"id":stem,"source":"SANPO-Real","split":split,"session":session,
                     "camera":camera,"reason":str(error),"mask_url":URL+maskname})
    continue
   (out/"labels"/split/(stem+".txt")).write_text("\n".join(lines),encoding="utf-8")
   provenance.append({"id":stem,"source":"SANPO-Real","split":split,"session":session,"camera":camera,"rgb_url":URL+rgbname,"mask_url":URL+maskname,"license":"CC BY 4.0","boxes":len(lines)})
   print("prepared",split,stem,len(lines),flush=True)
 (out/"manifest.json").write_text(json.dumps({"classes":CLASSES,"provenance":provenance,"excluded":excluded,"label_policy":"exclude-zero-id-pole-tree-v2","note":"Pilot source annotation reviews pending; six common classes only. SANPO official test excluded."},indent=2),encoding="utf-8")
 config=out/"dataset.yaml"
 config.write_text("path: "+json.dumps(str(out.resolve()))+"\ntrain: images/train\nval: images/val\ntest: images/test\nnames:\n"+"".join(f"  {i}: {json.dumps(c)}\n" for i,c in enumerate(CLASSES)),encoding="utf-8")
 return config

if __name__=="__main__":
 p=argparse.ArgumentParser(description=__doc__)
 for x in ("base","output","weights","runs"):p.add_argument("--"+x,type=Path,required=True)
 a=p.parse_args()
 config=prepare(a)
 from ultralytics import YOLO
 model=YOLO(str(a.weights))
 model.train(data=str(config),epochs=5,imgsz=320,batch=2,device=0,workers=0,seed=42,amp=False,project=str(a.runs),name="sanpo-pilot",patience=5,plots=False)
