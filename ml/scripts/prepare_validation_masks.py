"""Convert the frozen supplemental COCO validation split to instance masks."""
import argparse
import json
from collections import defaultdict
from pathlib import Path

import yaml
import prepare_coco as coco
from prepare_coco_masks import convert_split


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("validation",type=Path)
    parser.add_argument("segmentation",type=Path)
    parser.add_argument("cache",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    output=args.output.resolve()
    output.mkdir(parents=True,exist_ok=False)
    split="val2017"
    source,digest=coco.load_annotations(args.cache,split)
    ids={int(p.stem) for p in (args.validation/"images"/split).glob("*.jpg")}
    image_info={row["id"]:row for row in source["images"] if row["id"] in ids}
    annotations=defaultdict(list)
    for item in source["annotations"]:
        if item["image_id"] in ids:
            annotations[item["image_id"]].append(item)
    detail=convert_split(args.validation,split,split,annotations,image_info,output)
    # Original 30 segmentation validation examples must be byte-identical.
    for path in (args.segmentation/"labels/val2017").glob("*.txt"):
        recreated=output/"labels/val2017"/path.name
        if not recreated.exists() or recreated.read_bytes()!=path.read_bytes():
            raise ValueError(f"Original mask validation label changed: {path.name}")
    config=yaml.safe_load((args.segmentation/"dataset.yaml").read_text(encoding="utf-8"))
    config["path"]=output.as_posix()
    config["train"]=str((args.segmentation/"images/train2017").resolve())
    config["val"]="images/val2017"
    config.pop("test",None)
    (output/"dataset.yaml").write_text(yaml.safe_dump(config),encoding="utf-8")
    detail["annotation_sha256"]=digest
    detail["licenses"]=source["licenses"]
    (output/"manifest.json").write_text(json.dumps({"splits":{split:detail},
        "source_terms":"https://cocodataset.org/dataset/termsofuse.htm",
        "purpose":"Supplemental validation only, no independent test images"},indent=2),encoding="utf-8")
    print(f"Valid instance mask validation images: {len(detail['records'])}",flush=True)


if __name__=="__main__":
    main()
