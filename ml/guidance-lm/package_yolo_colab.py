"""Validate and package the six-class Colab pilot."""
import argparse, collections, hashlib, json, zipfile
from pathlib import Path
from rebuild_sanpo_labels import sha256

def package(data, weights, output):
 manifest=json.loads((data/"manifest.json").read_text(encoding="utf-8"))
 counts={}
 jobs=[]
 for split in ("train","val","test"):
  images=list((data/"images"/split).iterdir())
  boxes=collections.Counter()
  for image in images:
   label=data/"labels"/split/(image.stem+".txt")
   for line in label.read_text(encoding="utf-8").splitlines():
    c,x,y,w,h=map(float,line.split())
    if c!=int(c) or not 0<=c<6 or not (0<=x<=1 and 0<=y<=1 and 0<w<=1 and 0<h<=1):raise ValueError(str(label))
    boxes[int(c)]+=1
   jobs.extend([image,label])
  counts[split]={"images":len(images),"boxes":dict(boxes)}
 groups={s:{r["session"] for r in manifest["provenance"] if r["source"]=="SANPO-Real" and r["split"]==s} for s in ("train","val","test")}
 if groups["train"] & groups["val"] or groups["test"]:raise ValueError("SANPO source split overlap")
 jobs.extend([data/"manifest.json",data/"dataset.yaml",data/"base-source-manifest.json"])
 for optional in (data/"audit",data/"reference"):
  if optional.is_dir():jobs.extend(sorted(p for p in optional.rglob("*") if p.is_file()))
 if (data/"README.txt").is_file():jobs.append(data/"README.txt")
 if (data/"frozen-v2-val.txt").is_file():jobs.append(data/"frozen-v2-val.txt")
 with zipfile.ZipFile(output,"w",zipfile.ZIP_DEFLATED) as archive:
  for file in jobs:archive.write(file,file.relative_to(data).as_posix())
  archive.write(weights,"yolo26n.pt")
 with zipfile.ZipFile(output) as archive:
  if archive.testzip():raise ValueError("Broken archive")
 summary={"counts":counts,"sanpo_sessions":{k:sorted(v) for k,v in groups.items()},"bytes":output.stat().st_size,"sha256":sha256(output),"label_policy":manifest.get("label_policy","original-six-class-pilot"),"excluded_frames":len(manifest.get("excluded",[])),"review":manifest.get("note","source label audit pending; six-class research pilot")}
 (data/"package-verification.json").write_text(json.dumps(summary,indent=2),encoding="utf-8")
 print(json.dumps(summary,indent=2))

if __name__=="__main__":
 p=argparse.ArgumentParser(description=__doc__)
 for name in ("data","weights","output"):p.add_argument("--"+name,type=Path,required=True)
 a=p.parse_args();package(a.data,a.weights,a.output)
