package dev.adim.core

import kotlin.math.*

data class Geo(val lat:Double,val lon:Double) {
    init { require(lat in -85.0..85.0 && lon in -180.0..180.0) { "Koordinatlar geçersiz" } }
    fun east(p:Geo) = (p.lon-lon)*111195*cos(Math.toRadians(lat))
    fun north(p:Geo) = (p.lat-lat)*111195
    fun distance(p:Geo) = hypot(east(p),north(p))
    fun bearing(p:Geo) = Math.toDegrees(atan2(east(p),north(p)))
}
fun signedDegrees(value:Double):Double = ((value%360+540)%360)-180
data class Fix(val point:Geo,val accuracy:Float,val time:Long) {
    fun usable(now:Long)=accuracy>0 && accuracy<=12f && now-time in 0L..4_000_000_000L
}
data class Heading(val degrees:Double,val time:Long)
/** Walking direction from GPS movement, for when the compass cannot be trusted. It says nothing while standing. */
fun courseHeading(degrees:Float,speed:Float,error:Float?,time:Long,now:Long):Heading? =
    if(!degrees.isFinite() || !(speed>=.7f) || error!=null && !(error<=35f) || now-time !in 0L..2_500_000_000L) null
    else Heading(degrees.toDouble(),now)
enum class RouteState(val label:String) {
    LOCAL("Yerel deney"), FIX("Güncel ve hassas GPS bekleniyor"), COMPASS("Yön bekleniyor. Yürüdükçe belirlenir."),
    FOLLOW("Rota izleniyor"), OFF("Rotadan uzaklaşıldı"), ARRIVAL("Hedef yakınında"),
    PATH_END("Haritadaki yol bitti. Hedefe kalan bölüm için tarif yok."),
    ALIGN("Rota görüş alanı dışında"), LOST("Konum tutarsız"), DENIED("Konum izni veya GPS kapalı")
}
data class Turn(val index:Int,val delta:Int,val distance:Double) {
    val side get()=if(abs(delta)>=155) "geri dönüş" else if(delta<0) "sola dönüş" else "sağa dönüş"
    val prompt get()=if(distance<4) "Rota üzerinde $side noktası" else "${distance.roundToInt()} metre sonra $side"
    val phase get()=when { distance<4 -> 3; distance<=12 -> 2; distance<=30 -> 1; else -> 0 }
}
enum class Refresh { IDLE, REQUEST, FAILED, UPDATED }
data class RouteHint(val state:RouteState=RouteState.LOCAL,val aim:Int?=null,
                     val remaining:Int?=null,val deviation:Int?=null,val accuracy:Int?=null,
                     val turn:Turn?=null,val correction:Double=0.0,val alignment:Alignment?=null,
                     val refresh:Refresh=Refresh.IDLE,val alignedSamples:Int=0,val travel:Double=0.0,
                     /** Metres to the next place where the route may cross a road, and whether that data is missing. */
                     val crossing:Int?=null,val crossingUnknown:Boolean=false,val partial:Boolean=false) {
    val canGuide get() = state==RouteState.LOCAL || (state==RouteState.FOLLOW && aim!=null)
    /** Says where the route lies when it is out of view. It comes from GPS and the compass and says nothing about obstacles. */
    val label get() = if(state!=RouteState.ALIGN || aim==null) state.label else when {
        abs(aim)>=135 -> "Rota arkanda"
        aim<0 -> "Rota solunda"
        else -> "Rota sağında"
    }
}

class FootRoute(points:List<Geo>,val onlineTarget:Geo?=null,steps:List<Geo> = emptyList(),val partial:Boolean=false,
                val google:Boolean=false, maneuvers:Map<Int,Int> = emptyMap(),
                // Eksik son yürüyüşün gerçek hedefi. GPX ve eksik aktarmalarda boş kalır.
                val refreshTarget:Geo?=onlineTarget) {
    val line=points.toList()
    private val offsets=DoubleArray(line.size)
    init {
        require(line.size in 2..10000) { "Rota noktaları eksik veya çok fazla" }
        for(i in 1..line.lastIndex) {
            val d=line[i-1].distance(line[i])
            require(d<=500) { "Rotada bağlantısız bölüm var" }
            offsets[i]=offsets[i-1]+d
        }
        require(length in 15.0..30000.0) { "Deney rotası 15 m ile 30 km arasında olmalı" }
    }
    val length get()=offsets.last()
    /** Metres along the route, filled in once the map has been asked. Null while it has not answered. */
    @Volatile var crossingsAt:List<Double>?=null
    @Volatile var crossingsFailed=false
    private val turns:List<Pair<Int,Int>> = buildList {
        val chosen=mutableSetOf<Int>()
        var cursor=1
        for(step in steps) {
            while(cursor<line.lastIndex && line[cursor].distance(step)>1.5) cursor++
            if(cursor<line.lastIndex) chosen.add(cursor++)
        }
        for(i in 1 until line.lastIndex) {
            val d=offsets[i]
            if(d<2 || length-d<2) continue
            val a=at(d-4); val b=at(d+4)
            if(a.distance(line[i])<1.5 || b.distance(line[i])<1.5) continue
            val measured=signedDegrees(line[i].bearing(b)-a.bearing(line[i])).roundToInt()
            // A named turn can be gentle. Never announce a turn contradicting the geometry.
            val requested=maneuvers[i]
            if(requested!=null && (requested==0 || measured*requested<0 && abs(measured)>=25)) continue
            val angle=if(requested!=null && abs(measured)<40) requested else measured
            if(abs(angle)<(if(i in chosen) 25 else 40)) continue
            val prev=lastOrNull()
            if(prev!=null && d-offsets[prev.first]<5) {
                if(prev.first in chosen || (i !in chosen && abs(prev.second)>=abs(angle))) continue
                removeAt(lastIndex)
            }
            add(i to angle)
        }
    }
    val maneuverCount get()=turns.size
    fun nextTurn(progress:Double):Turn? {
        val (i,a)=turns.firstOrNull { offsets[it.first]>progress+1 } ?: return null
        return Turn(i,a,offsets[i]-progress)
    }
    fun at(distance:Double):Geo {
        val d=distance.coerceIn(0.0,length)
        val k=offsets.binarySearch(d)
        if(k>=0) return line[k]
        val j=-k-1
        val f=(d-offsets[j-1])/(offsets[j]-offsets[j-1])
        val a=line[j-1]; val b=line[j]
        return Geo(a.lat+(b.lat-a.lat)*f,a.lon+(b.lon-a.lon)*f)
    }
    // Restrict matching to a connected neighborhood so a crossing cannot skip an entire loop.
    fun closest(p:Geo,progress:Double):Pair<Double,Double> {
        var best=Double.POSITIVE_INFINITY
        var pos=progress
        for(i in 1..line.lastIndex) {
            if(offsets[i]<progress-28) continue
            if(offsets[i-1]>progress+40) break
            val a=line[i-1]
            val x=a.east(line[i]); val y=a.north(line[i])
            val t=((a.east(p)*x+a.north(p)*y)/(x*x+y*y).coerceAtLeast(.0001)).coerceIn(0.0,1.0)
            val along=offsets[i-1]+t*(offsets[i]-offsets[i-1])
            if(along !in progress-28..progress+40) continue
            val miss=hypot(a.east(p)-t*x,a.north(p)-t*y)
            if(miss<best) { best=miss; pos=along }
        }
        return pos to best
    }
}

class RouteTracker(private val route:FootRoute) {
    private var progress=0.0
    private var previous:Fix?=null
    private var state=RouteState.FIX
    private var deviation:Int?=null
    private var off=false
    private var correction=0.0
    private var correctedAt=0L
    private var vote:Branch?=null
    private var turnIndex=-1
    private var lastMask=0L
    private var bridge=0.0
    private var aligned=false
    fun resetVision() { vote=null; correction=0.0; turnIndex=-1; lastMask=0L; bridge=0.0; aligned=false }

    // Apply only a bounded along-route correction. Never convert an off-route fix into a match.
    fun observe(branch:Branch?,now:Long) {
        val turn=route.nextTurn(progress+bridge)
        if(!aligned || state!=RouteState.FOLLOW || branch==null || turn==null || branch.distance !in 2.0..13.0 ||
            abs(signedDegrees(branch.delta-turn.delta.toDouble()))>20 || abs(branch.distance-turn.distance)>6.0) {
            vote=null
            return
        }
        if(lastMask>=branch.mask) return
        lastMask=branch.mask
        val old=vote
        vote=branch
        val same=turn.index==turnIndex
        turnIndex=turn.index
        if(old==null || !same || branch.mask-old.mask>900_000_000L || abs(old.distance-branch.distance)>1.6) return
        correction=(.5*correction+.5*(turn.distance-branch.distance)).coerceIn(-4.0,4.0)
        correctedAt=now
    }
    fun hint(now:Long,fix:Fix?,heading:Heading?,travel:Travel?=null):RouteHint {
        aligned=false
        if (fix==null || !fix.usable(now)) return RouteHint(RouteState.FIX,
            accuracy=fix?.accuracy?.takeIf { it.isFinite() }?.roundToInt())
        val prior=previous
        if (prior==null || fix.time>prior.time) {
            val dt=if(prior==null) 0.0 else (fix.time-prior.time)/1e9
            val (at,miss)=route.closest(fix.point,progress)
            deviation=miss.takeIf { it.isFinite() }?.roundToInt()
            if(prior!=null && fix.point.distance(prior.point)>3.5*dt+prior.accuracy+fix.accuracy+3)
                return RouteHint(RouteState.LOST)
            previous=fix
            off=miss>if(off) 7.0 else 13.0
            if (!off) progress=at
            state=when {
                off -> RouteState.OFF
                route.length-progress<10 && fix.point.distance(route.line.last())<10 ->
                    if(route.partial) RouteState.PATH_END else RouteState.ARRIVAL
                else -> RouteState.FOLLOW
            }
        } else if (fix.time<prior.time) return RouteHint(RouteState.LOST)
        if(off || fix.accuracy>8f || now-correctedAt>3_000_000_000L || route.nextTurn(progress)?.index!=turnIndex) correction=0.0
        bridge=0.0
        if(state==RouteState.FOLLOW && travel!=null && hypot(travel.east,travel.north)<=3.0 &&
            fix.accuracy<=8f && now-fix.time<=1_500_000_000L) {
            val tangent=Math.toRadians(route.at(progress).bearing(route.at(progress+1.0)))
            val advance=travel.east*sin(tangent)+travel.north*cos(tangent)
            val lateral=travel.east*cos(tangent)-travel.north*sin(tangent)
            if(abs(lateral)<1.0 && (route.nextTurn(progress)?.distance ?: 99.0)>4.0)
                bridge=advance
        }
        val along=(progress+correction+bridge).coerceIn(0.0,route.length)
        val turn=route.nextTurn(along)
        val base=RouteHint(state,null,(route.length-along).roundToInt(),deviation,fix.accuracy.roundToInt(),
            turn=if(state==RouteState.FOLLOW) turn else null,correction=correction,travel=bridge,
            crossing=if(state==RouteState.FOLLOW) route.crossingsAt?.firstOrNull { it>along-2 }?.let { maxOf(0.0,it-along).roundToInt() } else null,
            crossingUnknown=route.crossingsFailed,partial=route.partial)
        if (state!=RouteState.FOLLOW) return base
        if (heading==null || !heading.degrees.isFinite() || now-heading.time !in 0..650_000_000L)
            return base.copy(state=RouteState.COMPASS)
        val look=if(turn!=null && turn.distance>3.5) min(15.0,turn.distance) else 15.0
        val target=route.at(along+look)
        val from=route.at(along)
        if (from.distance(target)<2) return base.copy(state=RouteState.LOST)
        val delta=signedDegrees(from.bearing(target)-heading.degrees).roundToInt()
        aligned=abs(delta)<=30 && fix.accuracy<=8f && (deviation ?: 100)<=6
        return base.copy(state=if(abs(delta)>54) RouteState.ALIGN else state,aim=delta)
    }
}
