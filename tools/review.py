"""Read only completed Adım debug sessions. No account, root or network required."""
import argparse
from pathlib import Path
import csv
import html
import io
import json
import math
import re
import subprocess
import tarfile
import tempfile
import zipfile
import shutil
from collections import Counter

import numpy as np
from PIL import Image

LEGACY = ('PID','YOLO','PP')
FOUR = (*LEGACY,'SWIFT')
OLD_FIVE = (*FOUR,'PPV')
LOCAL_FOUR = ('PID','YOLO','EVIT','PPV')
CURRENT = ('PID','YOLO','PPV')
MODELS = (*OLD_FIVE,'EVIT')
NAMES = dict(PID='PIDNet-S',YOLO='YOLO26n-sem',PP='PP-MobileSeg',SWIFT='SwiftNet-R18',PPV='PP Vistas',EVIT='EfficientViT-B1')
SURFACE_IDS = (0,1,2,5,7,9,10,11)
SESSION = re.compile(r'\d{13}-[0-9a-f]{6}')
ALLOWED = re.compile(r'(?:meta\.json|models\.json|done|(?:events|frames|health|clip|depth|depth_diagnostics|scene|signals|quality|replayed|guidance|mono|tuning|surfaces|diagnostics|rejected|distance|near|pair|walk|scan|bench)\.csv|(?:PID|YOLO|PP|SWIFT|PPV|EVIT)/\d{4}\.pgm|rgb/\d{4}\.jpg)')


def import_archive(path, folder):
    """Import only the numeric phone export, isolated from the ADB mask archive."""
    with zipfile.ZipFile(path) as archive:
        entries = archive.infolist()
        if not 1 <= len(entries) <= 40 or sum(e.file_size for e in entries)>256*1024*1024:
            raise ValueError('Beklenmeyen ZIP boyutu.')
        names=set()
        runs=set()
        for e in entries:
            run, _, name=e.filename.partition('/')
            if (e.filename in names or not SESSION.fullmatch(run) or '/' in name or
                    not ALLOWED.fullmatch(name) or e.is_dir()):
                raise ValueError('Beklenmeyen dosya adı.')
            names.add(e.filename)
            runs.add(run)
        if len(runs)>2:
            raise ValueError('Bir ZIP içinde en fazla iki oturum bulunabilir.')
        for run in runs:
            if run+'/done' not in names or run+'/meta.json' not in names:
                raise ValueError('Oturum tamamlanmamış.')
            info=archive.getinfo(run+'/meta.json')
            if info.file_size>65536:
                raise ValueError('Geçersiz oturum bilgileri.')
            meta=json.loads(archive.read(info))
            if meta.get('id')!=run or meta.get('source') not in ('ARCORE','RGB','REPLAY','AR_DAV2','AUDIO','BENCH'):
                raise ValueError('Oturum bilgileri uyuşmuyor.')
            if meta['source']=='REPLAY' and (meta.get('clip') not in runs or meta['clip']==run):
                raise ValueError('Kaynak oturum eksik.')
        folder.mkdir(parents=True,exist_ok=True)
        output=Path(tempfile.mkdtemp(prefix='adim-',dir=folder))
        for e in sorted(entries,key=lambda item:item.filename.endswith('/done')):
            dest=output/e.filename
            dest.parent.mkdir(exist_ok=True)
            with archive.open(e) as source, dest.open('xb') as target:
                shutil.copyfileobj(source,target)
        return output


def pull(folder, pictures=False, serial=None, only=None):
    adb = ['adb'] + (['-s',serial] if serial else []) + ['exec-out','run-as','dev.adim.lab.four']
    listing = subprocess.check_output(adb + ['ls','files/runs'],text=True,errors='replace')
    names = [n for n in listing.split() if SESSION.fullmatch(n)]
    if not names:
        raise RuntimeError("Tamamlanmış Adım Lab kaydı bulunamadı. USB bağlantısı ve debug kurulumu gerekli.")
    if only:
        if only not in names:
            raise ValueError('Bu oturum telefonda bulunamadı.')
        names = [only]
    for name in names:
        output = folder/name
        prefix = 'files/runs/'+name
        entries = subprocess.check_output(adb+['ls',prefix],text=True).split()
        if 'done' not in entries or ((output/'done').exists() and
                (not pictures or 'rgb' not in entries or (output/'rgb').exists())):
            continue
        parts = [x for x in entries if x in MODELS or ALLOWED.fullmatch(x) or (x=='rgb' and pictures)]
        parts.sort(key=lambda item: item=='done')
        blob = subprocess.check_output(adb+['tar','-cf','-','-C',prefix]+parts)
        with tarfile.open(fileobj=io.BytesIO(blob),mode='r:') as archive:
            for item in archive:
                if not item.isfile() or not ALLOWED.fullmatch(item.name) or item.size>50_000_000:
                    continue
                path = output/item.name
                path.parent.mkdir(exist_ok=True,parents=True)
                path.write_bytes(archive.extractfile(item).read())
        print('Alındı', name)


def rows(run, name):
    path = run/(name+'.csv')
    if not path.exists():
        return []
    with path.open(encoding='utf-8',newline='') as f:
        return list(csv.DictReader(f))


def pct(seq, q=.95):
    a = sorted(float(v) for v in seq if v is not None and v!='')
    return a[math.ceil(len(a)*q)-1] if a else None


def fmt(n):
    return '—' if n is None else f'{n:.2f}'


def ratio(a, b):
    return '—' if not b else f'%{100*a/b:.2f}'


def counts(gt, pred):
    # 0 ignored, 1 roadway, 2 sidewalk, 3 other designated ground truth.
    if gt.shape!=pred.shape or not np.isin(gt,[0,1,2,3]).all():
        raise ValueError("Referans maske boyutu veya sınıfları geçersiz")
    return np.array([np.sum((gt==1)&(pred==2)),np.sum(gt==1),
                     np.sum((gt==2)&(pred==2)),np.sum(gt==2),
                     np.sum(((gt==2)|(pred==2))&(gt!=0))],dtype=np.int64)


def comparison_models(run):
    # A failed SWIFT must never turn a four-way run into a successful legacy run.
    meta=run/'meta.json'
    info=json.loads(meta.read_text(encoding='utf-8')) if meta.is_file() else {}
    # Kayıt hangi modelleri beklediğini kendisi yazar; başarısız model listeden düşmez.
    if info.get('comparisonModels'):
        named=info['comparisonModels']
        if set(named)-set(MODELS):
            raise ValueError('Bilinmeyen karşılaştırma modeli')
        return tuple(named)
    if (run/'EVIT').is_dir():
        return LOCAL_FOUR
    if (run/'PPV').is_dir():
        return OLD_FIVE
    if info.get('schema',0)>=5 or (run/'SWIFT').is_dir():
        return FOUR
    return LEGACY


def audit(run, parent, lines):
    models=comparison_models(run)
    sets = [{p.stem for p in (run/m).glob('*.pgm')} for m in models]
    common = sorted(set.intersection(*sets))
    expected = len(rows(parent,'clip'))
    if not common:
        lines.append("Tüm modellerde ortak kayıt yok. Karşılaştırma eksik.")
        return
    lines.append(f"Ortak kare sayısı {len(common)} / {expected}.")
    if any(s != sets[0] for s in sets) or len(common)!=expected:
        lines.append("Eksik kareler var. Sıralama yapmayın.")
    totals = np.zeros((len(models),5),dtype=np.int64)
    roi = np.zeros_like(totals)
    disagreements = []
    full_disagreements = []
    labeled = 0
    gallery = []
    for stem in common:
        masks = [np.asarray(Image.open(run/m/(stem+'.pgm'))) for m in models]
        if any(x.ndim!=2 or x.shape!=masks[0].shape or
               not np.isin(x,(0,1,2) if m=='YOLO' and models==LEGACY else SURFACE_IDS).all()
               for m,x in zip(models,masks)):
            raise ValueError('Maske biçimi hatalı')
        h,w = masks[0].shape
        region = np.s_[h//2:,w//4:3*w//4]
        if models!=LEGACY:
            full_disagreements.append(float(np.any(np.stack(masks)!=masks[0],axis=0)[region].mean()))
        # Reference PNGs and older recordings only distinguish road, sidewalk and other.
        coarse = [np.where(x<=2,x,0) for x in masks]
        mismatch = np.any(np.stack(coarse)!=coarse[0],axis=0)
        value = float(mismatch[region].mean())
        disagreements.append((value,stem))
        label = parent/'labels'/(stem+'.png')
        gt = None
        if label.exists():
            with Image.open(label) as im:
                if im.mode not in ('L','P'):
                    raise ValueError('Etiketler tek kanallı PNG olmalı')
                gt = np.array(im.resize((w,h),Image.Resampling.NEAREST))
            labeled += 1
            for i,p in enumerate(coarse):
                totals[i] += counts(gt,p)
                roi[i] += counts(gt[region],p[region])
        photo = parent/'rgb'/(stem+'.jpg')
        if photo.exists():
            out = run/'compare'
            out.mkdir(exist_ok=True)
            with Image.open(photo) as im:
                source = im.convert("RGB")
                source.thumbnail((480,480))
                panels = [np.asarray(source)]
            for mask in masks if models!=LEGACY else coarse:
                ids = np.asarray(Image.fromarray(mask).resize(source.size,Image.Resampling.NEAREST))
                palette = np.array([[0,0,0],[255,88,84],[12,225,175],[0,0,0],[0,0,0],
                                    [236,93,242],[0,0,0],[156,180,76],[0,0,0],
                                    [245,105,38],[65,160,255],[255,180,69]])
                color = np.where(ids[:,:,None]==0, panels[0], .46*panels[0]+.54*palette[ids])
                panels.append(color.astype(np.uint8))
            if gt is not None:
                ids=np.asarray(Image.fromarray(gt).resize(source.size,Image.Resampling.NEAREST))
                palette=np.array([[92,92,92],[255,88,84],[12,225,175],[111,129,158]])
                panels.append((.4*panels[0]+.6*palette[ids]).astype(np.uint8))
            Image.fromarray(np.hstack(panels)).save(out/(stem+'.jpg'),quality=91)
            gallery.append((value,stem,gt is not None))
    if full_disagreements:
        lines.append(f"{len(models)} model · Sekiz sınıfta alt orta bölgenin ortalama uyuşmazlığı %{100*np.mean(full_disagreements):.2f}.")
    lines.append("Alt orta bölgede en çok uyuşmazlık görülen kareler " +
                 ', '.join(f'{s} (%{100*v:.1f})' for v,s in sorted(disagreements,reverse=True)[:5])+'.')
    lines.append("Ortak karşılaştırma yol, kaldırım ve diğer üzerinden yapılır. Ek yüzeyler diğer sayılır.")
    lines.append("Uyuşmazlık yalnız inceleme önceliğini gösterir. Çoğunluk tahmini doğru etiket kabul edilmedi.")
    lines.append(f"Referans etiketli kare sayısı {labeled}.")
    if labeled:
        lines.extend(['','| Alan | Model | Yol → kaldırım | Kaldırım yakalama | Kaldırım IoU |',
                      '|---|---|---:|---:|---:|'])
        for area, nums in [('Tam',totals),('Alt orta',roi)]:
            for model, (bad,r,tp,s,union) in zip(models,nums):
                lines.append(f'| {area} | {model} | {ratio(bad,r)} | {ratio(tp,s)} | {ratio(tp,union)} |')
    else:
        lines.append("Referans yok. Doğruluk puanı hesaplanmadı.")
    if gallery:
        lines.append(f'\n[Karşılaştırmalı kareler]({run.name}/gallery.html)')
        content = ['<!doctype html><html lang="tr"><meta charset="utf-8"><title>Adım · Kayıt</title>',
                   '<style>body{background:#09161d;color:#def;font:16px system-ui;margin:4vw}header{background:#11262e;padding:1rem 0;display:flex}b{flex:1;text-align:center;color:#57e4bd}img{width:100%}a{color:#57e4bd}</style>',
                   '<h1>Adım · Karşılaştırma</h1><p>Yeşil kaldırım, kırmızı taşıt yolu. Referansta mavi gri diğer sınıflardır. Alt orta bölgedeki uyuşmazlığa göre sıralandı.</p>']
        if models!=LEGACY:
            content.append('<p>Mor bordür, zeytin yeşili arazi, turuncu merdiven, mavi kaplamalı patika, sarı yaya geçidi. Sıralama yol, kaldırım ve diğer sınıflarına göre yapılır.</p>')
        for v,stem,truth in sorted(gallery, reverse=True):
            content.append(f'<p>Kare {html.escape(stem)} · %{v*100:.1f} uyuşmazlık · <a href="compare/{stem}.jpg">Büyüt</a></p>')
            content.append('<header><b>Kamera</b>'+''.join(f'<b>{NAMES[m]}</b>' for m in models)+('<b>Referans</b>' if truth else '')+'</header>')
            content.append(f'<img loading="lazy" src="compare/{stem}.jpg" alt="Kare {stem}">')
        (run/'gallery.html').write_text('\n'.join(content)+'</html>',encoding='utf-8')


def observer_report(scene,events,lines):
    windows=[]
    pending=None
    for event in events:
        k=event['event']
        t=int(event['time_ns'])
        if k in ('mark_target','mark_control'):
            pending=(k,t)
        elif k=='mark_end' and pending:
            windows.append((*pending,t))
            pending=None
    if not windows:
        return
    lines.extend(['','**Gözlemcinin işaretlediği aralıklar**','',
                  '| Deneme | Süre (sn) | Kare | İlk fiziksel uyarı kararı (ms) | Sonuç |',
                  '|---|---:|---:|---:|---|'])
    for kind,begin,end in windows:
        target=kind=='mark_target'
        selected=[x for x in scene if begin<=int(x['time_ns'])<=end]
        stamps=[begin]+[int(x['time_ns']) for x in selected]+[end]
        missing=(end-begin<500_000_000 or len(selected)<2 or
                 max(b-a for a,b in zip(stamps,stamps[1:]))>450_000_000 or
                 any(x['risk'] in ('UNCERTAIN','TILT','TRACKING','STALE') for x in selected))
        hits=[x for x in selected if x['risk'] in ('OBSTACLE','URGENT','DROP','APPROACH')]
        delay=(int(hits[0]['time_ns'])-begin)/1e6 if hits else None
        if hits:
            outcome='Karar var' if target else 'Olası yanlış alarm'
            if missing:
                outcome+=' · Kesintili'
        elif missing:
            outcome='Eksik veri'
        else:
            outcome='Kaçırma adayı' if target else 'Alarm yok'
        label='Engel' if target else 'Boş kontrol'
        lines.append(f'| {label} | {(end-begin)/1e9:.2f} | {len(selected)} | {fmt(delay)} | {outcome} |')
    lines.append('\nZaman, gözlemcinin tuşa dokunduğu andan ilk fiziksel risk kararına kadardır. İnsan tepki süresi, önceden var olan uyarı ve başka hedefler sonucu etkiler. Ölçüm tek başına doğru nesne eşleşmesini veya fiziksel ses gecikmesini göstermez.')


def camera_response(data,signals):
    """First camera alignment sustained for 200 ms, on the same AR reference, after a turn cue."""
    triggers={int(r['decision_ns']):int(r['time_ns']) for r in signals
              if r['event']=='direction_request' and r['decision_ns'].isdigit()}
    target=None
    accepted=[]
    attempts=0
    for row in data:
        t=int(row['time_ns'])
        ref=row.get('anchor')
        if (not ref or not row.get('local_yaw_deg') or row['risk'] in
                ('URGENT','APPROACH','STALE','TILT','TRACKING','UNCERTAIN','DROP','ROAD') or
                row.get('route') not in ('LOCAL','FOLLOW')):
            target=None
            continue
        yaw=float(row['local_yaw_deg'])
        direction=int(row['guide_deg']) if row.get('guide_deg') else None
        if target is not None:
            delta=(t-start)/1e6
            if (t-previous>450_000_000 or delta>5000 or ref!=reference or
                    (direction is not None and direction*initial<0)):
                target=None
            elif abs((yaw-target+180)%360-180)<=7:
                if aligned is None:
                    aligned=t
                if t-aligned>=200_000_000:
                    accepted.append((aligned-start)/1e6)
                    target=None
            else:
                aligned=None
        if target is None and t in triggers and direction is not None and abs(direction)>=12:
            attempts+=1
            start=triggers[t]
            initial=direction
            reference=ref
            target=yaw+direction
            aligned=None
        previous=t
    return attempts,accepted


def direction_report(data,events,lines,signals=()):
    if not data:
        return
    from collections import Counter
    lines.extend(['','**Gözetimli yön deneyi**',''])
    allowed=[row for row in data if row['guide_deg']]
    lines.append(f"Yön önerisi bulunan kararlar {len(allowed)}/{len(data)} ({ratio(len(allowed),len(data))}).")
    attempts,responses=camera_response(data,signals)
    if attempts:
        lines.append(f"\nÇift ton isteğinden telefonun yönle hizalanmasına kadar P50 {fmt(pct(responses,.5))} ms. "
                     f"İzlenen {attempts} dönüşten {len(responses)} tanesinde hizalanma ölçüldü. "
                     "En az 12° öneri, 5 sn pencere, ±7° içinde 200 ms kalma şartı. "
                     "Bu ölçüm kişinin yürüyüşünü veya sesi duyduğu anı göstermez.")
    holds=Counter(x['hold'] for x in data if x['hold'])
    states=Counter(x['route'] for x in data if x['route'])
    lines.append('Yönün bastırılma nedenleri · '+(', '.join(f'{k} {n}' for k,n in holds.items()) or '—'))
    lines.append('Rota durumu · '+', '.join(f'{k} {n}' for k,n in states.items()))
    deviation=pct([x.get('deviation_m') for x in data])
    if deviation is not None:
        lines.append(f"GPS rota sapması P95 {fmt(deviation)} m. Konum hatası da bu değeri etkiler.")
    def side(r):
        if not r['guide_deg']:
            return None
        a=int(r['guide_deg'])
        return 'left' if a<0 else 'right' if a>0 else 'centre'
    labels={'left':'Sol','centre':'Düz','right':'Sağ','blocked':'Geçiş yok'}
    pending=None
    intervals=[]
    for event in events:
        label=event['event'].removeprefix('mark_')
        stamp=int(event['time_ns'])
        if label in labels:
            pending=(label,stamp)
        if label=='end' and pending:
            intervals.append((*pending,stamp))
            pending=None
    if not intervals:
        lines.append('Gözlemci referansı yok. Yön doğruluğu hesaplanmadı.')
        return
    lines.extend(['','| Beklenen | Karar | Öneri | Ters veya hatalı öneri | İlk uyum (ms) | Veri |',
                  '|---|---:|---:|---:|---:|---|'])
    all_sent=wrong=skipped=0
    for label,begin,end in intervals:
        sample=[r for r in data if begin<=int(r['time_ns'])<=end]
        stamps=[begin]+[int(r['time_ns']) for r in sample]+[end]
        valid=(len(sample)>=3 and end-begin>=500_000_000 and
               all(0<=b-a<=450_000_000 for a,b in zip(stamps,stamps[1:])) and
               all(r['risk'] not in ('UNCERTAIN','STALE','TRACKING','TILT') for r in sample))
        sent=[r for r in sample if side(r)]
        errors=sum(side(r)!=label for r in sent)
        delay=next(((int(r['time_ns'])-begin)/1e6 for r in sent if side(r)==label),None)
        if valid:
            all_sent+=len(sent)
            wrong+=errors
        else:
            skipped+=1
        quality='Tam' if valid else 'Kesintili'
        lines.append(f'| {labels[label]} | {len(sample)} | {len(sent)} | {errors} | {fmt(delay)} | {quality} |')
    lines.append(f"\nGeçerli aralıklarda gözlemciyle uyuşmayan öneriler {wrong}/{all_sent} ({ratio(wrong,all_sent)}). "
                 f"Hesap dışı aralık sayısı {skipped}.")
    lines.append("Ölçüm karar örneklerini sayar. Önerisiz kareler paydada yoktur. Geçiş yok aralığındaki her öneri hata sayılır. "
                 "İlk uyum gözlemci işaretinden itibaren ölçülür. Kişinin dönüş süresi ayrıca ölçülmelidir.")


def depth_diagnostics_report(run,lines):
    data=rows(run,'depth_diagnostics')
    if not data:
        return
    support=next((r for r in data if r['status']=='SUPPORT'),{})
    lines.extend(['','**ARCore tanısı**',
                  f"- Raw destek: {support.get('raw_supported','bilinmiyor')}; Automatic destek: {support.get('automatic_supported','bilinmiyor')}."])
    states=Counter(r['status'] for r in data)
    lines.extend(f'- {state}: {count}' for state,count in sorted(states.items()))
    for name in ('sampled','nonzero','in_range','confident','retained'):
        values=[int(r[name]) for r in data if r.get(name,'').isdigit()]
        if values:
            lines.append(f'- {name}: toplam {sum(values)}; en yüksek {max(values)}.')
    lines.append('Destek, tracking ve geçerli derinlik farklı koşullardır. Pozitif örnek sayısı fiziksel mesafe doğruluğunu kanıtlamaz.')


def spatial_report(run,lines):
    depth_diagnostics_report(run,lines)
    scene=rows(run,'scene')
    events=rows(run,'events')
    observer_report(scene,events,lines)
    direction_report(rows(run,'guidance'),events,lines,rows(run,'signals'))
    alert_events=[e for e in events if e['event'].startswith('risk_')]
    losses=sum(e['event'] in ('risk_TRACKING','risk_STALE') for e in alert_events)
    if alert_events:
        lines.append(f"\nTakip kaybı veya eski derinlik durumuna giriş sayısı {losses}.")
    if scene:
        n=len(scene)
        def share(k):
            return ratio(sum(r[k]=='true' for r in scene),n)
        def p(k,q=.95):
            return fmt(pct([r[k] for r in scene],q))
        lines.extend(["",f"**3B algılama** · {n} güncel ölçüm",
            f"- Kareden karara P95 {p('camera_ms')} ms. Geometri hesabı P95 {p('compute_ms')} ms.",
            f"- Yüzey maskesi ile eşleşen {share('fused')}, kaldırım ve engel çakışması {share('conflict')}.",
            f"- Zemin tahmini olan {ratio(sum(bool(r['height_m']) for r in scene),n)}, önceki düzlemden gelen {share('held')}.",
            f"- Ortanca montaj yüksekliği {p('height_m',.5)} m, hız {p('speed_mps',.5)} m/sn.",
            f"- Seviye örüntüsü {share('stairs')}, açı adayı {ratio(sum(bool(r['candidate_deg']) for r in scene),n)}.",
            ""])
        if not any(r['fused']=='true' for r in scene) and rows(run,'frames'):
            lines.append("Yüzey birleşimi oluşmadı. Kamera pozu, kare yaşı, görüntü kalitesi ve takip kayıpları kontrol edilmeli.")
    if alert_events:
        base=int(alert_events[0]['time_ns'])
        lines.extend(['','| Durum | Giriş sayısı | İlk giriş (sn) |','|---|---:|---:|'])
        for key in dict.fromkeys(e['event'] for e in alert_events):
            stamps=[int(e['time_ns']) for e in alert_events if e['event']==key]
            lines.append(f"| {key[5:]} | {len(stamps)} | {(stamps[0]-base)/1e9:.2f} |")
        lines.append('\nDurum değişimleri benzersiz engel sayısı değildir. İlk durum kaydı başlangıç kabul edildi.')
    signal=rows(run,'signals')
    if signal:
        lines.extend(['','| Karardan çıkış isteğine | n | P50 ms | P95 ms |','|---|---:|---:|---:|'])
        for event in sorted(set(r['event'] for r in signal)-{'tts_done'}):
            times=[(int(r['time_ns'])-int(r['decision_ns']))/1e6 for r in signal
                   if r['event']==event and r['decision_ns'].isdigit()]
            lines.append(f"| {event} | {len(times)} | {fmt(pct(times,.5))} | {fmt(pct(times))} |")
        lines.append("\nTTS başlangıcı sistem geri çağrısıdır. Hoparlör ve titreşim motorunun fiziksel tepkisi ayrıca ölçülmelidir.")
    quality=rows(run,'quality')
    if quality:
        low=sum(int(r['detail'])<2 or int(r['contrast'])<16 or not 22<=int(r['mean'])<=242 for r in quality)
        lines.append(f"\nDüşük görüntü kalitesi örnekleri {ratio(low,len(quality))}.")
    replay=rows(run,'replayed')
    if replay:
        by_model={m:{r['sensor_ns']:r for r in replay if r['model']==m} for m in comparison_models(run)}
        common=set.intersection(*(set(rows) for rows in by_model.values()))
        lines.extend(['',f"**3B yeniden oynatma** · {len(common)} ortak derinlik zamanı",
                      '','| Model | Maske eşleşmesi | Yol uyarısı | Çakışma | Açı adayı |','|---|---:|---:|---:|---:|'])
        for model,mapping in by_model.items():
            data=[mapping[s] for s in common]
            def fraction(k,value):
                return ratio(sum(r[k]==value for r in data),len(data))
            lines.append(f"| {model} | {fraction('fused','true')} | {fraction('risk','ROAD')} | "
                         f"{fraction('conflict','true')} | {ratio(sum(bool(r['candidate_deg']) for r in data),len(data))} |")
        lines.append("\nKayıtlı kamera pozu ve nokta bulutları, ölçülmüş çıkarım süreleriyle eşleştirildi. Canlı hız ve güvenlik sonucu çıkarılamaz.")


def experiments(run,lines):
    surfaces=rows(run,'surfaces')
    if surfaces:
        for model in sorted({r.get('model','WALK8') for r in surfaces}):
            if model not in (*MODELS,'WALK8'):
                raise ValueError("Bilinmeyen yüzey modeli")
            subset=[r for r in surfaces if r.get('model','WALK8')==model]
            if model=='WALK8':
                title='SwiftNet'
                fields=('road','sidewalk','plain','striped','curb','cut','terrain','cover')
                names=('yol','kaldırım','geçit','çizgili geçit','bordür','kaldırım inişi','arazi','ızgara veya kapak')
            else:
                title='EfficientViT-B1 Cityscapes' if model=='EVIT' else ('SwiftNet-R18' if model=='SWIFT' else model)+' SANPO'
                fields=('road','sidewalk','curb','crossing','paved_path','terrain','stairs')
                names=('yol','kaldırım','bordür','yaya geçidi','kaplamalı patika','arazi','merdiven')
                if model=='EVIT':
                    fields=('road','sidewalk','terrain')
                    names=('yol','kaldırım','arazi')
            total=sum(sum(int(r[k]) for k in ('other',)+fields) for r in subset)
            shares=[ratio(sum(int(r[k]) for r in subset),total) for k in fields]
            lines.append(title+" · Tahmin edilen piksel payları · "+', '.join(f'{n} {v}' for n,v in zip(names,shares)))
        lines.append("Geç kalan maskeler de bu dağılıma dahildir. Paylar doğruluk ölçmez.")
    incidents=[]
    for event in rows(run,'events'):
        key=event['event'].removeprefix('observer_')
        if key=='undo' and incidents:
            incidents.pop()
        if key in ('help','contact','wrong_turn','intervention'):
            incidents.append(key)
    if incidents:
        lines.append(f"Gözlemci kayıtları · Temas {incidents.count('contact')}, müdahale {incidents.count('intervention')}, yanlış dönüş {incidents.count('wrong_turn')}, yardım isteği {incidents.count('help')}.")
    elif rows(run,'guidance'):
        lines.append("Gözlemci olay kaydı yok. Temassız geçiş sonucu çıkarılamaz.")
    mono=rows(run,'mono')
    if mono:
        states=('OK','SPARSE','FIT','STALE','IMAGE','THERMAL','TRACKING')
        counts={key:sum(r['state']==key for r in mono) for key in states}
        attempted=[r for r in mono if r['state'] in ('OK','FIT','STALE','TRACKING')]
        timing=fmt(pct([r['compute_ms'] for r in attempted]))
        name=mono[0].get('model','DAV2')
        lines.append(f"Tek kamera · {name} · {len(mono)} karede {counts['OK']} ölçekli sonuç, işlem P95 {timing} ms.")
        residual=pct([r.get('fit_residual') for r in mono if r['state']=='OK'],.5)
        if residual is not None:
            lines.append(f"Kabul edilen karelerde uyum içi ortalama bağıl hatanın medyanı %{100*residual:.2f}. Bağımsız mesafe referansı kullanılmadı.")
        lines.append("Durum sayıları · "+', '.join(f'{k} {v}' for k,v in counts.items() if v))
        lines.append("Ölçek kabulü mesafe doğruluğunu göstermez. Ok ve çift ton bu deneyde kapalıdır.")
    tuning=rows(run,'tuning')
    if tuning:
        train=[r for r in tuning if r['stage']=='SEARCH']
        lines.append(f"Ses ayarı · {len(train)} arama denemesi, {len(train)//7} tamamlanan tur.")
        validation=[r for r in tuning if r['stage'] in ('BASE','TUNED')]
        pairs=[]
        for a,b in zip(validation[::2],validation[1::2]):
            if a['target_deg']==b['target_deg'] and a['stage']!=b['stage']:
                pairs.append({r['stage']:float(r['normalized_error']) for r in (a,b)})
        if pairs:
            baseline=sum(p['BASE'] for p in pairs)/len(pairs)
            tuned=sum(p['TUNED'] for p in pairs)/len(pairs)
            lines.append(f"{len(pairs)} karşılaştırma çifti · Ortalama bağıl hata mevcut {baseline:.3f}, önerilen {tuned:.3f}. Düşük değer daha iyi.")
            lines.append("Telefon dönüşü ölçüldü. Yürüyüş veya işitme başarısı ölçülmedi.")
        else:
            lines.append("Geçerli karşılaştırma çifti bulunamadı.")
    obs=rows(run,'guidance')
    if obs and 'paired' in obs[0]:
        frames=[r for r in obs if r.get('sensor_ns','0')!='0']
        rms=[r['alignment_rms_m'] for r in frames if r.get('alignment_rms_m')]
        tracks=[r['path_m'] for r in frames if r.get('path_m')]
        branches=sum(bool(r.get('branch_m')) for r in frames)
        corrections=[abs(float(r['correction_m'])) for r in frames if r.get('correction_m') and float(r['correction_m'])]
        if tracks:
            lines.append(f"Uzun menzilli yüzey tahmini {len(tracks)} karede var. Medyan uzunluk {fmt(pct(tracks,.5))} m. Ayrım adayı {branches} karede var.")
        if any(r.get('route') not in ('LOCAL','',None) for r in frames):
            advance=[abs(float(r['vio_advance_m'])) for r in frames if r.get('vio_advance_m') and float(r['vio_advance_m'])]
            if advance:
                lines.append(f"GPS ölçümleri arasındaki kamera hareketi {len(advance)} karede kullanıldı. Mutlak ilerleme P95 {fmt(pct(advance))} m.")
            lines.append(f"GPS ve kamera hizalaması {len(rms)}/{len(frames)} karede kullanıldı. Medyan uyum hatası {fmt(pct(rms,.5))} m.")
            lines.append(f"Görsel düzeltme {len(corrections)} karede uygulandı. En yüksek mutlak düzeltme {fmt(max(corrections,default=None))} m.")
            values=[r['refresh'] for r in frames if r.get('refresh')]
            changes=[s for i,s in enumerate(values) if not i or values[i-1]!=s]
            lines.append(f"Rota yenileme · İstek {changes.count('REQUEST')}, güncelleme {changes.count('UPDATED')}, hata {changes.count('FAILED')}.")


def device_diagnostics(run,lines):
    records=rows(run,'diagnostics')
    if not records:
        return
    r=max(records,key=lambda x:int(x['time_ns']))
    lines.extend(['','### Derinlik kontrolü','',
                  f"Ham kare {r['raw']}, nokta içeren {r['nonempty']}. "
                  f"Takip dışı {r['no_track']}, henüz hazır değil {r['waiting']}, tekrar {r['duplicate']}.",
                  f"Gecikmiş {r['late']}, eski {r['old']}, ileri zamanlı {r['future']}, güven karesi uyuşmayan {r['pair']}.",
                  f"Örnek {r['samples']}, boş {r['missing']}, güven düşük {r['confidence']}, "
                  f"mesafe dışı {r['range']}, komşusuz {r['isolated']}, kalan {r['kept']}."])
    if not int(r['raw']):
        lines.append("Ham veri ulaşmadı. AR takibini, cihaz desteğini ve zamanlamayı inceleyin.")
    elif not int(r['nonempty']):
        lines.append("Ham veri geldi ancak tüm noktalar elendi. Bunu boş yol olarak yorumlamayın.")
    if r['compare']=='true':
        if int(r.get('pairs') or 0)>0:
            lines.append(f"Aynı zamanlı {r['pairs']} çiftin ortalama merkez kapsaması (0,2–6 m) · "
                         f"ham %{100*float(r['paired_raw']):.2f}, işlenmiş %{100*float(r['paired_full']):.2f}.")
        else:
            lines.append("Eşzamanlı çift yok. Akışları doğrudan kıyaslamayın.")
        def center(source):
            samples=[100*float(x[source+'_center']) for x in records
                     if x[source+'_center'] and x[source+'_age_ms'] and int(x[source+'_age_ms'])<=450]
            return fmt(pct(samples,.5))
        lines.append(f"İşlenmiş kare {r['full']}, bekleme {r['full_waiting']}, yinelenen veya eski {r['full_old']}. "
                     f"Güncel anlık örneklerde ortanca merkez kapsaması · ham %{center('raw')}, işlenmiş %{center('full')}. "
                     "İşlenmiş kapsama interpolasyon içerebilir. Engel doğruluğu değildir ve karara girmedi.")


def rejected_report(run,lines):
    records=rows(run,'rejected')
    if not records:
        return
    lines+=['','### Atılan ham derinlik kareleri','',
            '| Neden | Satır | Farklı görüntü | Gecikme P50 ms | Gecikme P95 ms | Dolu görüntü | Sıfır olmayan piksel | Dolu piksellerde güven ≥128 | Dolu piksel ortalama güveni |',
            '|---|---:|---:|---:|---:|---:|---:|---:|---:|']
    for reason in ('OLD','PAIR'):
        group=[r for r in records if r['reason']==reason]
        if not group:
            continue
        # ARCore may return the same image for many camera frames.
        unique=list({r['depth_ns']:r for r in group}.values())
        delays=[float(r['delay_ms']) for r in group]
        total=sum(int(r['samples']) for r in unique)
        filled=sum(int(r['nonzero']) for r in unique)
        known=[r for r in unique if r['trusted']]
        base=sum(int(r['nonzero']) for r in known)
        trust=f"%{100*sum(int(r['trusted']) for r in known)/base:.2f}" if base else '—'
        mean=f"{sum(float(r['confidence_mean_nonzero'])*int(r['nonzero']) for r in known if r['confidence_mean_nonzero'])/base:.1f}" if base else '—'
        lines.append(f"| {reason} | {len(group)} | {len(unique)} | {pct(delays,.5):.1f} | {pct(delays,.95):.1f} | "
                     f"{sum(int(r['nonzero'])>0 for r in unique)} | %{100*filled/max(1,total):.2f} | {trust} | {mean} |")
    lines.append('')
    lines.append("Yalnız ölçümdür. Bu kareler karara girmedi. PAIR satırlarında güven farklı zamana ait olabilir.")


def distance_report(run,lines):
    records=rows(run,'distance')
    if not records:
        return
    exact=sum(r['source']=='RAW' and r['pairing']=='EXACT' for r in records)
    matched=sum(r['source']=='RAW' and r['pairing']=='FRAME' for r in records)
    lines+=['','### Merkez mesafesi','',f"Zamanı birebir eşleşen {exact}, aynı kameradan eşleşen {matched} ham kare.",'',
            '| Kaynak | Kare | Mesafe veren | Ortanca m | P10 m | P90 m | Ortanca dolu piksel |','|---|---:|---:|---:|---:|---:|---:|']
    names=dict(RAW='Ham, güven ≥128',RAW_ANY='Ham, tüm güvenler',FULL='İşlenmiş')
    for source,name in names.items():
        group=[r for r in records if r['source']==source]
        if not group:
            continue
        values=[int(r['median_mm'])/1000 for r in group if r['median_mm']]
        fill=[100*int(r['used'])/max(1,int(r['samples'])) for r in group]
        cells=[f"{pct(values,p):.2f}" if values else '—' for p in (.5,.1,.9)]
        lines.append(f"| {name} | {len(group)} | {len(values)} | {' | '.join(cells)} | %{pct(fill,.5):.1f} |")
    lines.append('')
    lines.append("P10 ve P90 kareler arasındaki değişimdir. Doğruluk için metreyle ölçülen mesafeyle karşılaştırın.")


def near_report(run,lines):
    states=[(int(r['time_ns']),r['event'][5:]) for r in rows(run,'events') if r['event'] in ('near_BLIND','near_WATCH','near_NEAR')]
    if not states:
        return
    end=max([int(r['time_ns']) for r in rows(run,'near')]+[states[-1][0]])
    total=dict(BLIND=0,WATCH=0,NEAR=0)
    for (t,state),(after,_) in zip(states,states[1:]+[(end,'')]):
        total[state]+=(after-t)/1e9
    centre=[(int(r['time_ns']),int(r['median_mm'])) for r in rows(run,'distance') if r['source']=='FULL' and r['median_mm']]
    lines+=['','### Engel uyarısı denemesi','',
            f"Engel uyarısı {total['NEAR']:.1f} sn, göremiyorum {total['BLIND']:.1f} sn, sessiz ölçüm {total['WATCH']:.1f} sn.",'']
    start=states[0][0]
    for t,state in states:
        if state=='NEAR':
            before=[m for at,m in centre if 0<=t-at<=300_000_000]
            lines.append(f"- {(t-start)/1e9:.1f}. sn uyarı başladı, merkezde ölçülen {before[-1]/1000:.2f} m." if before
                         else f"- {(t-start)/1e9:.1f}. sn uyarı başladı, merkez ölçümü yok.")
    halts=[int(r['time_ns']) for r in rows(run,'events') if r['event']=='halt_ON']
    if halts:
        lines.append('- "Dur" denen anlar: '+', '.join(f"{(t-start)/1e9:.1f}. sn" for t in halts)+'.')
    lines.append('')
    lines.append("Sessiz ölçüm yolun boş olduğunu göstermez. Kaçırılan engeller yalnız gözlemci notuyla bulunur.")


def pair_report(run,lines):
    """Depth of each method in the five seconds after an observer mark, against the taped distance."""
    marks=[(int(r['time_ns']),r['event'][3:]) for r in rows(run,'events') if r['event'].startswith('at_')]
    pairs=rows(run,'pair')
    if not marks and not pairs:
        return
    lines+=['','### Derinlik karşılaştırması','',
            '| Yer | Yöntem | Kare | Ölçülen | Merkez ortanca (m) | Koridorda en yakın (m) |','|---|---|---:|---:|---:|---:|']
    table={}
    for r in rows(run,'distance'):
        if r['source'] in ('RAW','FULL'):
            table.setdefault('ARCore '+('ham' if r['source']=='RAW' else 'işlenmiş'),[]).append((int(r['time_ns']),r['median_mm'],None))
    for r in rows(run,'near'):
        table.setdefault('ARCore '+('ham' if r['source']=='RAW' else 'işlenmiş'),[]).append((int(r['time_ns']),None,r.get('reach') if r.get('floor')=='1' else ''))
    for r in pairs:
        table.setdefault(f"{r['model']} / {r['anchor']}",[]).append((int(r['time_ns']),r['centre_mm'],r['reach_m'] if r['floor']=='1' else ''))
    for t,place in marks:
        for name,group in table.items():
            inside=[x for x in group if 0<=x[0]-t<=5_000_000_000]
            centre=[x[1] for x in inside if x[1] is not None]
            seen=[int(x)/1000 for x in centre if x]
            reach=[float(x[2]) for x in inside if x[2]]
            lines.append(f"| {place} | {name} | {len(centre)} | {len(seen)} | "
                         f"{f'{pct(seen,.5):.2f}' if seen else '—'} | {f'{pct(reach,.5):.1f}' if reach else '—'} |")
    lines.append('')
    lines.append('Yer adı metreyle ölçülen santimetreyi içerir. Merkez kamera ekseni boyunca, koridor yatay ölçülür. '
                 'NONE, modelin ARCore ölçeği olmadan verdiği metredir. Bu ölçümler uyarıya girmez.')


def scan_report(run,lines):
    trials=[]
    for r in rows(run,'events'):
        m=re.fullmatch(r'truth_([A-Z+]+)_shown_([A-Z+]+)',r['event'])
        if m:
            trials.append(m.groups())
    if not trials:
        return
    wrong=undecided=0
    lines+=['','### Dur ve tara denemesi','','| # | Gerçekte açık | Ekranda | Sonuç |','|---:|---|---|---|']
    for i,(truth,shown) in enumerate(trials,1):
        sides=set() if shown in ('NONE','PENDING') else set(shown.split('+'))
        bad=bool(sides-set(truth.split('+')))
        wrong+=bad
        undecided+=not sides
        lines.append(f"| {i} | {truth} | {shown} | {'KAPALI TARAFI ÖNERDİ' if bad else 'doğru' if sides else 'öneri yok'} |")
    lines+=['',f"{len(trials)} deneme, {wrong} yanlış öneri, {undecided} önerisiz.",
            'Yanlış öneri yoksa bile bu sayı güvenliği kanıtlamaz.' if not wrong else 'Sesli yön açılmamalı.']


def walk_report(run,lines):
    data=rows(run,'walk')
    if not data:
        return
    states={}
    for r in data:
        states[r['route']]=states.get(r['route'],0)+1
    said=sum(r['event']=='route_request_0' for r in rows(run,'signals'))
    lines+=['','### Rota tarifi','',', '.join(f'{k} %{100*v/len(data):.0f}' for k,v in sorted(states.items(),key=lambda x:-x[1]))+'.',
            f'{said} rota cümlesi istendi. Dönüşlerin doğruluğu yalnız gözlemci notuyla değerlendirilir.']


def benchmark_report(run,lines):
    lines+=['','Kamera kapalı. İki yapay görüntü, 3 ısınma ve 12 ölçüm. Uyum aynı boyuttaki CPU çıktısına göredir.',
            '', '| Model | Genişlik | İstenen | Motor | P50 ms | P95 ms | En az uyum | Durum |',
            '|---|---:|---|---|---:|---:|---:|---|']
    for r in rows(run,'bench'):
        lines.append('| '+' | '.join(r[k] or '—' for k in ('model','width','requested','engine','p50_ms','p95_ms','agreement','state'))+' |')
    lines.append('CPU_FALLBACK işlemciye dönüşü, MISMATCH çıktı uyuşmazlığını belirtir. Bu süreler canlı FPS değildir.')


def summary(folder):
    lines = ['# Adım · Cihaz ölçümleri','',
             'Süreler milisaniye cinsindendir. İlk üç ısınma örneği süre dağılımına katılmadı.',
             'Yaş, sensör zamanından maskenin hazır olmasına kadardır. Fiziksel uyarı gecikmesi ölçülmedi.',
             'Alt orta bölge, karenin alt yarısı ile ortadaki yarı genişliğin kesişimidir.','']
    for run in sorted(folder.iterdir(),reverse=True):
        if not SESSION.fullmatch(run.name) or not (run/'done').exists():
            continue
        meta=json.loads((run/'meta.json').read_text(encoding='utf-8'))
        source=meta['source']
        data=[r for r in rows(run,'frames') if r['warmup']=='0']
        health=rows(run,'health')
        depth=rows(run,'depth')
        lines.extend(['',f"## {run.name} · {meta['device']} · {source}",''])
        status=(run/'done').read_text(encoding='utf-8').splitlines()
        notes={'INCOMPLETE':'Yarım kalan oturum. Tam test olarak saymayın.',
               'FAILED':'Test hatayla sonuçlandı. Yalnız tanılama için kullanın.',
               'NO_FRAMES':'Kamera karesi alınamadı.',
               'NO_MODEL':'Model sonucu alınamadı.',
               'NO_MATCH':'En az bir model için 3B eşleşme yok.',
               'NO_DEPTH':'Derinlik alınamadı. Engel performansı yorumlanamaz.'}
        if len(status)>1 and status[1] in notes:
            lines.append('**'+notes[status[1]]+'**')
        if any('error_' in x['event'] for x in rows(run,'events')):
            lines.append('Oturumda hata var. Olay günlüğünü kontrol edin.')
        if source=='BENCH':
            benchmark_report(run,lines)
            continue
        device_diagnostics(run,lines)
        rejected_report(run,lines)
        distance_report(run,lines)
        near_report(run,lines)
        pair_report(run,lines)
        walk_report(run,lines)
        scan_report(run,lines)
        experiments(run,lines)
        if source=='AUDIO':
            continue
        if data:
            lines.extend(['','| Model | Motor | n | Hazırlık P50 | Çıkarım P50 | Son işlem P50 | Toplam P50 | Toplam P95 | Yaş P95 |',
                           '|---|---|---:|---:|---:|---:|---:|---:|---:|'])
            for m,backend in sorted({(r['model'],r['backend']) for r in data}):
                subset = [r for r in data if r['model']==m and r['backend']==backend]
                if not subset:
                    continue
                nums = [fmt(pct([x[k] for x in subset],q)) for k,q in [
                    ('pre_ms',.5),('infer_ms',.5),('post_ms',.5),('total_ms',.5),('total_ms',.95),('age_ms',.95)]]
                lines.append('| '+' | '.join([m,subset[0]['backend'],str(len(subset))]+nums)+' |')
            lines.append('')
        if len(health)>=2:
            a,b=health[0],health[-1]
            dt=(int(b['time_ns'])-int(a['time_ns']))/1e9
            def hz(field):
                return (int(b[field])-int(a[field]))/dt
            thermal=max(int(x['thermal']) for x in health)
            memory=max(int(x['pss_mib']) for x in health)
            lines.append(f"Ölçüm aralığı {dt:.1f} sn. En yüksek PSS {memory} MiB, termal düzey {thermal} (−1 bilinmiyor). Pil %{a['battery_pct']} → %{b['battery_pct']}.")
            if source!='REPLAY':
                lines.append(f"Kamera teslimi {hz('camera_frames'):.2f}/sn. Maske {hz('delivered'):.2f}/sn. Meşgul işçiye gönderilmeyen {b['dropped']} kare.")
                if dt < 900:
                    lines.append("15 dakikalık ısınma testi tamamlanmadı.")
                if data:
                    age = pct([x['age_ms'] for x in data])
                    if age is None:
                        lines.append('Saat tabanı belirsiz. Yaş hedefi değerlendirilemedi.')
                    if hz('delivered') < 5 or (age is not None and age>300):
                        lines.append("Canlı hedeflerden en az biri kaçırıldı (5 maske/sn ve P95 yaş ≤300 ms).")
                    if len(data)>=60:
                        first=pct([r['total_ms'] for r in data[:30]],.5)
                        last=pct([r['total_ms'] for r in data[-30:]],.5)
                        lines.append(f"İlk ve son 30 ölçümde medyan işlem {first:.1f} → {last:.1f} ms.")
                if source=='ARCORE':
                    coverage = pct([100*float(x['coverage']) for x in depth],.5)
                    lines.append(f"Yeni ham derinlik {hz('depth_frames'):.2f}/sn. Merkez geçerli piksel medyanı {fmt(coverage)} %. Bu değer engel doğruluğu değildir.")
        else:
            lines.append("Sürdürülebilir hız için yeterli süre yok.")
        spatial_report(run,lines)
        if source=='REPLAY':
            if meta.get('rgbOnly'):
                lines.append('Yalnız kamera kaydı. Derinlik ve yön değerlendirilmedi.')
            if meta.get('schema',0)>=5:
                missing=set(comparison_models(run))-{r['model'] for r in data}
                if missing:
                    lines.append('Eksik model ölçümü · '+', '.join(sorted(missing)))
            clip = meta['clip']
            if not SESSION.fullmatch(clip):
                raise ValueError("Kayıt kimliği geçersiz")
            lines.append(f"Kaynak kayıt {clip}. Tekrar testi kamera ve ARCore yükünü içermez.")
            if any((run/m).is_dir() for m in MODELS):
                audit(run,folder/clip,lines)
            else:
                lines.append('Maske dosyası yok. Sayısal verilerden görüntü doğruluğu çıkarılamaz.')
    report=folder/'rapor.md'
    report.write_text('\n'.join(lines)+'\n',encoding='utf-8')
    return report


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--pull',action='store_true',help='ADB üzerinden bitmiş oturumları al')
    parser.add_argument('--rgb',action='store_true',help='Kaydedilmiş JPEG karelerini de bu bilgisayara al')
    parser.add_argument('--serial')
    parser.add_argument('--only',help='Yalnız seçili oturum kimliğini aktar')
    parser.add_argument('--archive',type=Path,help='Telefondan alınan sayısal ZIP raporu')
    parser.add_argument('--folder',type=Path)
    args=parser.parse_args()
    if args.archive:
        if args.pull or args.rgb or args.only or args.serial:
            parser.error('ZIP ve ADB seçeneklerini ayrı kullanın.')
        args.folder=import_archive(args.archive,args.folder or Path('reports/imported'))
    elif args.folder is None:
        args.folder=Path('reports/device')
    args.folder.mkdir(parents=True,exist_ok=True)
    if args.pull:
        pull(args.folder,args.rgb,args.serial,args.only)
    print(summary(args.folder).resolve())
