package dev.adim.core

import kotlin.math.*

enum class Where(val says:String) { AHEAD("önünde"), LEFT("solunda"), RIGHT("sağında") }

/**
 * One confirmed object. [measured] is the horizontal distance read by ARCore inside the box, null when there is none.
 * [sized] is only a guess from the usual height of such an object. It decides whether the name is worth saying,
 * never how near the object is said to be.
 */
data class Spot(val id:Int,val thing:Thing,val where:Where,val measured:Float?,val sized:Float?,val near:Boolean,val coming:Boolean) {
    val range get()=listOfNotNull(measured,sized).minOrNull()
}

/** [marks] are remembered once the sentence has really started. */
data class Naming(val text:String,val marks:Set<String>)

/**
 * Puts a name to what is around: the box comes from the object model, the distance from the depth points inside it.
 * It can only add a name. Beeps and "Dur" neither wait for it nor read it, and no object never means a clear path.
 */
class ObjectWatch {
    private class Fix(val t:Long,val x:Float,val z:Float)
    private class Track(val id:Int) {
        val seen=ArrayDeque<Boolean>()
        val kinds=ArrayDeque<Thing>()
        val measured=ArrayDeque<Pair<Long,Float>>()
        val sized=ArrayDeque<Float>()
        /** Places guessed from the size, relative to the anchor. The user's own steps are therefore not counted. */
        val path=ArrayDeque<Fix>()
        lateinit var box:Found
        var at=0L
        var near=false
        var spot:Spot?=null
    }
    private val clouds=ArrayDeque<Cloud>()
    private var tracks=ArrayList<Track>()
    private var next=1
    private var session=0
    private var lookAt=0L
    private val told=HashMap<String,Long>()
    private var spokenAt:Long?=null

    @Synchronized fun clear() { clouds.clear(); tracks.clear(); lookAt=0L }

    @Synchronized fun depth(cloud:Cloud) {
        if(clouds.lastOrNull()?.view?.session.let { it!=null && it!=cloud.view.session }) clouds.clear()
        clouds.addLast(cloud)
        while(clouds.size>8 || cloud.stamp-clouds.first().stamp>KEEP) clouds.removeFirst()
    }

    /** [frame] is the camera time of the picture on the clock of the depth images, [t] the time on the session clock. */
    @Synchronized fun look(found:List<Found>,lens:Lens,frame:Long,t:Long):List<Spot> {
        if(lens.view.session!=session) { tracks.clear(); session=lens.view.session }
        if(lookAt>0 && t-lookAt>LOST) tracks.clear()
        lookAt=t
        val pairs=ArrayList<Triple<Float,Track,Found>>()
        val boxes=found.filter { it.score>=SCORE }
        for(k in tracks) for(f in boxes) if(k.box.thing==f.thing || k.box.thing.vehicle && f.thing.vehicle) match(k.box,f)?.let { pairs+=Triple(it,k,f) }
        val used=HashSet<Any>()
        val left=boxes.toMutableList()
        for((_,k,f) in pairs.sortedByDescending { it.first }) {
            if(k in used || left.none { it===f }) continue
            used+=k
            left.removeAll { it===f }
            see(k,f,lens,frame,t)
        }
        for(k in tracks) if(k !in used) { k.seen.add(false); k.spot=null }
        for(f in left) see(Track(next++).also { tracks+=it },f,lens,frame,t)
        for(k in tracks) while(k.seen.size>WINDOW) k.seen.removeFirst()
        tracks.removeAll { t-it.at>LOST || it.seen.none { s -> s } }
        for(k in tracks) if(k.seen.last()) k.spot=if(k.seen.count { it }>=NEEDED) spot(k,lens) else null
        return tracks.mapNotNull { it.spot }
    }

    /** Overlap, or for a thin box in a swinging hand the shift against its own size. */
    private fun match(a:Found,b:Found):Float? {
        val x=min(a.right,b.right)-max(a.left,b.left)
        val y=min(a.bottom,b.bottom)-max(a.top,b.top)
        val both=max(0f,x)*max(0f,y)
        val iou=both/((a.right-a.left)*(a.bottom-a.top)+(b.right-b.left)*(b.bottom-b.top)-both)
        if(iou>.25f) return 1+iou
        val h=max(a.bottom-a.top,b.bottom-b.top)
        val ratio=min(a.bottom-a.top,b.bottom-b.top)/h
        val shift=hypot((a.left+a.right-b.left-b.right)/2,(a.top+a.bottom-b.top-b.bottom)/2)/h
        return if(ratio>.6f && shift<.4f) 1-shift else null
    }

    private fun see(k:Track,f:Found,lens:Lens,frame:Long,t:Long) {
        k.box=f; k.at=t
        k.seen.add(true)
        k.kinds.add(f.thing); while(k.kinds.size>WINDOW) k.kinds.removeFirst()
        k.measured.removeAll { t-it.first>MEASURED_FOR }
        measure(f,lens,frame)?.let { k.measured.add(t to it); while(k.measured.size>3) k.measured.removeFirst() }
        val s=size(f,lens)
        if(s==null) { k.sized.clear(); k.path.clear(); return }
        k.sized.add(s); while(k.sized.size>3) k.sized.removeFirst()
        // A cut box shows less than the object, so its growth says nothing about speed.
        if(cut(f)) { k.path.clear(); return }
        val d=aim(lens,(f.left+f.right)/2,(f.top+f.bottom)/2)
        val o=lens.view.origin
        k.path.add(Fix(t,o.x+d.first*s,o.z+d.second*s))
        while(t-k.path.first().t>PATH) k.path.removeFirst()
    }

    /** Horizontal unit direction of a place in the upright picture. */
    private fun aim(lens:Lens,x:Float,y:Float):Pair<Float,Float> {
        val p=lens.world(x,y)
        val dx=p.x-lens.view.origin.x; val dz=p.z-lens.view.origin.z
        val n=hypot(dx,dz).coerceAtLeast(1e-4f)
        return dx/n to dz/n
    }

    /**
     * Depth points in the middle of the box, above the feet and away from the sides. What lies behind the object
     * also falls into the box, so the nearest compact group counts, and only if it is a real part of the points.
     */
    private fun measure(f:Found,lens:Lens,frame:Long):Float? {
        val w=f.right-f.left; val h=f.bottom-f.top
        val o=lens.view.origin
        val away=ArrayList<Float>()
        for(c in clouds) {
            if(c.view.session!=lens.view.session || abs(c.stamp-frame)>PAIR) continue
            for(p in c.points) {
                val at=lens.place(p) ?: continue
                if(at.first !in f.left+.25f*w..f.right-.25f*w || at.second !in f.top+.15f*h..f.top+.75f*h) continue
                away+=hypot(p.x-o.x,p.z-o.z)
            }
        }
        if(away.size<MIN_POINTS) return null
        away.sort()
        val d=away[away.size/4]
        val near=away.count { abs(it-d)<=max(.25f,d*.12f) }
        return d.takeIf { near>=MIN_POINTS && near*3>=away.size }
    }
    private fun cut(f:Found)=f.left<.01f || f.top<.01f || f.right>.99f || f.bottom>.99f
    private fun size(f:Found,lens:Lens):Float? {
        val turned=lens.rotation%180!=0
        val wide=if(turned) lens.height else lens.width
        val high=if(turned) lens.width else lens.height
        val tall=f.thing.tall*lens.k.fx/((f.bottom-f.top)*high)
        val broad=f.thing.broad?.let { it*lens.k.fx/((f.right-f.left)*wide) }
        // A box that leaves the picture is shorter than the object. Then the width may show that it is nearer.
        val open=f.top<.01f || f.bottom>.99f
        val p=lens.world((f.left+f.right)/2,(f.top+f.bottom)/2)
        // From the camera axis to the ground plan, because the tablet is usually tilted.
        return (if(open && broad!=null) min(tall,broad) else tall)*hypot(p.x-lens.view.origin.x,p.z-lens.view.origin.z)
    }

    private fun spot(k:Track,lens:Lens):Spot {
        val thing=k.kinds.groupingBy { it }.eachCount().maxBy { it.value }.key
        val measured=middle(k.measured.map { it.second })
        val sized=middle(k.sized)
        k.near=measured!=null && measured<=if(k.near) NEAR+.5f else NEAR
        val range=listOfNotNull(measured,sized).minOrNull()
        val y=(k.box.top+k.box.bottom)/2
        fun side(x:Float):Float { val d=aim(lens,x,y); return lens.view.right(d.first,d.second)*(range ?: 1f) }
        val a=side(k.box.left); val b=side(k.box.right)
        val half=if(range==null) .15f else LANE
        val where=when { min(a,b)<half && max(a,b)>-half -> Where.AHEAD; a+b<0 -> Where.LEFT; else -> Where.RIGHT }
        return Spot(k.id,thing,where,measured,sized,k.near,thing.vehicle && sized!=null && sized<COMING_FROM && closing(k.path,lens)>=COMING)
    }
    private fun middle(v:Collection<Float>)=v.sorted().let { if(it.isEmpty()) null else it[it.size/2] }

    /** Metres per second towards the camera, without the user's own movement. */
    private fun closing(path:List<Fix>,lens:Lens):Float {
        if(path.size<4 || path.last().t-path.first().t<700_000_000L) return 0f
        val o=lens.view.origin
        val far=path.map { hypot(it.x-o.x,it.z-o.z) }
        val n=path.size/2
        val time=path.takeLast(n).map { it.t/1e9 }.average()-path.take(n).map { it.t/1e9 }.average()
        return ((middle(far.take(n))!!-middle(far.takeLast(n))!!)/time).toFloat()
    }

    private fun recent(t:Long)=if(lookAt==0L || t-lookAt>FRESH) emptyList() else tracks.mapNotNull { it.spot }

    /** The one sentence worth saying now. The caller confirms with [spoken], so an unheard one is offered again. */
    @Synchronized fun next(t:Long,near:NearState):Naming? {
        if(near!=NearState.WATCH) return null
        val all=recent(t).filter { it.thing.warns }
        fun fresh(mark:String,pause:Long)=told[mark].let { it==null || t-it>=pause }
        all.filter { it.coming }.sortedBy { it.range }.firstOrNull { fresh("coming-${it.where}",COMING_AGAIN) }?.let {
            val from=when(it.where) { Where.AHEAD -> "Karşıdan"; Where.LEFT -> "Soldan"; Where.RIGHT -> "Sağdan" }
            return Naming("Dikkat, ${from.lowercase()} ${it.thing.title} yaklaşıyor",setOf("coming-${it.where}")+marks(listOf(it)))
        }
        if(spokenAt?.let { t-it<PAUSE }==true) return null
        val ahead=all.filter { it.where==Where.AHEAD && (it.range ?: 99f)<=AHEAD }
        // Already named and still there is no news. Getting near is.
        if(ahead.any { fresh("AHEAD-${it.thing}",AGAIN) || it.near && fresh("AHEAD-${it.thing}-near",AGAIN) })
            return Naming(phrase(Where.AHEAD,ahead,2),marks(ahead))
        for(w in listOf(Where.LEFT,Where.RIGHT)) {
            val beside=all.filter { it.where==w && (it.range ?: 99f)<=BESIDE }
            if(beside.any { fresh("$w-${it.thing}",BESIDE_AGAIN) }) return Naming(phrase(w,beside,2),marks(beside))
        }
        return null
    }
    @Synchronized fun spoken(t:Long,n:Naming) {
        spokenAt=t
        for(m in n.marks) told[m]=t
    }
    private fun marks(list:List<Spot>)=list.flatMap { s -> listOfNotNull("${s.where}-${s.thing}","${s.where}-${s.thing}-near".takeIf { s.near }) }.toSet()

    /** Answer to a question. It may name everything, also what is too far to be offered by itself. */
    @Synchronized fun describe(t:Long):Naming {
        if(lookAt==0L || t-lookAt>FRESH) return Naming(NO_PICTURE,emptySet())
        val all=recent(t)
        if(all.isEmpty()) return Naming(NOTHING,emptySet())
        return Naming(Where.entries.mapNotNull { w -> all.filter { it.where==w }.takeIf { it.isNotEmpty() }?.let { phrase(w,it,3) } }.joinToString(". ")+".",marks(all))
    }

    private fun phrase(w:Where,list:List<Spot>,most:Int):String {
        val groups=list.groupBy { it.thing }.entries.sortedBy { e -> e.value.minOf { it.range ?: 99f } }.take(most)
        val names=groups.map { (thing,all) -> when(all.size) { 1 -> if(groups.size==1) "" else "bir "; in 2..5 -> COUNT[all.size]+" "; else -> "birçok " }+thing.title }
        val joined=if(names.size==1) names[0] else names.dropLast(1).joinToString(", ")+" ve "+names.last()
        val place=if(groups.first().value.any { it.near }) "hemen "+w.says else w.says
        return place.replaceFirstChar { it.uppercaseChar() }+" "+joined+" var"
    }

    companion object {
        const val SCORE=.4f
        /** Seen in three of the last five pictures. */
        private const val WINDOW=5
        private const val NEEDED=3
        const val NEAR=2.5f
        const val AHEAD=5f
        const val BESIDE=2f
        /** Half of the walking lane, in metres. */
        private const val LANE=.5f
        private const val COMING=1.5f
        private const val COMING_FROM=15f
        private const val MIN_POINTS=8
        private const val PAIR=500_000_000L
        private const val KEEP=1_500_000_000L
        private const val MEASURED_FOR=1_500_000_000L
        private const val PATH=2_000_000_000L
        private const val LOST=1_500_000_000L
        const val FRESH=1_500_000_000L
        const val PAUSE=3_000_000_000L
        const val AGAIN=10_000_000_000L
        const val BESIDE_AGAIN=20_000_000_000L
        const val COMING_AGAIN=4_000_000_000L
        private val COUNT=listOf("","bir","iki","üç","dört","beş")
        const val NO_PICTURE="Henüz güncel görüntü yok. Biraz bekleyip yeniden dokun."
        const val NOTHING="Tanıdığım bir nesne görmüyorum. Bu, yolun boş olduğunu göstermez."
        const val HEADER="time_ns,frame_ns,took_ms,boxes,spots"
        /** For the log: name, place, measured and guessed metres. */
        fun note(list:List<Spot>)=list.joinToString("|") { s -> "${s.thing}:${s.where}:${s.measured?.let { "%.2f".format(java.util.Locale.ROOT,it) } ?: ""}:${s.sized?.let { "%.2f".format(java.util.Locale.ROOT,it) } ?: ""}${if(s.coming) ":COMING" else ""}" }
    }
}
