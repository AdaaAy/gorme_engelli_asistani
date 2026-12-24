package dev.adim.core

import kotlin.math.*

private const val OBSTACLE_RANGE=2.5f

enum class Risk(val text:String,val priority:Int) {
    OBSERVE("Ölçüm sürüyor",0), UNCERTAIN("Veri yetersiz",1), TRACKING("Konum takibi yok",1),
    STALE("Derinlik güncel değil",1), TILT("Kamera açısını düzeltin",1),
    STAIRS("Merdiven olabilir. Geçiş doğrulanmadı",2),
    CROSSING("Yaya geçidi olabilir. Geçiş doğrulanmadı",2),
    CURB("Bordür olabilir",2), CURB_CUT("Kaldırım inişi olabilir",2),
    ROAD("Taşıt yolu olasılığı",2), OBSTACLE("Olası engel",3), DROP("Seviye farkı",4),
    APPROACH("Hareketli engel",4), URGENT("Yakın tehlike",5)
}

enum class Side(val nameTr:String) { LEFT("Solda"), CENTRE("Önde"), RIGHT("Sağda") }

data class Alert(val risk:Risk, val side:Side=Side.CENTRE, val band:Band=Band.UNKNOWN,
                 val distance:Float?=null, val ttc:Float?=null,val note:String?=null) {
    val message:String get() = note ?: when {
        risk.priority<3 -> risk.text
        band==Band.DROP -> "${side.nameTr} seviye düşüşü olabilir"
        band==Band.HEAD -> "${side.nameTr} baş hizasında engel"
        band==Band.LOW -> "${side.nameTr} alçak engel"
        risk==Risk.APPROACH -> "${side.nameTr} yaklaşan engel"
        risk==Risk.URGENT -> "${side.nameTr} yakın engel"
        else -> "${side.nameTr} olası engel"
    }
}

data class Passage(val angle:Int, val observedWidth:Float,val clearance:Float=0f)
data class Scene(
    val stamp:Long, val alert:Alert, val coverage:Float, val points:Int,
    val cameraHeight:Float?=null, val slope:Float?=null, val fit:Float?=null,
    val speed:Float?=null, val obstacleCount:Int=0, val moving:Int=0,
    val fused:Boolean=false, val roadShare:Float?=null, val sidewalkShare:Float?=null,
    val passage:Passage?=null, val radar:List<Blip> = emptyList(),
    val stepPattern:Boolean=false, val conflict:Boolean=false, val floorHeld:Boolean=false,
    val gap:Float?=null,val guide:Guide=Guide(),val route:RouteHint=RouteHint(),
    val outlook:Outlook?=null
)

data class Settings(val bodyWidth:Float=.56f,val margin:Float=.14f) {
    init { require(bodyWidth in .35f..1f && margin in .08f.. .5f) }
    val radius get()=bodyWidth/2+margin
}

/** Search only observed corridors. A GPS preference cannot override a veto. */
internal object Paths {
    private val directions=(-48..48 step 6).sortedBy { abs(it) }
    fun search(blips:List<Blip>,radius:Float,aim:Int?=null,previous:Int?=null,avoidForward:Boolean=false,
               path:Int?=null):Passage? {
        var best:Passage?=null
        var bestScore=Float.POSITIVE_INFINITY
        for (angle in directions) {
            if(avoidForward && angle==0) continue
            if(aim!=null && abs(angle-aim)>30) continue
            val r=Math.toRadians(angle.toDouble())
            val s=sin(r).toFloat()
            val c=cos(r).toFloat()
            val known=IntArray(6)
            var blocked=false
            var left=Float.POSITIVE_INFINITY
            var right=Float.POSITIVE_INFINITY
            for (p in blips) {
                val f=p.forward*c+p.side*s
                if (f !in .01f..OBSTACLE_RANGE) continue
                val x=p.side*c-p.forward*s
                if (p.band!=Band.FLOOR || p.surface==1 || p.surface>2) {
                    if (abs(x)<radius+.08f || hypot(p.side,p.forward)<radius+.08f) { blocked=true; break }
                    if (x<0) left=min(left,-x) else right=min(right,x)
                } else if (p.fresh && p.surface==2 && f in .65f..<2.15f && abs(x)<radius) {
                    val row=((f-.65f)/.25f).toInt().coerceIn(0,5)
                    val lane = when { x< -radius*.45f -> 1; x>radius*.45f -> 4; else -> 2 }
                    known[row] = known[row] or lane
                }
            }
            if (!blocked && known.all { it==7 }) {
                val spare=(min(left,right)-radius-.08f).coerceIn(0f,.45f)
                val score=abs(angle)*.55f+abs(angle-(aim ?: path ?: 0))*.85f-spare*16f+
                    (path?.let { abs(angle-it)*.66f } ?: 0f)+
                    (previous?.let { min(24,abs(angle-it))*.40f } ?: 0f)
                if(score<bestScore) {
                    bestScore=score
                    best=Passage(angle,2*radius,spare)
                }
            }
        }
        return best
    }

    fun gap(blips:List<Blip>):Float? {
        var width=Float.POSITIVE_INFINITY
        val l=FloatArray(12) { Float.POSITIVE_INFINITY }
        val r=l.copyOf()
        for (p in blips) {
            if (p.band==Band.FLOOR || p.forward !in .25f..<3f) continue
            val i=(p.forward*4).toInt()
            if (p.side<0) l[i]=min(l[i],-p.side) else r[i]=min(r[i],p.side)
        }
        for(i in l.indices) width=min(width,l[i]+r[i]-.10f)
        return width.takeIf { it.isFinite() }?.coerceAtLeast(0f)
    }
}

class Navigator(private val settings:Settings=Settings()) {
    private val horizon=Horizon()
    private val stability=Stability()
    private val map=LocalMap()
    private val motion=Motion()
    private var lastView:View?=null
    private var last=0L
    private var floor:Ground?=null
    private var fittedAt=0L
    private var roadHits=0
    private var lastRoadMask=0L
    private var feature:Risk?=null
    private var featureMask=0L
    private var featureConfirmed=false

    fun reset() {
        map.clear(); motion.reset(); stability.clear(); lastView=null; last=0L
        horizon.clear()
        floor=null; fittedAt=0; roadHits=0; lastRoadMask=0
        feature=null; featureMask=0L; featureConfirmed=false
    }

    fun update(cloud:Cloud,mask:Semantics?,clock:Long,route:RouteHint=RouteHint()):Scene? {
        val t=cloud.stamp
        val v=cloud.view
        val o=v.origin
        val old=lastView
        if (t<=0 || (old?.session==v.session && t<=last)) return null
        if (old!=null) {
            val delta=(t-last)/1e9f
            if (old.session!=v.session || delta>.4f ||
                hypot(o.x-old.origin.x,o.z-old.origin.z)>.22f+delta*3.5f ||
                abs(o.y-old.origin.y)>.35f || v.fx*old.fx+v.fz*old.fz<.70f) reset()
        }
        last=t; lastView=v
        if (v.horizon<.60f) {
            reset()
            return Scene(t,Alert(Risk.TILT),cloud.coverage,cloud.points.size)
        }
        val sem=mask?.takeIf { it.aligned(v,t,clock) }
        if (t-fittedAt>350_000_000L) floor=null
        val fit=GroundFit.find(cloud,floor)
        if (fit!=null) { floor=fit; fittedAt=t }
        val g=floor
        val cells=map.update(cloud,g,sem)
        val tracks=motion.update(t,o,cells)
        val blips=ArrayList<Blip>()
        var roads=0
        var walks=0
        val special=IntArray(Surface.COUNT)
        var ground=0
        var conflict=false
        val stepBins=IntArray(15)
        val elevated=HashSet<Pair<Float,Float>>()
        for (c in cells) if(c.solid && c.confirmed) elevated.add(c.x to c.z)
        for (c in cells) {
            val x=v.right(c.x-o.x,c.z-o.z)
            val f=v.ahead(c.x-o.x,c.z-o.z)
            if (f !in .08f..4f || abs(x)>2.8f) continue
            blips.add(Blip(x,f,c.band,c.surface,c.fresh))
            if (abs(x)>settings.radius || f>2.9f || !c.fresh) continue
            if (c.band==Band.LOW && c.confirmed) stepBins[(f*5).toInt()]++
            if (c.band!=Band.FLOOR || !c.confirmed) continue
            ground++
            if (c.surface==1) roads++
            if (c.surface in 3 until Surface.COUNT) special[c.surface]++
            if (c.surface==2) {
                walks++
                if (elevated.contains(c.x to c.z)) conflict=true
            }
        }
        val roadShare=if (ground>=5 && sem!=null) roads.toFloat()/ground else null
        val walkShare=if (ground>=5 && sem!=null) walks.toFloat()/ground else null
        if (roadShare!=null && roadShare>=.35f && roads>=4) {
            if (lastRoadMask!=sem?.captureNs) { roadHits++; lastRoadMask=sem?.captureNs ?: 0L }
        } else roadHits=0
        val speed=if(motion.samples>=3) hypot(motion.vx,motion.vz) else null
        val usable=cloud.coverage>=.045f && fit!=null && ground>=5
        val detected=when {
            !usable || sem==null -> null
            special[Surface.STAIRS]>=3 -> Risk.STAIRS
            special[3]+special[4]+special[Surface.CROSSING]>=4 -> Risk.CROSSING
            special[5]>=3 -> Risk.CURB
            special[6]>=3 -> Risk.CURB_CUT
            else -> null
        }
        val stamp=sem?.captureNs ?: 0L
        if(detected!=feature || detected==null) featureConfirmed=false
        else if(stamp-featureMask in 1..400_000_000L) featureConfirmed=true
        else if(stamp!=featureMask) featureConfirmed=false
        feature=detected
        featureMask=stamp
        val outlook=if(usable && fit!=null && sem!=null && route.canGuide)
            horizon.update(v,fit,sem,route) else null
        val hazard=collision(v,tracks,speed)
        val alert=hazard ?: when {
            roadHits>=2 && usable -> Alert(Risk.ROAD)
            featureConfirmed && detected!=null -> Alert(detected)
            !usable || sem==null -> Alert(Risk.UNCERTAIN)
            else -> Alert(Risk.OBSERVE)
        }
        val aligned = speed==null || speed<.25f || v.ahead(motion.vx,motion.vz)/speed>.90f
        val steps=stepBins.count { it>=2 }>=2
        val veto=when {
            alert.risk.priority>=4 -> Hold.DANGER
            !usable || sem==null -> Hold.DATA
            roadHits>0 || conflict || steps || detected!=null -> Hold.SURFACE
            !aligned -> Hold.MOTION
            !route.canGuide -> Hold.ROUTE
            else -> null
        }
        val candidate=if(veto==null) {
            val predicted=ArrayList(blips)
            for (track in tracks) if (track.moving) {
                for (part in track.cluster.parts) for (j in 1..8) {
                    val dx=part.x-o.x+track.vx*j*.20f
                    val dz=part.z-o.z+track.vz*j*.20f
                    predicted.add(Blip(v.right(dx,dz),v.ahead(dx,dz),part.band,0,false))
                }
            }
            Paths.search(predicted,settings.radius,route.aim,stability.last,alert.risk==Risk.OBSTACLE,outlook?.angle)
        } else null
        val guide=stability.next(candidate?.angle,t,sem?.captureNs,veto)
        return Scene(t,alert,cloud.coverage,cloud.points.size,g?.height(o),g?.slopeDegrees,g?.support,
            speed,tracks.size,tracks.count { it.moving },sem!=null,roadShare,walkShare,candidate,
            blips,steps,conflict,fit==null && g!=null,Paths.gap(blips),guide,route,outlook)
    }

    private fun collision(v:View,tracks:List<Track>,speed:Float?):Alert? {
        val egoX=if (speed!=null && speed>.20f) motion.vx else 0f
        val egoZ=if (speed!=null && speed>.20f) motion.vz else 0f
        var best:Alert?=null
        var least=Float.MAX_VALUE
        for (track in tracks) {
            val moving=track.moving && track.cluster.band!=Band.DROP
            val dx=egoX-if(moving) track.vx else 0f
            val dz=egoZ-if(moving) track.vz else 0f
            val vel2=dx*dx+dz*dz
            val radius=settings.radius+.075f
            for (c in track.cluster.parts) {
                val x=c.x-v.origin.x
                val z=c.z-v.origin.z
                val f=v.ahead(x,z)
                val side=v.right(x,z)
                if (f<.05f) continue
                val d=hypot(x,z)
                val proj=x*dx+z*dz
                val disc=proj*proj-vel2*(d*d-radius*radius)
                val ttc=when {
                    d<=radius -> 0f
                    vel2>.04f && proj>0 && disc>=0 -> (proj-sqrt(disc))/vel2
                    else -> null
                }
                val imminent=ttc!=null && ttc<=2.2f
                if ((abs(side)>radius || f>OBSTACLE_RANGE) && !imminent) continue
                // A dense near obstruction is not delayed by the second-frame gate.
                if (!c.confirmed && track.hits<2 && !(d<.85f && track.cluster.parts.size>=3)) continue
                val risk=when {
                    d<.85f || (ttc!=null && ttc<1.05f) -> Risk.URGENT
                    c.band==Band.DROP -> Risk.DROP
                    moving && imminent -> Risk.APPROACH
                    else -> Risk.OBSTACLE
                }
                val cost= -risk.priority*20f + min(ttc ?: 9f,9f)+d
                if (cost<least) {
                    least=cost
                    val direction=when { side<-.24f -> Side.LEFT; side>.24f -> Side.RIGHT; else -> Side.CENTRE }
                    best=Alert(risk,direction,c.band,d,ttc)
                }
            }
        }
        return best
    }
}
