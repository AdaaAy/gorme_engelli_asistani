package dev.adim.core

/**
 * Shares are 0..1. near and close are the fullest of the cells, so a narrow obstacle is not averaged away.
 * stop is the share that calls for "Dur". Unless the source knows better, everything near does.
 * reach only sets the pace of the beeps and is never spoken.
 */
data class NearView(val valid:Float,val near:Float,val close:Float,val cell:Int,val floor:Boolean=false,
                    val stop:Float=near,val reach:Float?=null,val tilt:Float?=null)

enum class NearState(val message:String) {
    BLIND("Dur. Önümü göremiyorum"),
    WATCH("Ölçüm başladı. Engelleri kaçırabilirim"),
    NEAR("Dur. Önünde engel var")
}

/**
 * Trial obstacle warning. It can only add a warning: no state means the path is clear.
 * Either raw or processed depth may raise NEAR. Leaving NEAR or BLIND needs a full second of
 * fresh depth without anything near, so losing data never counts as the obstacle going away.
 * NEAR beeps like a parking sensor from 1.5 m, faster as it gets closer. At about 1 m it says stop once.
 * On a shiny or plain surface smoothed depth stays full of invented values. It only counts as
 * seeing while measured raw depth supports it.
 * Depth assumes that nothing moves and looks through somebody who walks. So a person in the picture may also raise
 * NEAR, see [person]. Seeing nobody never ends or prevents a warning.
 */
class NearGuard(start:Long,private val blindRepeat:Long=4_000_000_000L) {
    private data class Seen(val t:Long,val near:Boolean,val close:Boolean,val stop:Boolean,val reach:Float?)
    private val raw=ArrayDeque<Seen>()
    private val full=ArrayDeque<Seen>()
    private var tracked=false
    private var validAt:Long?=null
    private var measuredAt:Long?=null
    private var clearSince:Long?=null
    private var changedAt=start
    private var cuedAt:Long?=null
    private var stopSeen=0L
    private var pulsedAt:Long?=null
    var state=NearState.BLIND
        private set
    /** Only true in NEAR. */
    var stop=false
        private set
    /** False until the first real measurement. Only the wording of BLIND depends on it. */
    var started=false
        private set

    @Synchronized fun tracking(ok:Boolean) {
        tracked=ok
        clearSince=null
        raw.clear()
        full.clear()
    }

    @Synchronized fun sample(t:Long,processed:Boolean,v:NearView) {
        if(!tracked) return
        val near=v.near>=share(processed,v.floor)
        val close=v.close>=share(processed,v.floor)
        val halt=v.stop>=share(processed,v.floor)
        if(halt) stopSeen=t
        val list=if(processed) full else raw
        list.addLast(Seen(t,near,close,halt,v.reach))
        while(list.first().t<t-RAW_WINDOW) list.removeFirst()
        if(!processed && v.valid>=MEASURED_SHARE) measuredAt=t
        if(close || !measured(t) || someone(t)) clearSince=null
        // Raw depth is sparse, so only processed depth can show that the camera sees the scene.
        if(processed) {
            if(v.valid>=VALID_SHARE) {
                if(!close && measured(t) && !someone(t) && (clearSince==null || t-(validAt ?: 0)>GAP)) clearSince=t
                validAt=t
            } else clearSince=null
        }
        update(t)
    }

    private var personBefore:Float?=null
    private var personAt:Long?=null
    private var personStop=false
    private var personReach:Float?=null
    /**
     * One look of the object model: metres to a person in the lane guessed from the size, or null.
     * Two looks in a row are needed.
     */
    @Synchronized fun person(t:Long,metres:Float?) {
        val before=personBefore
        personBefore=metres
        if(metres==null || before==null || metres>PERSON || before>2*PERSON) return
        personAt=t
        personReach=metres
        personStop=metres<=PERSON_STOP
        clearSince=null
        update(t)
    }
    private fun someone(t:Long)=personAt?.let { t-it<=PERSON_FOR } ?: false

    /** Returns true when the current state should be announced. Must be called regularly. */
    @Synchronized fun tick(t:Long):Boolean {
        update(t)
        if(state==NearState.NEAR && !stop) return false
        val sent=cuedAt
        val repeat=when(state) { NearState.NEAR -> Long.MAX_VALUE; NearState.BLIND -> if(started) blindRepeat else maxOf(blindRepeat,6_000_000_000L); NearState.WATCH -> Long.MAX_VALUE }
        if(sent!=null && sent>=changedAt && t-sent<repeat) return false
        cuedAt=t
        return true
    }

    /** Milliseconds to the next beep, for the screen. */
    var gap=pace(1.5f)
        private set

    /** Loudness of the next beep, 1 is full. */
    var level=1f
        private set
    /** The user moves away from what is near. The beeps then get slower and quieter, but never silent. */
    var leaving=false
        private set
    private val path=ArrayDeque<Pair<Long,Float>>()
    private fun follow(t:Long,reach:Float?) {
        if(reach==null) { path.clear(); leaving=false; return }
        path.addLast(t to reach)
        while(t-path.first().first>TREND) path.removeFirst()
        val nearest=path.minOf { it.second }
        // Standing still after a step back is no longer leaving, because the old near value drops out.
        leaving=reach>=LEFT_FROM && reach-nearest>=LEFT_BY
    }

    /** One beep is due. The pace follows the nearest distance of the last half second. */
    @Synchronized fun pulse(t:Long):Boolean {
        if(state!=NearState.NEAR) { follow(t,null); return false }
        val seen=(raw+full).filter { t-it.t<=RAW_WINDOW }.mapNotNull { it.reach }.plus(listOfNotNull(personReach.takeIf { someone(t) })).minOrNull()
        follow(t,seen)
        val reach=seen ?: 1.5f
        val wait=if(leaving) (pace(reach)*3/2).coerceAtMost(SLOWEST) else pace(reach)
        val pause=wait*1_000_000L
        if(pulsedAt?.let { t-it<pause }==true) return false
        pulsedAt=t
        gap=wait
        level=loudness(reach,leaving)
        return true
    }

    private fun update(t:Long) {
        val fresh=(validAt?.let { t-it<=BLIND_AFTER } ?: false) && measured(t)
        val next=when {
            confirmed(raw,t,RAW_WINDOW) { it.near } || confirmed(full,t,FULL_WINDOW) { it.near } || someone(t) -> NearState.NEAR
            !fresh -> NearState.BLIND
            state!=NearState.WATCH && clearSince.let { it==null || t-it<CLEAR_AFTER } -> state
            else -> NearState.WATCH
        }
        if(next!=state) { state=next; changedAt=t; started=true }
        if(state!=NearState.NEAR) stop=false
        else if(confirmed(raw,t,RAW_WINDOW) { it.stop } || confirmed(full,t,FULL_WINDOW) { it.stop } || someone(t) && personStop) {
            stopSeen=t
            if(!stop) { stop=true; changedAt=t }
        } else if(t-stopSeen>=CLEAR_AFTER) stop=false
    }

    private fun measured(t:Long)=measuredAt?.let { t-it<=MEASURED_FOR } ?: false
    private fun confirmed(list:ArrayDeque<Seen>,t:Long,window:Long,hit:(Seen)->Boolean):Boolean {
        val recent=list.filter { t-it.t<=window }
        val hits=recent.filter(hit)
        return hits.size>=3 && hits.size*3>=recent.size*2 && hits.last().t-hits.first().t>=SPAN
    }

    companion object {
        const val LIMIT_MM=1500
        const val CLOSE_MM=1800
        const val STOP_MM=1000
        const val UNSURE_STOP_MM=1200
        /** The size of a walking person is only right to some ten centimetres, and the person comes closer meanwhile. */
        const val PERSON=1.8f
        const val PERSON_STOP=1.2f
        /** The object model looks two to four times a second. */
        private const val PERSON_FOR=1_200_000_000L
        const val FULL_SHARE=.20f
        const val RAW_SHARE=.10f
        /** Only obstacles inside the corridor remain once the floor is known, so less of a cell is enough. */
        const val CORRIDOR_SHARE=.12f
        /** Milliseconds between beeps: 120 at 0.6 m and closer, 500 at 1.5 m, and on to 900 at 1.8 m where they end. */
        fun pace(reach:Float)=(120+((reach-.6f)/.9f).coerceIn(0f,1f)*380+((reach-1.5f)/.3f).coerceIn(0f,1f)*400).toLong()
        const val SLOWEST=1_000L
        /** Full up to one metre. Farther away or on the way back it is quieter, but still clearly heard. */
        fun loudness(reach:Float,leaving:Boolean)=(1f-((reach-1f)/.8f).coerceIn(0f,1f)*.4f)*if(leaving) .7f else 1f
        private const val TREND=1_500_000_000L
        private const val LEFT_FROM=.9f
        private const val LEFT_BY=.2f
        /** The beeps carry the warning, so the sentence is one word. */
        const val STOP="Dur"
        const val PREPARING="Bekle. Telefonu yavaşça yana kaydır"
        fun share(processed:Boolean,floor:Boolean)=if(!processed) RAW_SHARE else if(floor) CORRIDOR_SHARE else FULL_SHARE
        const val VALID_SHARE=.5f
        const val MEASURED_SHARE=.02f
        private const val MEASURED_FOR=3_000_000_000L
        /** Shiny floors gave readings past this everywhere while a wall was one metre away. */
        const val RANGE_MM=6000
        // Processed depth arrives about 28 times a second, new raw depth about 7 times.
        private const val FULL_WINDOW=300_000_000L
        private const val RAW_WINDOW=500_000_000L
        private const val SPAN=100_000_000L
        private const val GAP=250_000_000L
        private const val BLIND_AFTER=600_000_000L
        private const val CLEAR_AFTER=1_000_000_000L
        const val HEADER="time_ns,source,frame_ns,depth_ns,valid,near,close,cell,state,floor,stop,reach,halt,tilt"
    }
}
