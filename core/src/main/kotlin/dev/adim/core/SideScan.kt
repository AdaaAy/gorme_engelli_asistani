package dev.adim.core

import kotlin.math.*

enum class Sector(val label:String) { OPEN("açık görünüyor"), BLOCKED("kapalı"), VETO("yüzey uygun değil"), UNKNOWN("belirsiz") }

data class ScanResult(val left:Sector,val centre:Sector,val right:Sector,val ground:Boolean,
                      val floorCells:Int,val open:List<Side> = emptyList(),
                      /** Smallest open angle on each side, and how far the tablet was turned to each side. Degrees. */
                      val leftAngle:Int?=null,val rightAngle:Int?=null,val turnedLeft:Int=0,val turnedRight:Int=0) {
    /** A side that was hardly looked at stays unknown. The observer is asked to turn further. */
    val more get()=when {
        left==Sector.UNKNOWN && turnedLeft<TURN -> Side.LEFT
        right==Sector.UNKNOWN && turnedRight<TURN -> Side.RIGHT
        else -> null
    }
    val message get()=when {
        open.isNotEmpty() -> open.joinToString(" ve ") { when(it) { Side.LEFT -> "Sol"; Side.CENTRE -> "Orta"; Side.RIGHT -> "Sağ" } }
            .plus(" taraf açık görünüyor")
        !ground -> "Zemin seçilemedi. Telefonu biraz aşağı eğ."
        more!=null -> if(more==Side.LEFT) "Daha çok sola çevir" else "Daha çok sağa çevir"
        listOf(left,centre,right).none { it==Sector.UNKNOWN || it==Sector.OPEN } -> "Açık taraf bulamadım"
        else -> "Belirsiz. Zemin yeterince ölçülemedi."
    }
    val code get()=open.joinToString("+") { it.name }.ifEmpty { "NONE" }
    companion object { const val TURN=60 }
}

/**
 * Stop-and-scan trial, shown to the sighted observer only. Never connect this to speech or tones.
 * OPEN needs measured raw floor along the whole body-width corridor and no obstacle in it.
 * Processed depth can only block. Surface labels can only cancel.
 */
class SideScan(private val radius:Float) {
    private class Votes { var n=0; var at=0L
        fun add(t:Long) { if(at==t) return; if(t-at>KEEP) n=0; n++; at=t }
        fun count(t:Long)=if(t-at<=KEEP) n else 0
    }
    private class Cell { val floor=Votes(); val raw=Votes(); val full=Votes(); val fullFloor=Votes(); val bad=Votes()
        // Stray points must not close a side: an obstacle is seen in a fair share of the frames that saw the cell.
        fun solid(t:Long):Boolean {
            val r=raw.count(t)
            val f=full.count(t)
            return r>=2 && r*4>=floor.count(t) || f>=3 && f*2>=fullFloor.count(t)
        }
    }
    private val cells=HashMap<Int,Cell>()
    private var start:View?=null
    private var ground:Ground?=null
    private var groundAt=0L
    private var open:List<Side> = emptyList()
    private var openSince=0L
    private var turnedLeft=0
    private var turnedRight=0
    val active @Synchronized get()=start!=null

    @Synchronized fun clear() { cells.clear(); start=null; ground=null; open=emptyList(); openSince=0L; turnedLeft=0; turnedRight=0 }
    @Synchronized fun begin(v:View) { clear(); start=v }

    /** Null when no scan is running or the user has left the spot where it began. */
    @Synchronized fun add(cloud:Cloud,processed:Boolean,mask:Semantics?,clock:Long):ScanResult? {
        val ref=start ?: return null
        val v=cloud.view
        val t=cloud.stamp
        if(v.session!=ref.session || hypot(v.origin.x-ref.origin.x,v.origin.z-ref.origin.z)>.6f) { clear(); return null }
        if(v.horizon>=.5f) {
            val d=v.world(0f,0f,1f)
            val yaw=Math.toDegrees(atan2(ref.right(d.x-v.origin.x,d.z-v.origin.z),ref.ahead(d.x-v.origin.x,d.z-v.origin.z)).toDouble()).toInt()
            // Turning far past a side is not looking at it.
            if(yaw in -120..0) turnedLeft=max(turnedLeft,-yaw)
            if(yaw in 0..120) turnedRight=max(turnedRight,yaw)
            if(!processed) GroundFit.find(cloud,ground)?.let { ground=it; groundAt=t }
            val g=ground?.takeIf { t-groundAt<=KEEP }
            if(g!=null) {
                // Labels are projected through their own camera pose and can only cancel, so an older mask is acceptable.
                val sem=mask?.takeIf { it.lens.view.session==v.session && clock-it.arrivalNs in 0L..1_500_000_000L &&
                    hypot(it.lens.view.origin.x-v.origin.x,it.lens.view.origin.z-v.origin.z)<.45f }
                for(p in cloud.points) {
                    val dx=p.x-ref.origin.x
                    val dz=p.z-ref.origin.z
                    val f=ref.ahead(dx,dz)
                    val x=ref.right(dx,dz)
                    if(f !in -.5f..2.6f || abs(x)>2.4f) continue
                    val h=g.height(p)
                    val solid=if(processed) h in .15f..2f else h in .10f..2f || h< -.12f
                    val level=abs(h)<=if(processed) .15f else .07f
                    if(!solid && !level) continue
                    val c=cells.getOrPut(key(x,f)) { Cell() }
                    if(solid) (if(processed) c.full else c.raw).add(t)
                    else if(processed) c.fullFloor.add(t)
                    else {
                        c.floor.add(t)
                        if(sem!=null) {
                            val id=sem.lens.label(p,sem.mask)
                            if(id==1 || id in 3 until Surface.COUNT && id!=Surface.PAVED_PATH && id!=7) c.bad.add(t)
                        }
                    }
                }
            }
        }
        return judge(t)
    }

    private class Spot(val x:Float,val f:Float,val floor:Boolean,val solid:Boolean,val bad:Boolean)
    private fun judge(t:Long):ScanResult {
        val spots=cells.map { (k,c) -> Spot((k%100-50+.5f)*CELL,(k/100-50+.5f)*CELL,c.floor.count(t)>=2,
            c.solid(t),c.bad.count(t)>=2) }.filter { it.floor || it.solid }
        fun sector(angles:IntProgression):Pair<Sector,Int?> {
            var blocked=0
            var veto=false
            for(a in angles) {
                val r=Math.toRadians(a.toDouble())
                val s=sin(r).toFloat()
                val c=cos(r).toFloat()
                val rows=Array(ROWS*3) { 0 }
                var hit=false
                var bad=0
                for(p in spots) {
                    val f=p.f*c+p.x*s
                    val x=p.x*c-p.f*s
                    if(p.solid && (f in 0f..NEAREST+ROWS*STEP+.1f && abs(x)<radius+.08f || hypot(p.x,p.f)<radius)) { hit=true; break }
                    if(!p.floor || p.solid || abs(x)>=radius || f !in NEAREST..<NEAREST+ROWS*STEP) continue
                    rows[((f-NEAREST)/STEP).toInt().coerceIn(0,ROWS-1)*3+((x+radius)/(2*radius)*3).toInt().coerceIn(0,2)]++
                    if(p.bad) bad++
                }
                if(hit) { blocked++; continue }
                if(rows.any { it<2 }) continue
                if(bad>=2) { veto=true; continue }
                return Sector.OPEN to a
            }
            return (if(blocked==angles.count()) Sector.BLOCKED else if(veto) Sector.VETO else Sector.UNKNOWN) to null
        }
        // Beside an obstacle one step away a body-width lane only fits when it leads well to the side.
        val (l,la)=sector(-25 downTo -90 step 5)
        val (m,_)=sector(-5..5 step 5)
        val (r,ra)=sector(25..90 step 5)
        val now=listOf(Side.LEFT to l,Side.CENTRE to m,Side.RIGHT to r).filter { it.second==Sector.OPEN }.map { it.first }
        if(now!=open) { open=now; openSince=t }
        return ScanResult(l,m,r,ground!=null && t-groundAt<=KEEP,spots.count { it.floor },
            if(t-openSince>=600_000_000L) open else emptyList(),la,ra,turnedLeft,turnedRight)
    }
    private fun key(x:Float,f:Float)=(floor(f/CELL).toInt()+50)*100+floor(x/CELL).toInt()+50

    companion object {
        private const val CELL=.1f
        // Long enough to turn to one side and then to the other.
        private const val KEEP=20_000_000_000L
        // An upright tablet cannot see the floor closer than this. Only obstacles are checked there.
        private const val NEAREST=.9f
        private const val STEP=.3f
        private const val ROWS=2
        const val HEADER="time_ns,source,stamp_ns,left,centre,right,ground,floor_cells,surface,shown,left_angle,right_angle,turned_left,turned_right"
    }
}
