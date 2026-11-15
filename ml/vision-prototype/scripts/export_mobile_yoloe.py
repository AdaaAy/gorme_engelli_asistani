"""Export fixed 97-class YOLOE detection output; validate against PyTorch before packaging."""
import json,time,shutil
import numpy as np
import torch,onnx,onnxruntime as ort
from common import ROOT,sha256,write_json
from comparison_adapters import Adapter
from comparison_catalog import EXTRA_PROMPTS

def main():
 torch.set_num_threads(4)
 assets=ROOT/'android/app/src/main/assets'
 lock=json.loads((ROOT/'comparison-models.lock.json').read_text(encoding='utf-8'))
 for entry in lock['models']['yoloe26n']['files']:
  path=ROOT/entry['path']
  assert path.stat().st_size==entry['bytes'] and sha256(path)==entry['sha256'],str(path)
 adapter=Adapter('yoloe26n','cpu')
 model=adapter.model.model.eval()
 head=model.model[-1]
 head.end2end=True
 head.export=True
 head.format='onnx'
 class Boxes(torch.nn.Module):
  def __init__(self,m): super().__init__();self.m=m
  def forward(self,x):
   output=self.m(x)
   if isinstance(output,tuple): output=output[0]
   return output[:,:,:6]
 wrapper=Boxes(model).eval()
 x=np.fromfile(assets/'sample_yolo.bin',dtype=np.float32).reshape(1,3,320,320)
 tensor=torch.from_numpy(x)
 with torch.inference_mode(): expected=wrapper(tensor).numpy()
 assert expected.shape==(1,300,6),expected.shape
 target=assets/'yoloe26n-97-320.onnx'
 with torch.inference_mode():
  torch.onnx.export(wrapper,tensor,str(target),input_names=['images'],output_names=['detections'],opset_version=17,dynamo=False,external_data=False)
 onnx.checker.check_model(str(target))
 options=ort.SessionOptions();options.intra_op_num_threads=2;options.inter_op_num_threads=1
 session=ort.InferenceSession(str(target),options,providers=['CPUExecutionProvider'])
 actual=session.run(None,{'images':x})[0]
 assert np.isfinite(actual).all()
 strong=expected[0][expected[0,:,4]>.25]
 assert len(strong)>0
 for row in strong:
  candidates=actual[0][(actual[0,:,5]==row[5])&(actual[0,:,4]>.2)]
  assert len(candidates)>0 and np.min(np.max(np.abs(candidates[:,:4]-row[:4]),axis=1))<1
 assert any((r[4]>.25 and int(r[5])==5) for r in actual[0]),'sample bus missing'
 for _ in range(3):session.run(None,{'images':x})
 timings=[]
 for _ in range(30):
  start=time.perf_counter();session.run(None,{'images':x});timings.append((time.perf_counter()-start)*1000)
 manifest=json.loads((assets/'models.json').read_text(encoding='utf-8'))
 manifest['models']['yoloe']={'file':target.name,'bytes':target.stat().st_size,'sha256':sha256(target),'input_shape':[1,3,320,320],'output_shape':[1,300,6],'labels':{str(i):EXTRA_PROMPTS.get(n,n) for i,n in enumerate(adapter.names)},'numerical_check':'strong_boxes_match_within_1_input_pixel','sample_bus_class_id':5,'sample_reference_boxes':strong.tolist(),'desktop_cpu_inference_ms':{'mean':float(np.mean(timings)),'p95':float(np.percentile(timings,95))},'scope':'fixed 97 prompts; boxes only; not field accuracy or phone performance'}
 write_json(assets/'models.json',manifest)
 shutil.copyfile(assets/'sample_yolo.bin',assets/'sample_yoloe.bin')
 write_json(ROOT/'reports/mobile-yoloe-export.json',manifest['models']['yoloe'])
 print(json.dumps(manifest['models']['yoloe'],ensure_ascii=False,indent=2))
if __name__=='__main__':main()
