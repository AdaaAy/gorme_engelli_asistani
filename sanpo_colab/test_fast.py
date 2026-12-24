import sys,os
from pathlib import Path
root=Path.cwd()
sys.path.append(str((root.parent/'.tools/sem_env/Lib/site-packages').resolve()))
import tempfile,shutil,nbformat
os.environ['MPLBACKEND']='Agg'
with tempfile.TemporaryDirectory() as t:
    try:
        tmp=Path(t)
        shutil.copyfile('SANPO.zip',tmp/'SANPO.zip')
        cache=tmp/'SANPO_onbellek'/'modeller'
        cache.mkdir(parents=True)
        shutil.copyfile('yolo26n-sem.pt',cache/'yolo26n-sem.pt')
        for p in (root.parent/'.tools/swift').iterdir():
            if p.suffix in ('.pth','.py'):shutil.copyfile(p,cache/p.name)
        book=nbformat.read('SANPO_Hizli_YOLO_Swift.ipynb',4)
        nbformat.validate(book)
        a,b,c,d=[cell.source for cell in book.cells if cell.cell_type=='code']
        a='\n'.join(l for l in a.splitlines() if not l.startswith('subprocess.check_call'))
        exec(a.replace('from google.colab import drive','torch.set_num_threads(4)').replace("drive.mount('/content/drive')","").replace("Path('/content/drive/MyDrive')","tmp").replace("Path('/content')","tmp"))
        from prepare import rows
        ITEMS=rows(True)
        BATCHES=[4,8]
        EPOCHS=2
        exec(b.replace('(7114,1870)','(671,168)').replace("TR=pack(tr,dev)","tr.paths=tr.paths[::42]; va.paths=va.paths[::25]; TR=pack(tr,'cuda')"))
        train_both(stop_after=1)
        exec(c)
        for arch in ARCHES:
            assert len(pd.read_csv(OUT/arch/'metrics.csv'))==2
        exec(d.replace("ensure_data(sr,ROOT/'SANPO_onbellek'/'stress_512')","").replace("MainSet(sr,'stress')","va"))
        assert (OUT/'stres_karsilastirma.csv').is_file()
        print('ALL CELLS OK')
    finally:os.chdir(root)
