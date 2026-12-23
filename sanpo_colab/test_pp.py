from pathlib import Path
import os,tempfile,shutil,nbformat
os.environ['MPLBACKEND']='Agg'
base_dir=Path.cwd()
book=nbformat.read('SANPO_PP_MobileSeg_Tiny.ipynb',as_version=4)
nbformat.validate(book)
a,b,c,d,e=[s.source for s in book.cells if s.cell_type=='code']
with tempfile.TemporaryDirectory() as t:
    try:
        tmp=Path(t)
        for file in ['SANPO.zip','pp_tiny_ade20k.pdparams']:
            shutil.copyfile(file,tmp/file)
        a=a.replace("from google.colab import drive","torch.set_num_threads(4)").replace("drive.mount('/content/drive')","").replace("Path('/content/drive/MyDrive')","tmp").replace("Path('/content/sanpo_pp_v1')","tmp/'work'").replace("DEVICE='cuda'","DEVICE='cpu'").replace("assert torch.cuda.is_available(),","assert True,").replace("torch.cuda.get_device_name(0)","'CPU'")
        exec(a)
        exec(b)
        ITEMS=rows(True)
        exec(c.replace('(7114,1870)','(671,168)'))
        tr.paths=tr.paths[::83]
        va.paths=va.paths[::40]
        BATCH=4
        d=d.replace('epochs=10','epochs=2')
        exec(d.replace('patience=3','patience=3,stop_after=1'))
        assert len(history)==1
        exec(d)
        assert len(history)==2
        from train import model as pid_model
        PID.mkdir(exist_ok=True,parents=True)
        for k in (5,6):
            torch.save(dict(classes=names,metrics=dict(epoch=k,mIoU=0.),model=pid_model().state_dict()),PID/f'epoch_{k:02}.pt')
        exec(e.replace("ensure_data(sr,ROOT/'SANPO_onbellek'/'stress_512')","sr=sr[:2]; ensure_data(sr,ROOT/'SANPO_onbellek'/'stress_512')"))
        assert (OUT/'stres_ozet.csv').exists() and (OUT/'dogrulama_ornek.jpg').exists()
        print('ALL CELLS OK')
    finally:os.chdir(base_dir)
