import io
import json
import tarfile
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch

import numpy as np
from PIL import Image
from review import counts, summary, pull, MODELS, observer_report, import_archive, direction_report, camera_response


class TestReview(unittest.TestCase):
    def test_raw_and_smoothed_are_distinct_and_empty_is_not_clear(self):
        from review import device_diagnostics
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)
            (p/'diagnostics.csv').write_text(
                "time_ns,no_track,waiting,duplicate,old,future,pair,raw,full_waiting,full_old,full,late,samples,missing,confidence,range,isolated,kept,raw_center,full_center,raw_age_ms,full_age_ms,nonempty,compare\n"
                "10,1,0,8,0,0,0,5,3,2,12,0,100,65,35,0,0,0,0,0.9,100,100,0,true\n")
            lines=[]
            device_diagnostics(p,lines)
            self.assertIn("tüm noktalar elendi"," ".join(lines))
            self.assertIn("işlenmiş %90.00"," ".join(lines))

    def test_rejected_depth_counts_each_image_once(self):
        from review import rejected_report, ALLOWED
        self.assertTrue(ALLOWED.fullmatch('rejected.csv'))
        head=("time_ns,reason,frame_ns,depth_ns,confidence_ns,delay_ms,confidence_offset_ms,width,height,"
              "confidence_width,confidence_height,samples,nonzero,in_range,trusted,confidence_mean,confidence_mean_nonzero\n")
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)
            lines=[]
            rejected_report(p,lines)
            self.assertEqual([],lines)
            (p/'rejected.csv').write_text(head+
                "1,OLD,400000000,100000000,100000000,300.0,0.0,160,90,160,90,100,50,50,25,60,120\n"
                "2,OLD,433000000,100000000,100000000,333.0,0.0,160,90,160,90,100,50,50,25,60,120\n"
                "3,OLD,500000000,200000000,,300.0,,160,90,,,100,0,0,,,\n"
                "4,PAIR,500000000,300000000,333000000,200.0,33.0,160,90,160,90,100,0,0,0,0,\n")
            rejected_report(p,lines)
            text='\n'.join(lines)
            self.assertIn('| OLD | 3 | 2 | 300.0 |',text)
            self.assertIn('| 1 | %25.00 | %50.00 | 120.0 |',text)
            self.assertIn('| PAIR | 1 | 1 | 200.0 | 200.0 | 0 | %0.00 | — | — |',text)

    def test_distance_report_separates_sources(self):
        from review import distance_report, ALLOWED
        self.assertTrue(ALLOWED.fullmatch('distance.csv'))
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)
            (p/'distance.csv').write_text(
                "time_ns,source,pairing,frame_ns,depth_ns,delay_ms,samples,used,median_mm,p10_mm,p90_mm,orphans\n"
                "1,RAW,EXACT,9,9,0,100,0,,,,0\n"
                "2,RAW,FRAME,9,8,0,100,50,2000,1900,2100,0\n"
                "2,FULL,,9,8,0,100,100,2100,1900,2200,\n")
            lines=[]
            distance_report(p,lines)
            text='\n'.join(lines)
            self.assertIn('birebir eşleşen 1, aynı kameradan eşleşen 1',text)
            self.assertIn('| Ham, güven ≥128 | 2 | 1 | 2.00 |',text)
            self.assertIn('| İşlenmiş | 1 | 1 | 2.10 |',text)

    def test_near_report_lists_warnings_and_blind_time(self):
        from review import near_report, ALLOWED
        self.assertTrue(ALLOWED.fullmatch('near.csv'))
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)
            (p/'events.csv').write_text("time_ns,event\n0,near_BLIND\n2000000000,near_WATCH\n5000000000,near_NEAR\n")
            (p/'near.csv').write_text("time_ns,source,frame_ns,depth_ns,valid,near,close,cell,state\n6000000000,FULL,1,1,1,1,1,4,NEAR\n")
            (p/'distance.csv').write_text("time_ns,source,median_mm\n4900000000,FULL,1430\n")
            lines=[]
            near_report(p,lines)
            text='\n'.join(lines)
            self.assertIn('uyarısı 1.0 sn, göremiyorum 2.0 sn, sessiz ölçüm 3.0 sn',text)
            self.assertIn('5.0. sn uyarı başladı, merkezde ölçülen 1.43 m',text)

    def test_pair_report_compares_methods_after_a_mark(self):
        from review import pair_report, ALLOWED
        self.assertTrue(ALLOWED.fullmatch('pair.csv'))
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)
            (p/'events.csv').write_text("time_ns,event\n1000000000,at_TABLE_150\n")
            (p/'distance.csv').write_text("time_ns,source,median_mm\n500000000,FULL,900\n2000000000,FULL,4100\n2100000000,RAW,\n")
            (p/'near.csv').write_text("time_ns,source,floor,reach\n2000000000,FULL,1,1.7\n")
            (p/'pair.csv').write_text("time_ns,model,anchor,floor,centre_mm,reach_m\n2000000000,RELATIVE,RAW,1,1650,1.5\n9000000000,RELATIVE,RAW,1,9999,9.9\n")
            lines=[]
            pair_report(p,lines)
            text='\n'.join(lines)
            self.assertIn('| TABLE_150 | ARCore işlenmiş | 1 | 1 | 4.10 | 1.7 |',text)
            self.assertIn('| TABLE_150 | ARCore ham | 1 | 0 | — | — |',text)
            self.assertIn('| TABLE_150 | RELATIVE / RAW | 1 | 1 | 1.65 | 1.5 |',text)

    def test_scan_report_flags_a_closed_side(self):
        from review import scan_report, walk_report, ALLOWED
        self.assertTrue(ALLOWED.fullmatch('scan.csv') and ALLOWED.fullmatch('walk.csv'))
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)
            (p/'events.csv').write_text("time_ns,event\n1,truth_LEFT+CENTRE_shown_LEFT\n2,truth_LEFT_shown_RIGHT\n3,truth_NONE_shown_NONE\n4,truth_NONE_shown_LEFT\n5,truth_LEFT_shown_PENDING\n")
            (p/'walk.csv').write_text("time_ns,near,route\n1,WATCH,FOLLOW\n2,WATCH,FIX\n")
            (p/'signals.csv').write_text("time_ns,event,decision_ns\n1,route_request_0,route-1\n")
            lines=[]
            scan_report(p,lines); walk_report(p,lines)
            text='\n'.join(lines)
            self.assertIn('5 deneme, 2 yanlış öneri, 2 önerisiz',text)
            self.assertIn('Sesli yön açılmamalı',text)
            self.assertIn('FOLLOW %50',text)
            self.assertIn('1 rota cümlesi',text)

    def test_benchmark_report_survives_zip(self):
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp); run="1234567890123-abcdef"
            with zipfile.ZipFile(p/"speed.zip","w") as z:
                z.writestr(run+"/meta.json",json.dumps(dict(id=run,device="phone",source="BENCH")))
                z.writestr(run+"/done","1\nSAVED")
                z.writestr(run+"/bench.csv","model,width,requested,engine,p50_ms,p95_ms,agreement,state\nSWIFT,256,NN,CPU4,122,154,1,CPU_FALLBACK\n")
            target=p/"test"
            target.mkdir()
            target=import_archive(p/"speed.zip",target)
            summary(target)
            report=(target/"rapor.md").read_text(encoding="utf-8")
            self.assertIn("SWIFT | 256 | NN",report)
            self.assertIn("CPU_FALLBACK",report)

    def test_depth_diagnostics_preserve_rejection_stages(self):
        from review import depth_diagnostics_report
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            (root/'depth_diagnostics.csv').write_text(
                'status,raw_supported,automatic_supported,sampled,nonzero,in_range,confident,retained\n'
                'SUPPORT,true,true,,,,,\n'
                'LOW_CONFIDENCE,,,4,4,4,0,0\n'
                'ZERO_DEPTH,,,4,0,0,0,0\n',encoding='utf8')
            lines=[]
            depth_diagnostics_report(root,lines)
            text='\n'.join(lines)
            self.assertIn('Raw destek: true',text)
            self.assertIn('LOW_CONFIDENCE: 1',text)
            self.assertIn('nonzero: toplam 4',text)
            self.assertIn('retained: toplam 0',text)

    def test_sanpo_surface_shares_are_separate_from_walk8_and_other_engines(self):
        from review import experiments
        with tempfile.TemporaryDirectory() as tmp:
            run=Path(tmp)
            (run/"surfaces.csv").write_text(
                "other,road,sidewalk,plain,striped,curb,cut,terrain,cover,stairs,paved_path,crossing,model\n"
                "10,0,0,0,0,0,0,0,0,30,10,50,PID\n10,0,10,0,0,0,0,0,0,0,0,0,PP\n")
            lines=[]
            experiments(run,lines)
            pid=next(x for x in lines if "PID" in x)
            pp=next(x for x in lines if "PP" in x)
            self.assertIn("merdiven %30.00",pid)
            self.assertIn("yaya geçidi %50.00",pid)
            self.assertIn("kaldırım %50.00",pp)
            self.assertNotIn("SwiftNet","".join(lines))

    def test_common_masks_do_not_penalize_additional_surface_classes(self):
        from review import audit
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            (root/'clip.csv').write_text("index\n1\n")
            for model in MODELS:
                (root/model).mkdir()
                extra=0 if model=="YOLO" else 11
                Image.fromarray(np.array([[1,2],[extra,extra]],np.uint8)).save(root/model/'0001.pgm')
            lines=[]
            audit(root,root,lines)
            self.assertIn("0001 (%0.0)","".join(lines))
            Image.fromarray(np.full((2,2),12,np.uint8)).save(root/'PID/0001.pgm')
            with self.assertRaises(ValueError):
                audit(root,root,[])

    def test_legacy_and_four_way_masks_with_incomplete_new_run(self):
        from review import audit, LEGACY
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            (root/'clip.csv').write_text("index\n1\n")
            for name in LEGACY:
                (root/name).mkdir()
                Image.fromarray(np.ones((3,3),np.uint8)).save(root/name/'0001.pgm')
            lines=[]
            audit(root,root,lines)
            self.assertIn('1 / 1',''.join(lines))
            (root/'meta.json').write_text('{"schema":5}')
            lines=[]
            audit(root,root,lines)
            self.assertIn('eksik',''.join(lines))
            (root/'SWIFT').mkdir()
            for m in ('SWIFT','YOLO'):
                Image.fromarray(np.full((3,3),9,np.uint8)).save(root/m/'0001.pgm')
            lines=[]
            audit(root,root,lines)
            self.assertIn('Sekiz sınıfta',''.join(lines))
            self.assertIn('%100.00',''.join(lines))

    def test_recording_names_its_models(self):
        from review import audit, comparison_models, FOUR
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            (root/'clip.csv').write_text("index\n1\n")
            for name in FOUR:
                (root/name).mkdir()
                Image.fromarray(np.ones((3,3),np.uint8)).save(root/name/'0001.pgm')
            (root/'meta.json').write_text(json.dumps(dict(schema=6,comparisonModels=['PID','YOLO','PP','SWIFT'])))
            self.assertEqual(FOUR,comparison_models(root))
            # Çalışmayan beşinci model, eksiksiz dörtlü karşılaştırma gibi görünmemeli.
            (root/'meta.json').write_text(json.dumps(dict(schema=6,comparisonModels=list(MODELS))))
            lines=[]
            audit(root,root,lines)
            self.assertIn('eksik',''.join(lines))
            (root/'meta.json').write_text(json.dumps(dict(schema=6,comparisonModels=['PID','YENI'])))
            with self.assertRaises(ValueError):
                comparison_models(root)

    def test_efficientvit_replaces_swift_only_on_current_runs(self):
        from review import comparison_models, CURRENT, ALLOWED, OLD_FIVE
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            (root/'PPV').mkdir()
            self.assertEqual(OLD_FIVE,comparison_models(root))
            (root/'EVIT').mkdir()
            self.assertTrue(ALLOWED.fullmatch('EVIT/0001.pgm'))
            self.assertEqual(CURRENT,comparison_models(root))
            (root/'meta.json').write_text(json.dumps(dict(schema=6,comparisonModels=list(CURRENT))))
            self.assertEqual(('PID','YOLO','EVIT','PPV'),comparison_models(root))

    def test_audio_and_mono_archive(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            with zipfile.ZipFile(root/'exp.zip','w') as z:
                a='1234567890123-aaaaaa'
                b='1234567890124-bbbbbb'
                for run,source in ((a,'AUDIO'),(b,'AR_DAV2')):
                    z.writestr(run+'/meta.json',json.dumps(dict(id=run,device='sample',source=source)))
                    z.writestr(run+'/done','1\nSAVED')
                z.writestr(a+'/tuning.csv','stage,target_deg,normalized_error\nBASE,90,.7\nTUNED,90,.3\nBASE,-60,.1\n')
                z.writestr(b+'/mono.csv','state,compute_ms\nOK,120\nSPARSE,0\nSTALE,500\n')
                z.writestr(b+'/surfaces.csv','other,road,sidewalk,plain,striped,curb,cut,terrain,cover\n50,10,20,2,3,4,5,3,3\n')
                z.writestr(b+'/events.csv','time_ns,event\n1,observer_help\n2,observer_undo\n3,observer_contact\n')
            text=summary(import_archive(root/'exp.zip',root/'result')).read_text(encoding='utf8')
            self.assertIn('1 karşılaştırma çifti',text)
            self.assertIn('önerilen 0.300',text)
            self.assertIn('1 ölçekli sonuç',text)
            self.assertIn('STALE 1',text)
            self.assertIn('Temas 1',text)
            self.assertIn('yardım isteği 0',text)
            self.assertIn('bordür %4.00',text)

    def test_extended_route_counts_transitions(self):
        from review import experiments
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            (root/'guidance.csv').write_text(
                'sensor_ns,paired,route,correction_m,refresh\n1,20,OFF,0,REQUEST\n2,20,OFF,0,REQUEST\n3,21,FOLLOW,-2.4,UPDATED\n')
            lines=[]
            experiments(root,lines)
            self.assertIn('İstek 1, güncelleme 1',' '.join(lines))
            self.assertIn('2.40 m',' '.join(lines))

    def test_camera_alignment_crosses_180_and_rejects_anchor_change(self):
        data=[dict(time_ns=i*100000000,anchor='2',local_yaw_deg=str(yaw),guide_deg='24' if i==0 else '',
                   route='LOCAL',risk='OBSERVE') for i,yaw in enumerate([175,179,-161,-162,-162])]
        signal=[dict(event='direction_request',time_ns='10000000',decision_ns='0')]
        self.assertEqual(camera_response(data,signal),(1,[190.0]))
        data[2]['anchor']='3'
        self.assertEqual(camera_response(data,signal),(1,[]))

    def test_direction_report_separates_silence_and_blocked(self):
        data=[dict(time_ns=i*100000000,guide_deg=a,risk='OBSERVE',route='LOCAL',hold='' if a else 'DATA')
              for i,a in enumerate(['','-12','12','','','-18','','','0','','','',''])]
        events=[dict(time_ns=i*100000000,event='mark_'+label)
                for i,label in [(0,'left'),(5,'end'),(6,'blocked'),(12,'end')]]
        lines=[]
        direction_report(data,events,lines)
        self.assertIn('2/4 (%50.00)',' '.join(lines))
        lines=[]
        direction_report(data,[],lines)
        self.assertIn('referansı yok',' '.join(lines))

    def test_metric_zip_round_trip(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp=Path(tmp)
            source='1234567890123-aaccee'
            result='1234567890153-aaccee'
            with zipfile.ZipFile(tmp/'report.zip','w') as z:
                for run,kind in [(source,'ARCORE'),(result,'REPLAY')]:
                    meta=dict(source=kind,device='fixture',id=run,clip=source if kind=='REPLAY' else None)
                    z.writestr(run+'/meta.json',json.dumps(meta))
                    z.writestr(run+'/done','1\nINCOMPLETE')
            output=import_archive(tmp/'report.zip',tmp/'imports')
            report=summary(output).read_text(encoding='utf8')
            self.assertIn(source,report)
            self.assertIn(result,report)
            self.assertIn('Maske dosyası yok',report)
            self.assertIn('Yarım kalan oturum',report)

    def test_zip_excludes_incomplete_or_non_metric_files(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp=Path(tmp)
            run='1234567890123-aaccee'
            for extra in [None,'../frames.csv','rgb/0001.jpg','unknown.csv','PP/0001.pgm']:
                with zipfile.ZipFile(tmp/'report.zip','w') as z:
                    z.writestr(run+'/meta.json',json.dumps(dict(id=run,source='ARCORE')))
                    if extra:
                        z.writestr(run+'/done','0')
                        z.writestr(run+'/'+extra,'0')
                with self.assertRaises(ValueError):
                    import_archive(tmp/'report.zip',tmp/'imports')
            self.assertFalse((tmp/'imports').exists())

    def test_observer_windows(self):
        events=[dict(time_ns=t,event=kind) for t,kind in [
            (0,'mark_target'),(1000000000,'mark_end'),(1200000000,'mark_control'),
            (2200000000,'mark_end'),(2300000000,'mark_target'),(3500000000,'mark_end')]]
        scene=[dict(time_ns=n*100000000,risk='URGENT' if n==15 else 'OBSERVE') for n in range(23)]
        lines=[]
        observer_report(scene,events,lines)
        report=' '.join(lines)
        self.assertIn('Kaçırma adayı',report)
        self.assertIn('Olası yanlış alarm',report)
        self.assertIn('300.00',report)
        self.assertIn('Eksik veri',report)

    def test_spatial_timings_keep_physical_latency_separate(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            run=root/'1234567890123-aaccee'
            run.mkdir()
            (run/'meta.json').write_text(json.dumps(dict(source="ARCORE",device="test")))
            (run/'done').touch()
            (run/'events.csv').write_text("time_ns,event\n100,risk_URGENT\n200,risk_STALE\n")
            (run/'signals.csv').write_text("time_ns,event,decision_ns\n12000000,dispatch,1000000\n")
            (run/'scene.csv').write_text("height_m,fused,held,conflict,stairs,compute_ms,camera_ms,speed_mps,candidate_deg\n1.25,true,false,false,false,4,,0.8,0\n")
            text=summary(root).read_text(encoding='utf8')
            self.assertIn('P95 — ms',text)
            self.assertIn('11.00',text)
            self.assertIn('URGENT',text)
            self.assertIn('100.00',text)

    def test_ignore_unannotated(self):
        gt = np.array([[0,1,2,2,3]])
        p = np.array([[2,2,1,2,2]])
        self.assertEqual(counts(gt,p).tolist(),[1,1,1,2,4])

    def test_unlabelled_clip_gets_no_accuracy(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            run=root/'1234567890123-aaccee'
            clip=root/'1234567890122-bbccdd'
            run.mkdir()
            clip.mkdir()
            (clip/'clip.csv').write_text("index\n1\n")
            (run/'meta.json').write_text(json.dumps(dict(source="REPLAY",clip=clip.name,device="test")))
            (run/'done').touch()
            (run/'frames.csv').write_text('warmup,model,backend,pre_ms,infer_ms,post_ms,total_ms,age_ms\n1,PID,T,2,100,3,105,\n0,PID,T,1,2,3,6,\n')
            for m in MODELS:
                (run/m).mkdir()
                Image.fromarray(np.ones((2,2),np.uint8)).save(run/m/"0001.pgm")
            text=summary(root).read_text(encoding='utf8')
            self.assertIn("Referans yok",text)
            self.assertIn("6.00",text)
            self.assertNotIn("105.00",text)
            self.assertNotIn("IoU",text)

    def test_metrics_pull_does_not_request_photos(self):
        stream=io.BytesIO()
        with tarfile.open(fileobj=stream,mode='w') as t:
            t.addfile(tarfile.TarInfo('done'))
        with tempfile.TemporaryDirectory() as tmp, patch('subprocess.check_output') as call:
            call.side_effect=['1234567890123-aaccee','done rgb depth.csv',stream.getvalue()]
            pull(Path(tmp))
            self.assertNotIn("rgb",call.call_args.args[0])
            self.assertTrue((Path(tmp)/'1234567890123-aaccee'/'done').is_file())

    def test_partial_run_not_in_report(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            (root/'1234567890123-aaccee').mkdir()
            self.assertNotIn('aaccee',summary(root).read_text(encoding='utf8'))


if __name__=='__main__':
    unittest.main()
