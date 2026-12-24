"""Read-only queue monitor. Updates a local HTML file while the queue runs."""
from pathlib import Path
from html import escape
import csv, json, os, time, ctypes
BASE=Path(__file__).resolve().parent.parent/'reports'/'gece'
RUN=BASE/'sanpo_v1'
PLAN=[('YOLO26n-sem',30,'Cityscapes · yeni koşu'),('SwiftNet-R18',10,'SANPO · 10. turdan'),('PIDNet-S',6,'SANPO · 5. turdan'),('PP-MobileSeg-Tiny',7,'SANPO · 3. turdan')]

def read(p,default=''):
    return p.read_text(encoding='utf-8-sig').strip() if p.is_file() else default

def table(p):
    return list(csv.DictReader(read(p).splitlines()))

def fmt(v):
    return ('%'+format(float(v)*100,'.2f').replace('.',',')) if v and v!='nan' else '—'

def report(running=True):
    status=read(RUN/'durum.txt','Sıra bekleniyor')
    done=json.loads(read(RUN/'sonuclar.json','{}'))
    complete='Bitti ·' in status
    if not running and not complete:status='Kuyruk çalışmıyor. Son kayıt • '+status
    rows=[]
    for model,n,initial in PLAN:
        folder=RUN/model
        history=table(folder/'metrics.csv')
        stress=table(folder/'stres.csv')
        best=max(history,key=lambda r:float(r['mIoU']),default={})
        candidate=json.loads(read(folder/'selection.json','{}')).get('candidate')
        cand=next((r for r in history if r['epoch']==str(candidate)),{})
        test=next((r for r in stress if r['epoch']==str(candidate)),{})
        state='Tamamlandı' if model in done else 'Çalışıyor' if running and model in status else 'Kayıt var' if history else 'Bekliyor'
        if model in read(RUN/'hatalar.json') and model not in done:state='Hatayı incele'
        title=f'<a href="sanpo_v1/{model}/metrics.csv">{model}</a>' if history else model
        rows.append(f"""<tr><td><strong>{title}</strong><small>{initial}</small></td>
        <td>{state}<small>{len(history)} / {n} tur</small></td>
        <td>{fmt(best.get('mIoU'))}<small>{'Tur '+best['epoch'] if best else ''}</small></td>
        <td>{candidate or '—'}</td><td>{fmt(cand.get('road_to_sidewalk'))}</td>
        <td>{fmt(test.get('road_to_sidewalk'))}</td></tr>""")
    refresh='<meta http-equiv="refresh" content="20">' if running and not complete else ''
    error='<p>Bir veya daha fazla eğitim için <a href="sanpo_v1/hatalar.json">hata kaydı</a> var.</p>' if (RUN/'hatalar.json').exists() else ''
    html=f"""<!doctype html><html lang="tr"><meta charset="utf-8">{refresh}
    <meta name="viewport" content="width=device-width,initial-scale=1">
    <title>SANPO · Eğitim durumu</title>
    <style>body{{background:#f3f6f9;color:#122b3b;font:16px/1.45 'Segoe UI',sans-serif;margin:6vw auto;max-width:1100px;padding:0 18px}}
    h1{{margin:8px 0 18px;font-size:32px}} header,small{{color:#526778}}small{{display:block;font-size:13px}}
    section{{background:#093448;color:white;padding:18px 22px;border-radius:12px;font-size:18px;margin-bottom:26px}}
    p{{max-width:840px}}div{{overflow:auto}}table{{background:white;border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums}}
    th,td{{padding:16px;text-align:right;border-bottom:1px solid #dee6ed}}th{{font-size:14px;background:#e6edf4}}
    td:nth-child(-n+2),th:nth-child(-n+2){{text-align:left}}a{{color:#006b67}}footer{{margin-top:25px;font-size:14px;color:#526778}}</style>
    <header>SANPO &nbsp; / &nbsp; RTX 4070 &nbsp; / &nbsp; {time.strftime('%d.%m.%Y · %H:%M:%S')}</header>
    <h1>Yerel eğitim · {len(done)} / 4 model tamamlandı</h1>
    <section>{escape(status)}</section>{error}<div><table>
    <thead><tr><th>Model ve başlangıç</th><th>Bu koşu</th><th>En iyi mIoU ↑</th><th>Aday tur</th>
    <th>Yol → kaldırım ↓<br>Doğrulama</th><th>Yol → kaldırım ↓<br>Stres</th></tr></thead>
    <tbody>{''.join(rows)}</tbody></table></div>
    <p>Aday tur, en yüksek doğrulama mIoU puanına en fazla 1 yüzde puanı uzaklıktaki turlar arasından en az yol → kaldırım hatası yapan turdur. Stres sonucu model tamamlandığında eklenir.</p>
    <p>Tur sayıları bu koşudan başlar. Erken durdurma devrede. Model adına tıklayarak tur ölçümlerini açabilirsin.</p>
    <footer>7.114 eğitim · 1.870 doğrulama · 419 stres karesi &nbsp; / &nbsp; <a href="sanpo_v1/durum.txt">Son işlem</a> &nbsp; / &nbsp; <a href="sanpo_v1/">Kayıtlar</a></footer></html>"""
    tmp=BASE/'durum.html.part'
    tmp.write_text(html,encoding='utf8')
    tmp.replace(BASE/'durum.html')
    return complete

if __name__=='__main__':
    proc=json.loads(read(RUN/'process.json'))['pid']
    handle=ctypes.windll.kernel32.OpenProcess(0x00100000,False,proc)
    if not handle:raise RuntimeError('Eğitim işlemi bulunamadı')
    while True:
        active=ctypes.windll.kernel32.WaitForSingleObject(handle,0)==258
        try:
            if report(active) or not active:break
        except (PermissionError,ValueError):pass
        time.sleep(15)
    ctypes.windll.kernel32.CloseHandle(handle)
