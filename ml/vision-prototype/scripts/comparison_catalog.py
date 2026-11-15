"""Lightweight catalog shared by the UI, setup and independent inference workers."""
from pathlib import Path
from common import ROOT

MODEL_DIR = ROOT / 'models' / 'comparison'
LOCK_PATH = ROOT / 'comparison-models.lock.json'
COMPARE_PYTHON = ROOT / '.venv-comparison/Scripts/python.exe'
BASE_PYTHON = ROOT / '.venv/Scripts/python.exe'
VENDOR_COMMITS = {
    'DEIMv2': 'f005f50ce565e63f6c298feccb51901a98c3d035',
    'PIDNet': '4c158cf24ce432f0a8cb43364fae38d93cee0dc3',
}
CATALOG = {
    'yolo26n': dict(name='YOLO26n · mevcut referans', task='detection', input='640, letterbox',
                   scope='COCO 80 sınıf', license='AGPL-3.0 / Ultralytics koşulları'),
    'yoloe26n': dict(name='YOLOE-26n · geniş nesne listesi', task='detection', input='640, letterbox',
                    scope='COCO + seçilmiş dış ortam istemleri; başarı garantisi değil', license='AGPL-3.0 / Ultralytics koşulları'),
    'deimv2n': dict(name='DEIMv2-N · YOLO alternatifi', task='detection', input='640×640, resize',
                   scope='COCO 80 sınıf; yeni engeller için eğitim gerekir', license='DEIMv2 License; ticari olmayan araştırma'),
    'rfdetrnano': dict(name='RF-DETR Nano · YOLO alternatifi', task='detection', input='384×384, resize',
                      scope='COCO 80 sınıf; yeni engeller için eğitim gerekir', license='Apache-2.0'),
    'pidnets': dict(name='PIDNet-S · yol / kaldırım', task='segmentation', input='uzun kenar ≤1024, 64 katına padding',
                   scope='Cityscapes 19 sınıf; çukur/merdiven sınıfı yok', license='MIT; veri koşulları ayrıca geçerli'),
    'segformerb0': dict(name='SegFormer-B0 · yol / kaldırım', task='segmentation', input='512×512, resize',
                       scope='Cityscapes 19 sınıf; çukur/merdiven sınıfı yok', license='NVIDIA araştırma/değerlendirme koşulları'),
    'depthv2': dict(name='Depth Anything V2 · tahmini mesafe', task='depth', input='modelin özgün işlemcisi, kısa kenar 518',
                   scope='Metric Outdoor Small; gerçek mesafelerle kontrol gerekir', license='Small: Apache-2.0; model kartı koşulları'),
}
DEFAULT_MODELS = ['yolo26n', 'yoloe26n', 'deimv2n', 'rfdetrnano']
EXTRA_PROMPTS = {
    'pole': 'Direk', 'bollard': 'Yol babası', 'trash can': 'Çöp kutusu',
    'barrier': 'Bariyer', 'traffic cone': 'Trafik konisi', 'electric scooter': 'Elektrikli scooter',
    'stairs': 'Merdiven', 'curb': 'Kaldırım kenarı', 'pothole': 'Çukur',
    'open manhole': 'Açık rögar', 'tree': 'Ağaç', 'tree branch': 'Ağaç dalı',
    'awning': 'Tente', 'door': 'Kapı', 'bus stop': 'Otobüs durağı',
    'crosswalk': 'Yaya geçidi', 'tactile paving': 'Hissedilebilir zemin',
}
CITY_NAMES = ['road','sidewalk','building','wall','fence','pole','traffic light','traffic sign',
              'vegetation','terrain','sky','person','rider','car','truck','bus','train','motorcycle','bicycle']
CITY_TR = ['Yol','Kaldırım','Bina','Duvar','Çit','Direk','Trafik ışığı','Trafik levhası',
           'Bitki','Arazi','Gökyüzü','Kişi','Sürücü','Araba','Kamyon','Otobüs','Tren','Motosiklet','Bisiklet']
CITY_COLORS = [(128,64,128),(244,35,232),(70,70,70),(102,102,156),(190,153,153),(153,153,153),
               (250,170,30),(220,220,0),(107,142,35),(152,251,152),(70,130,180),(220,20,60),
               (255,0,0),(0,0,142),(0,0,70),(0,60,100),(0,80,100),(0,0,230),(119,11,32)]

def coco_names():
    import yaml
    import ultralytics
    names = yaml.safe_load((Path(ultralytics.__file__).parent / 'cfg/datasets/coco.yaml').read_text(encoding='utf-8'))['names']
    return [names[i] for i in range(len(names))] if isinstance(names, dict) else names

def status(verify=False):
    import json
    from common import sha256
    try:
        lock = json.loads(LOCK_PATH.read_text(encoding='utf-8'))
    except (OSError, ValueError):
        lock = {'models': {}}
    result = {}
    for key in CATALOG:
        entry = lock['models'].get(key, {})
        files = entry.get('files', [])
        ok = bool(files)
        for f in files:
            path = ROOT / f['path']
            ok = ok and path.is_file() and path.stat().st_size == f['bytes']
            if ok and verify:
                ok = sha256(path) == f['sha256']
        python = BASE_PYTHON if key == 'depthv2' else COMPARE_PYTHON
        if key in {'deimv2n', 'pidnets'}:
            vendor = 'DEIMv2' if key == 'deimv2n' else 'PIDNet'
            ok = ok and (ROOT / 'vendor' / vendor).is_dir()
        result[key] = bool(ok and python.is_file())
    return result
