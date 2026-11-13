"""One model per worker process. Predictions share RGB images and xyxy coordinates."""
import json
import math
import sys
from pathlib import Path
import numpy as np
from PIL import Image
from common import ROOT
from comparison_catalog import MODEL_DIR, EXTRA_PROMPTS, CITY_NAMES, CITY_TR, CITY_COLORS, coco_names

def detection(name, score, box, width, height, class_id):
    from media_runner import LABELS
    box=np.asarray(box,dtype=float)
    if not np.isfinite(box).all() or not math.isfinite(float(score)):
        raise ValueError('Geçersiz tespit çıktısı')
    box[[0,2]]=box[[0,2]].clip(0,width)
    box[[1,3]]=box[[1,3]].clip(0,height)
    if box[2]<=box[0] or box[3]<=box[1]:
        return None
    return {'class_id':int(class_id),'class_name':name,'label':EXTRA_PROMPTS.get(name,LABELS.get(name,name)),
            'confidence':float(score),'xyxy':box.tolist()}

class Adapter:
    def __init__(self,key,device):
        import torch
        self.torch=torch
        self.key=key
        self.device=device
        self.metadata={'precision':'float32','backend':'PyTorch','device':device}
        if key in {'yolo26n','yoloe26n'}:
            from ultralytics import YOLO, YOLOE, settings
            settings.update({'sync':False})
            path=ROOT/'models/yolo26n.pt' if key=='yolo26n' else MODEL_DIR/'yoloe-26n-seg.pt'
            self.model=(YOLO if key=='yolo26n' else YOLOE)(str(path)).to(device)
            if key=='yoloe26n':
                import clip
                self.names=coco_names()+list(EXTRA_PROMPTS)
                # Windows TorchScript's filename loader rejects non-ASCII paths.
                # A binary stream uses Python's Unicode-safe file access instead.
                with (MODEL_DIR/'mobileclip2_b.ts').open('rb') as handle:
                    encoder=torch.jit.load(handle,map_location=device).eval()
                with torch.inference_mode():
                    tokens=clip.tokenize(self.names,truncate=True).to(device)
                    features=torch.cat([encoder(batch).float() for batch in tokens.split(80)]).unsqueeze(0)
                    embeddings=self.model.model.model[-1].get_tpe(features)
                self.model.set_classes(self.names,embeddings)
                del encoder
            else:
                self.names=list(self.model.names.values())
            self.metadata['classes']=self.names
            self.metadata['segmentation_masks_used']=False
        elif key=='rfdetrnano':
            from rfdetr import RFDETRNano
            self.model=RFDETRNano(pretrain_weights=str(MODEL_DIR/'rf-detr-nano.pth'),device=device)
            self.names=self.model.class_names
            self.metadata['classes']=self.names
            self.metadata['optimization']='eager FP32, no TensorRT/compile'
        elif key=='deimv2n':
            sys.path.insert(0,str(ROOT/'vendor/DEIMv2'))
            from engine.backbone import HGNetv2
            from engine.deim import HybridEncoder, DEIMTransformer
            from engine.deim.postprocessor import PostProcessor
            from safetensors.torch import load_file
            cfg=json.loads((MODEL_DIR/'deimv2n/config.json').read_text())
            class Deim(torch.nn.Module):
                def __init__(this):
                    super().__init__()
                    this.backbone=HGNetv2(**cfg['HGNetv2'])
                    this.encoder=HybridEncoder(**cfg['HybridEncoder'])
                    this.decoder=DEIMTransformer(**cfg['DEIMTransformer'])
                    this.postprocessor=PostProcessor(**cfg['PostProcessor'])
                def forward(this,x,sizes):
                    return this.postprocessor(this.decoder(this.encoder(this.backbone(x))),sizes)
            self.model=Deim()
            weights=load_file(str(MODEL_DIR/'deimv2n/model.safetensors'))
            # HF safetensors stores shared parameters only once; restore aliases
            # from the checkpoint itself, never silently initialize missing weights.
            for name in ('up','reg_scale'):
                if 'decoder.'+name not in weights:
                    weights['decoder.'+name]=weights['decoder.decoder.'+name]
            self.model.load_state_dict(weights,strict=True)
            self.model.eval().to(device)
            self.names=coco_names()
            self.metadata['classes']=self.names
        elif key=='pidnets':
            sys.path.insert(0,str(ROOT/'vendor/PIDNet'))
            from models.pidnet import get_pred_model
            self.model=get_pred_model('pidnet-s',19)
            checkpoint=torch.load(MODEL_DIR/'PIDNet_S_Cityscapes_val.pt',map_location='cpu',weights_only=True)
            weights=checkpoint.get('state_dict',checkpoint)
            target=self.model.state_dict()
            matched={}
            for k,v in weights.items():
                for name in (k,k[6:],k.removeprefix('module.')):
                    if name in target and v.shape==target[name].shape:
                        matched[name]=v
                        break
            missing=[k for k in target if k not in matched and not k.endswith('num_batches_tracked')]
            if missing:
                raise ValueError('PIDNet ağırlıkları eksik: '+str(missing[:8]))
            self.model.load_state_dict(matched,strict=False)
            self.model.eval().to(device)
            self.metadata['classes']=CITY_NAMES
        elif key=='segformerb0':
            from transformers import AutoImageProcessor, SegformerForSemanticSegmentation
            self.processor=AutoImageProcessor.from_pretrained(MODEL_DIR/'segformerb0',local_files_only=True,use_fast=False)
            self.model=SegformerForSemanticSegmentation.from_pretrained(MODEL_DIR/'segformerb0',local_files_only=True).eval().to(device)
            self.metadata['classes']=CITY_NAMES
        elif key=='depthv2':
            from transformers import AutoImageProcessor, AutoModelForDepthEstimation
            directory=ROOT/'models/depth-anything-v2-metric-outdoor-small'
            self.processor=AutoImageProcessor.from_pretrained(directory,local_files_only=True,use_fast=False)
            self.model=AutoModelForDepthEstimation.from_pretrained(directory,local_files_only=True).eval().to(device)
        else:
            raise ValueError('Bilinmeyen model: '+key)

    def predict(self,image,threshold):
        torch=self.torch
        w,h=image.size
        with torch.inference_mode():
            if self.key in {'yolo26n','yoloe26n'}:
                r=self.model.predict(image,device=self.device,imgsz=640,conf=threshold,quantize=32,verbose=False,save=False)[0]
                items=[detection(r.names[int(row[5])],row[4],row[:4],w,h,row[5]) for row in r.boxes.data.cpu().tolist()]
                return {'detections':[d for d in items if d]}
            if self.key=='rfdetrnano':
                r=self.model.predict(image,threshold=threshold,include_source_image=False)
                # Pretrained RF-DETR emits sparse COCO IDs (person=1, bus=6).
                # Its public class_names list is dense and cannot index those IDs.
                names=r.data['class_name']
                if any(not str(name) or str(name)=='__background__' for name in names):
                    raise ValueError('RF-DETR sınıf eşlemesi geçersiz')
                items=[detection(str(n),s,b,w,h,c) for b,s,c,n in zip(r.xyxy,r.confidence,r.class_id,names)]
                return {'detections':[d for d in items if d]}
            if self.key=='deimv2n':
                x=np.array(image.resize((640,640),Image.Resampling.BILINEAR)).copy()
                x=torch.from_numpy(x).permute(2,0,1).unsqueeze(0).float().to(self.device)/255
                # Official inference sends original sizes as [width, height].
                r=self.model(x,torch.tensor([[w,h]],device=self.device))[0]
                items=[detection(self.names[int(c)],s,b,w,h,c) for b,s,c in zip(r['boxes'].cpu().tolist(),r['scores'].cpu().tolist(),r['labels'].cpu().tolist()) if s>=threshold]
                return {'detections':[d for d in items if d]}
            if self.key=='pidnets':
                scale=min(1,1024/max(w,h)); rw,rh=max(1,round(w*scale)),max(1,round(h*scale))
                x=np.array(image.resize((rw,rh),Image.Resampling.BILINEAR)).astype(np.float32)/255
                x=(x-np.array([.485,.456,.406],np.float32))/np.array([.229,.224,.225],np.float32)
                x=torch.from_numpy(x).permute(2,0,1).unsqueeze(0).to(self.device)
                pw,ph=math.ceil(rw/64)*64,math.ceil(rh/64)*64
                x=torch.nn.functional.pad(x,(0,pw-rw,0,ph-rh),mode='replicate')
                logits=self.model(x)
                logits=torch.nn.functional.interpolate(logits,size=(ph,pw),mode='bilinear',align_corners=True)[:,:,:rh,:rw]
                logits=torch.nn.functional.interpolate(logits,size=(h,w),mode='bilinear',align_corners=True)
                return {'mask':logits.argmax(1)[0].byte().cpu().numpy()}
            if self.key=='segformerb0':
                x=self.processor(images=image,return_tensors='pt',size={'height':512,'width':512}).to(self.device)
                logits=self.model(**x).logits
                logits=torch.nn.functional.interpolate(logits,size=(h,w),mode='bilinear',align_corners=False)
                return {'mask':logits.argmax(1)[0].byte().cpu().numpy()}
            x=self.processor(images=image,return_tensors='pt').to(self.device)
            pred=self.model(**x).predicted_depth
            depth=torch.nn.functional.interpolate(pred.unsqueeze(1),size=(h,w),mode='bilinear',align_corners=False)[0,0].float().cpu().numpy()
            if not np.isfinite(depth).all() or np.any(depth<0):
                raise ValueError('Geçersiz derinlik')
            return {'depth_m':depth}

def render_and_save(image,pred,out,stem):
    """Drawing and file I/O deliberately excluded from inference timing."""
    from media_runner import draw_boxes
    import cv2
    out=Path(out)
    if 'detections' in pred:
        visual=draw_boxes(image,pred['detections'])
        data=pred
    elif 'mask' in pred:
        mask=pred['mask']
        Image.fromarray(mask).save(out/f'{stem}_mask.png')
        colors=np.asarray(CITY_COLORS,dtype=np.uint8)[mask]
        visual=Image.blend(image,Image.fromarray(colors),.48)
        counts=np.bincount(mask.ravel(),minlength=19)
        data={'regions':[{'class_name':n,'label':CITY_TR[i],'percent':round(float(counts[i]/mask.size*100),2),
                          'color':list(CITY_COLORS[i])} for i,n in enumerate(CITY_NAMES) if counts[i]],
              'mask_file':f'{stem}_mask.png'}
    else:
        depth=pred['depth_m']
        np.save(out/f'{stem}_depth_m.npy',depth,allow_pickle=False)
        # Fixed shared scale, not per-image min/max; never read metres from colors.
        colors=cv2.applyColorMap(np.rint(np.clip(depth/20,0,1)*255).astype(np.uint8),cv2.COLORMAP_TURBO)
        visual=Image.fromarray(cv2.cvtColor(colors,cv2.COLOR_BGR2RGB))
        data={'center_m':float(depth[image.height//2,image.width//2]),'min_m':float(depth.min()),
              'max_m':float(depth.max()),'display_scale_m':[0,20],'depth_file':f'{stem}_depth_m.npy',
              'unit':'estimated_meters'}
    visual.save(out/f'{stem}.jpg',quality=92)
    return dict(data,visual=f'{stem}.jpg')
