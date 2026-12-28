"""Build a compact local timetable from the published ESHOT GTFS zip. No third party modules."""
import argparse, csv, gzip, hashlib, io, struct, zipfile
from collections import defaultdict
from pathlib import Path

URL = "https://www.eshot.gov.tr/gtfs/bus-eshot-gtfs.zip"
# Fixed places, so the tool never reads or replaces another file.
ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT/"reports"/"bus.zip"
TARGET = ROOT/"app"/"src"/"main"/"assets"/"eshot.gtfs"

def build(source, target):
    archive = zipfile.ZipFile(source)
    def rows(name):
        entry, = (v for v in archive.namelist() if v.split("/")[-1] == name+".txt")
        with archive.open(entry) as f:
            for row in csv.reader(io.TextIOWrapper(f, encoding="utf-8-sig", newline="")):
                if not row: continue
                if row[0] in ("service_id","stop_id","route_id","trip_id"): continue
                yield row
    if any(n.endswith('calendar_dates.txt') for n in archive.namelist()):
        raise ValueError('Holiday overrides require import before replacing timetable')
    stops = {int(s):(name,float(lat),float(lon)) for s,name,lat,lon in rows('stops')}
    routes = {r:line for r,line,_,kind in rows('routes') if kind=="3"}
    calendar = {cid:([int(i) for i in rest[:7]], int(rest[7]),int(rest[8])) for cid,*rest in rows('calendar')}
    trips = {tid:(routes[r],int(direction),cid) for r,cid,tid,direction,*_ in rows('trips') if r in routes}
    times = defaultdict(list)
    def seconds(value):
        h,m,s=map(int,value.split(':'))
        return h*3600+m*60+s
    for tid,a,d,stop,seq,*_ in rows('stop_times'):
        if tid in trips: times[tid].append((int(seq),int(stop),seconds(a),seconds(d)))
    patterns=defaultdict(list)
    bad=0
    for tid,(line,direction,cid) in trips.items():
        data=sorted(times.pop(tid,[]))
        if len(data)<2 or any(s not in stops for _,s,_,_ in data):
            bad+=1
            continue
        # Some producers roll clocks back to 00:xx after midnight.
        seconds_list=[]
        for _,_,a,d in data:
            for t in (a,d):
                if seconds_list and t<seconds_list[-1] and seconds_list[-1]>20*3600 and t<6*3600: t+=86400
                seconds_list.append(t)
        if any(a>b for a,b in zip(seconds_list,seconds_list[1:])) or seconds_list[-1]>=48*3600:
            bad+=1
            continue
        patterns[line,direction,cid,tuple(v[1] for v in data)].append(seconds_list)
    if not patterns or bad>len(trips)*.05: raise ValueError(f"invalid trips: {bad}/{len(trips)}")
    target.parent.mkdir(parents=True,exist_ok=True)
    tmp=target.with_suffix('.part')
    with gzip.GzipFile(filename=str(tmp),mode="wb",mtime=0,compresslevel=6) as f:
        def ints(*values): f.write(struct.pack(">"+str(len(values))+"i",*values))
        def string(value):
            v=value.encode()
            ints(len(v))
            f.write(v)
        ints(0x45534831,len(stops))
        for sid,(name,lat,lon) in stops.items():
            ints(sid,round(lat*1e6),round(lon*1e6))
            string(name)
        ints(len(patterns))
        for (line,direction,cid,ids),rows_for_line in patterns.items():
            days,start,end=calendar[cid]
            string(line)
            ints(direction,start,end,sum(d<<i for i,d in enumerate(days)),len(ids),*ids,len(rows_for_line))
            for row in sorted(rows_for_line): ints(*row)
    tmp.replace(target)
    print("calendar",calendar,"stops",len(stops),"lines",len({p[0] for p in patterns}),"patterns",len(patterns),
          "trips",len(trips)-bad,"discarded",bad,"bytes",target.stat().st_size)
    print("zip",hashlib.sha256(source.read_bytes()).hexdigest(),"asset",hashlib.sha256(target.read_bytes()).hexdigest())

if __name__=="__main__":
    argparse.ArgumentParser(description=__doc__,epilog=f"Reads {SOURCE} ({URL}) and writes {TARGET}.").parse_args()
    build(SOURCE,TARGET)
