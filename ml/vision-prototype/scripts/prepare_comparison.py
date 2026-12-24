"""Download pinned comparison assets; never downloads user images or sends them out."""
import argparse
import hashlib
import json
import subprocess
import urllib.request
import ssl
import certifi
from pathlib import Path
from common import ROOT, sha256, write_json
from comparison_catalog import MODEL_DIR, LOCK_PATH, VENDOR_COMMITS
TLS = ssl.create_default_context(cafile=certifi.where())

def fetch_json(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent':'GormeAsistani-Research'}), timeout=60, context=TLS) as r:
        return json.load(r)

def entry(path, url, **extra):
    return dict(path=Path(path).relative_to(ROOT).as_posix(), url=url,
                bytes=Path(path).stat().st_size, sha256=sha256(path), **extra)

def download(url, target, known=None, md5=None):
    target = Path(target)
    if target.exists() and known and target.stat().st_size == known['bytes'] and sha256(target) == known['sha256']:
        return known
    target.parent.mkdir(parents=True, exist_ok=True)
    partial = target.with_suffix(target.suffix + '.part')
    print(f'İndiriliyor: {target.name}', flush=True)
    req = urllib.request.Request(url, headers={'User-Agent':'GormeAsistani-Research'})
    with urllib.request.urlopen(req, timeout=120, context=TLS) as r, partial.open('wb') as f:
        while chunk := r.read(1024*1024):
            f.write(chunk)
    if known and (partial.stat().st_size != known['bytes'] or sha256(partial) != known['sha256']):
        raise ValueError(f'Kaynak sabitlenmiş hash ile uyuşmuyor: {target.name}')
    if md5:
        with partial.open('rb') as f:
            if hashlib.file_digest(f,'md5').hexdigest() != md5:
                raise ValueError('Üreticinin MD5 değeri uyuşmuyor')
    partial.replace(target)
    return entry(target, url)

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--models', nargs='+', default=['yolo26n','yoloe26n','deimv2n','rfdetrnano','pidnets','segformerb0','depthv2'])
    args=parser.parse_args()
    repositories={'DEIMv2':'https://github.com/Intellindust-AI-Lab/DEIMv2.git',
                  'PIDNet':'https://github.com/XuJiacong/PIDNet.git'}
    for key, name in [('deimv2n','DEIMv2'),('pidnets','PIDNet')]:
        if key not in args.models:
            continue
        directory=ROOT/'vendor'/name
        if not directory.exists():
            directory.parent.mkdir(exist_ok=True)
            subprocess.run(['git','clone',repositories[name],str(directory)],check=True)
            subprocess.run(['git','-C',str(directory),'checkout','--detach',VENDOR_COMMITS[name]],check=True)
        revision=subprocess.check_output(['git','-C',str(directory),'rev-parse','HEAD'],text=True).strip()
        if revision!=VENDOR_COMMITS[name]:
            raise ValueError(f'{name}: kaynak sürümü sabitlenen commit ile uyuşmuyor; otomatik değiştirilmedi.')
    lock=json.loads(LOCK_PATH.read_text(encoding='utf-8')) if LOCK_PATH.exists() else {'schema':1,'models':{},'vendor_commits':VENDOR_COMMITS}
    for key in args.models:
        old=lock['models'].get(key,{})
        known={x['path']:x for x in old.get('files',[])}
        files=[]
        def dl(url, path, **kw):
            files.append(download(url,path,known.get(Path(path).relative_to(ROOT).as_posix()),**kw))
        if key in {'yolo26n','depthv2'}:
            original=json.loads((ROOT/'models.lock.json').read_text(encoding='utf-8'))['yolo' if key=='yolo26n' else 'depth']
            for f in original['files']:
                if not (ROOT/f['path']).is_file() or sha256(ROOT/f['path']) != f['sha256']:
                    raise ValueError('Önce ana modelleri prepare_models.py ile onarın.')
            lock['models'][key]=dict(original)
        elif key=='yoloe26n':
            for name in ['yoloe-26n-seg.pt','mobileclip2_b.ts']:
                dl('https://github.com/ultralytics/assets/releases/download/v8.4.0/'+name, MODEL_DIR/name)
            lock['models'][key]={'files':files,'revision':'ultralytics/assets v8.4.0'}
        elif key=='rfdetrnano':
            dl('https://repo.roboflow.com/rfdetr/nano_coco/checkpoint_best_regular.pth',MODEL_DIR/'rf-detr-nano.pth',md5='fb6504cce7fbdc783f7a46991f07639f')
            lock['models'][key]={'files':files,'revision':'official Nano checkpoint, checksum pinned'}
        elif key=='pidnets':
            dl('https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/pidnet/v2/PIDNet_S_Cityscapes_val.pt', MODEL_DIR/'PIDNet_S_Cityscapes_val.pt')
            lock['models'][key]={'files':files,'revision':'Qualcomm asset v2, original PIDNet-S Cityscapes val weights',
                'source':'https://github.com/qualcomm/ai-hub-models/blob/main/src/qai_hub_models/models/pidnet/model.py'}
        elif key in {'deimv2n','segformerb0'}:
            repo='Intellindust/DEIMv2_HGNetv2_N_COCO' if key=='deimv2n' else 'nvidia/segformer-b0-finetuned-cityscapes-1024-1024'
            info=fetch_json('https://huggingface.co/api/models/'+repo) if not old else None
            revision=old.get('revision') or info['sha']
            names=['config.json','model.safetensors'] if key=='deimv2n' else ['config.json','preprocessor_config.json','pytorch_model.bin']
            for name in names:
                dl(f'https://huggingface.co/{repo}/resolve/{revision}/{name}',MODEL_DIR/key/name)
            lock['models'][key]={'files':files,'repository':repo,'revision':revision}
        else:
            raise ValueError('Bilinmeyen model: '+key)
        write_json(LOCK_PATH,lock)
        print('Hazır: '+key,flush=True)
    return 0

if __name__=='__main__':
    raise SystemExit(main())
