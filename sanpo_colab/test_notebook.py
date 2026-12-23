import nbformat,os,tempfile,shutil
from pathlib import Path
base=Path.cwd()
book=nbformat.read('SANPO_Ana_PIDNet.ipynb',as_version=4)
nbformat.validate(book)
blocks=[c.source for c in book.cells if c.cell_type=='code']
assert len(blocks)==5
os.environ['MPLBACKEND']='Agg'
with tempfile.TemporaryDirectory() as td:
    try:
        tmp=Path(td)
        shutil.copyfile('SANPO.zip',tmp/'SANPO.zip')
        blocks[0]=blocks[0].replace('from google.colab import drive','torch.set_num_threads(4)').replace("drive.mount('/content/drive')",'').replace("Path('/content/drive/MyDrive')","tmp").replace("Path('/content/sanpo_main_v21')","tmp/'work'")
        blocks[1]="ITEMS=[r for r in ITEMS if r[1]=='1']\n"+blocks[1]
        blocks[2]=blocks[2].replace("DEVICE='cuda'","DEVICE='cpu'").replace('assert torch.cuda.is_available(),','assert True,').replace('7114,1870','671,168').replace('BATCH=8','BATCH=2')
        blocks[3]="tr.paths=tr.paths[::170]\nva.paths=va.paths[::60]\n"+blocks[3].replace('epochs=10,workers=2','epochs=1,workers=0')
        for j,src in enumerate(blocks):
            exec(compile(src,f'cell_{j+1}','exec'),globals())
        assert (OUT/'ornekler.jpg').exists()
        assert (OUT/'egri.png').exists()
        Image.open(OUT/'ornekler.jpg').resize((560,360)).save(base.parent/'.tools'/'v2_check.jpg')
        print('CELLS OK')
    finally:
        os.chdir(base)
