import nbformat,os,tempfile,shutil
from pathlib import Path
os.environ['MPLBACKEND']='Agg'
base_dir=Path.cwd()
book=nbformat.read('SANPO_Karsilastirma_05_06.ipynb',as_version=4)
nbformat.validate(book)
a,b,c=[s.source for s in book.cells if s.cell_type=='code']
with tempfile.TemporaryDirectory() as temp:
    try:
        tmp=Path(temp)
        shutil.copyfile('SANPO.zip',tmp/'SANPO.zip')
        a=a.replace('from google.colab import drive','torch.set_num_threads(4)').replace("drive.mount('/content/drive')",'').replace("Path('/content/drive/MyDrive')","tmp").replace("Path('/content/sanpo_eval_56')","tmp/'work'")
        a=a.replace('nets,refs=init_models(SOURCE,DEVICE)',"""from train import model,names
SOURCE.mkdir(parents=True)
for num in (5,6):
    torch.save(dict(model=model().state_dict(),metrics=dict(epoch=num,mIoU=0),config=dict(size=list(SIZE)),classes=names),SOURCE/f'epoch_{num:02d}.pt')
nets,refs=init_models(SOURCE,DEVICE)""")
        exec(a)
        vrows=[r for r in ITEMS if r[0]=='val' and r[1]=='1'][:3]
        ids=[r for r in ITEMS if r[0]=='val' and r[1]=='0'][:2]
        ensure_data(ids,CACHE)
        ITEMS=vrows+ids
        for r in ids:stem(r).with_suffix('.png').unlink()
        exec(a[a.index('def restore_validation'):a.index('def ratios')].replace('1870','5'))
        exec(b.replace("OUT,refs)","OUT)"))
        fake=vf.copy()
        fake.loc[0,['yol','hata']]=1
        gallery(val,nets,DEVICE,fake,OUT,'test')
        assert (OUT/'test_hatalar.jpg').exists()
        assert len(vf)==10 and (OUT/'dogrulama_ozet.csv').exists()
        exec(c.replace("Path('data/stress').mkdir", "stress_rows=stress_rows[:3]\nPath('data/stress').mkdir"))
        assert len(sf)==6 and (OUT/'stres_ozet.csv').exists()
        assert ratios(np.zeros((2,8,8),dtype=int))['road_pixels']==0
        print('CHECK OK')
    finally:os.chdir(base_dir)

