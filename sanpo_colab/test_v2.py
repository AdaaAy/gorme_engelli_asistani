from pathlib import Path
import tempfile,os,sys
base=Path.cwd()
for file in ['v2_data.py','v2_model.py']:
    exec((base/file).read_text(encoding='utf-8'))
torch.set_num_threads(4)
with tempfile.TemporaryDirectory() as d:
    try:
        tmp=Path(d)
        items=open_package(base,tmp/'work')
        import prepare
        from train import names
        train=[r for r in items if r[0]=='train' and r[1]=='0'][:2]
        val=[r for r in items if r[0]=='val' and r[1]=='0'][:2]
        sample=train+val
        if '--skip' not in sys.argv:
            cache=tmp/'cache'
            ensure_data(sample,cache,2,2)
            for r in sample:stem(r).with_suffix('.jpg').unlink()
            originally=prepare.pair
            def fail(row):raise AssertionError(row)
            prepare.pair=fail
            ensure_data(sample,cache,2,2)
            prepare.pair=originally
            for r in sample:assert read_pair(stem(r))[0].size==SIZE
        pilot=prepare.rows(True)
        totals,frames,pairs=audit_data(pilot,tmp)
        w=class_weights(totals[0])
        print(totals,w,pairs[0])
        tr=MainSet(pilot,'train')
        va=MainSet(pilot,'val')
        tr.paths=tr.paths[::170]
        va.paths=va.paths[::60]
        print(tr[0][0].shape)
        assert tr[0][0].shape==(3,288,512)
        torch.manual_seed(11)
        z=torch.randn(2,8,4,4,requires_grad=True)
        y=torch.randint(0,8,(2,4,4))
        y[:,0]=255
        loss=objective(z,y,w,.4)
        loss.backward()
        assert (z.grad[:,:,0]==0).all() and torch.isfinite(z.grad).all()
        opts=dict(device='cpu',batch=2,epochs=2,workers=0)
        net,h=run_main(tr,va,w,tmp/'demo',stop_after=1,**opts)
        assert len(h)==1
        net,h=run_main(tr,va,w,tmp/'demo',**opts)
        assert len(h)==2
        for key,row in zip(('best','candidate'),choose(h)):
            assert torch.load(tmp/'demo'/(key+'.pt'),weights_only=True)['metrics']['epoch']==row['epoch']
        _,h2=run_main(tr,va,w,tmp/'full',**opts)
        assert abs(h[-1]['loss']-h2[-1]['loss'])<1e-5
        assert choose([dict(mIoU=m,road_to_sidewalk=r) for m,r in [(.5,.2),(.495,.1),(.48,.05)]])[1]['mIoU']==.495
        try:run_main(tr,va,w,tmp/'demo',mode='control',**opts)
        except ValueError:pass
        else:raise AssertionError('settings')
        print('TEST OK')
    finally:
        os.chdir(base)
