import os,tempfile,shutil,nbformat,sys
from pathlib import Path
os.environ['MPLBACKEND']='Agg'
base_dir=Path.cwd()
with tempfile.TemporaryDirectory() as t:
    try:
        tmp=Path(t)
        shutil.copyfile('SANPO.zip',tmp/'SANPO.zip')
        cache=tmp/'SANPO_onbellek'/'modeller'
        cache.mkdir(parents=True)
        shutil.copyfile('yolo26n-sem.pt',cache/'yolo26n-sem.pt')
        for p in (base_dir.parent/'.tools/swift').iterdir():
            if p.suffix in ('.pth','.py'):shutil.copyfile(p,cache/p.name)
        for file in ('SANPO_YOLO26n_sem','SANPO_SwiftNet_R18'):
            print(file)
            book=nbformat.read(base_dir/(file+'.ipynb'),as_version=4)
            nbformat.validate(book)
            a,b,c,d,e=[s.source for s in book.cells if s.cell_type=='code']
            a='\n'.join(l for l in a.splitlines() if not l.startswith('subprocess.check_call'))
            a=a.replace('from google.colab import drive','torch.set_num_threads(4)').replace("drive.mount('/content/drive')","").replace("Path('/content/drive/MyDrive')","tmp").replace("Path('/content')","tmp").replace("DEVICE='cuda'","DEVICE='cpu'").replace("assert torch.cuda.is_available(),","assert True,").replace("torch.cuda.get_device_name(0)","'CPU'")
            exec(a)
            exec(b)
            ITEMS=rows(True)
            exec(c.replace('(7114,1870)','(671,168)'))
            tr.paths=tr.paths[::83]
            va.paths=va.paths[::40]
            d=d.replace('epochs=10','epochs=2')
            exec(d.replace('patience=3','patience=3,stop_after=1'))
            assert len(history)==1
            exec(d)
            assert len(history)==2
            exec(e.replace("ensure_data(sr,ROOT/'SANPO_onbellek'/'stress_512')","sr=sr[:2]; ensure_data(sr,ROOT/'SANPO_onbellek'/'stress_512')"))
            assert (OUT/'stres_ozet.csv').exists() and (OUT/'dogrulama_ornek.jpg').exists()
            print(file,'ALL CELLS OK')
    finally:os.chdir(base_dir)
