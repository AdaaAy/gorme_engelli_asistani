"""Prepare single-polygon COCO instance masks from already downloaded images."""
import argparse
import json
import shutil
from collections import Counter, defaultdict
from pathlib import Path

import yaml
import prepare_coco as coco


def convert_split(dataset, split, source_split, annotations, image_info, target):
    images=dataset/"images"/split
    records=[]
    excluded=Counter()
    class_counts=Counter()
    for file in sorted(images.glob("*.jpg")):
        idx=int(file.stem)
        lines=[]
        invalid=False
        width,height=image_info[idx]["width"],image_info[idx]["height"]
        for item in annotations[idx]:
            polygons=item.get("segmentation")
            if item["iscrowd"] or not isinstance(polygons,list) or len(polygons)!=1 or len(polygons[0])<6 or len(polygons[0])%2:
                invalid=True
                break
            coords=[max(0,min(1,value/(width if i%2==0 else height))) for i,value in enumerate(polygons[0])]
            xs,ys=coords[::2],coords[1::2]
            area=abs(sum(xs[i]*ys[(i+1)%len(xs)]-ys[i]*xs[(i+1)%len(xs)] for i in range(len(xs))))/2
            if area<=0:
                invalid=True
                break
            cls=coco.CLASS_MAP[item["category_id"]]
            lines.append(f"{cls} "+" ".join(f"{value:.6f}" for value in coords))
        if invalid or not lines:
            excluded["invalid_or_multipart_or_empty"]+=1
            continue
        target_image=target/"images"/split/file.name
        target_label=target/"labels"/split/f"{file.stem}.txt"
        target_image.parent.mkdir(parents=True,exist_ok=True)
        target_label.parent.mkdir(parents=True,exist_ok=True)
        shutil.copy2(file,target_image)
        target_label.write_text("\n".join(lines)+"\n")
        class_counts.update(int(line.split()[0]) for line in lines)
        records.append({"id":idx,"file":file.name,"license":image_info[idx].get("license"),
                        "coco_url":image_info[idx].get("coco_url"),"source_split":source_split})
    return {"records":records,"excluded":dict(excluded),"objects":{coco.NAMES[i]:class_counts[i] for i in range(80)}}


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("expanded",type=Path)
    parser.add_argument("heldout",type=Path)
    parser.add_argument("existing_seg",type=Path)
    parser.add_argument("cache",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    target=args.output.resolve()
    target.mkdir(parents=True,exist_ok=False)
    manifest={"purpose":"COCO instance-mask expansion, no inferred labels","splits":{},"source_terms":"https://cocodataset.org/dataset/termsofuse.htm"}
    for split,dataset,source_split in [
        ("train2017",args.expanded,"train2017"),("test2017",args.heldout,"val2017")]:
        source,digest=coco.load_annotations(args.cache,source_split)
        ids={int(p.stem) for p in (dataset/"images"/split).glob("*.jpg")}
        image_info={i["id"]:i for i in source["images"] if i["id"] in ids}
        annotations=defaultdict(list)
        for a in source["annotations"]:
            if a["image_id"] in ids:
                annotations[a["image_id"]].append(a)
        result=convert_split(dataset,split,source_split,annotations,image_info,target)
        result["annotation_sha256"]=digest
        result["licenses"]=source["licenses"]
        manifest["splits"][split]=result
        if split=="test2017":
            # Preserve the exact original segmentation validation images and labels.
            shutil.copytree(args.existing_seg/"images/val2017",target/"images/val2017")
            shutil.copytree(args.existing_seg/"labels/val2017",target/"labels/val2017")
            ids={int(p.stem) for p in (target/"images/val2017").glob("*.jpg")}
            manifest["splits"]["val2017"]={"records":[{"id":i["id"],"file":f"{i['id']:012d}.jpg",
                        "license":i.get("license"),"coco_url":i.get("coco_url"),"source_split":"val2017"}
                        for i in source["images"] if i["id"] in ids],"annotation_sha256":digest,"licenses":source["licenses"]}
        print(f"{split}: {len(result['records'])} valid images",flush=True)
        del source,annotations,image_info
    config=yaml.safe_load((args.existing_seg/"dataset.yaml").read_text(encoding="utf-8"))
    config["path"]=target.as_posix()
    config["test"]="images/test2017"
    (target/"dataset.yaml").write_text(yaml.safe_dump(config),encoding="utf-8")
    (target/"manifest.json").write_text(json.dumps(manifest,indent=2),encoding="utf-8")


if __name__=="__main__":
    main()
