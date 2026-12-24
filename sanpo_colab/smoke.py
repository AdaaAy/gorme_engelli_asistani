from train import *
import tempfile
torch.set_num_threads(4)
a,b=Sanpo('train',True),Sanpo('val',True)
a.paths=a.paths[:4]
b.paths=b.paths[:2]
with tempfile.TemporaryDirectory() as d:
    for n in (1,2):
        h=fit(model(),a,b,Path(d),'cpu',2,n,0)
        assert len(h)==n
        print(h[-1]['loss'],h[-1]['mIoU'])
