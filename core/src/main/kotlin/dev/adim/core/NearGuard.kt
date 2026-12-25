package dev.adim.core

/** Shares are 0..1. near and close are the fullest of nine cells, so a narrow obstacle is not averaged away. */
data class NearView(val valid:Float,val near:Float,val close:Float,val cell:Int,val floor:Boolean=false)

enum class NearState(val message:String) {
    BLIND("Dur. Önümü göremiyorum"),
    WATCH("Ölçüm başladı. Engelleri kaçırabilirim"),
    NEAR("Dur. Önünde engel var")
}

/**
 * Trial obstacle warning. It can only add a warning: no state means the path is clear.
 * Either raw or processed depth may raise NEAR. Leaving NEAR or BLIND needs a full second of
 * fresh depth without anything near, so losing data never counts as the obstacle going away.
 * On a shiny or plain surface smoothed depth stays full of invented values. It only counts as
 * seeing while measured raw depth supports it.
 */
class NearGuard(start:Long,private val blindRepeat:Long=4_000_000_000L) {
    private data class Seen(val t:Long,val near:Boolean,val close:Boolean)
    private val raw=ArrayDeque<Seen>()
    private val full=ArrayDeque<Seen>()
    private var tracked=false
    private var validAt:Long?=null
    private var measuredAt:Long?=null
    private var clearSince:Long?=null
    private var changedAt=start
    private var cuedAt:Long?=null
    var state=NearState.BLIND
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
        val list=if(processed) full else raw
        list.addLast(Seen(t,near,close))
        while(list.first().t<t-RAW_WINDOW) list.removeFirst()
        if(!processed && v.valid>=MEASURED_SHARE) measuredAt=t
        if(close || !measured(t)) clearSince=null
        // Raw depth is sparse, so only processed depth can show that the camera sees the scene.
        if(processed) {
            if(v.valid>=VALID_SHARE) {
                if(!close && measured(t) && (clearSince==null || t-(validAt ?: 0)>GAP)) clearSince=t
                validAt=t
            } else clearSince=null
        }
        update(t)
    }

    /** Returns true when the current state should be announced. Must be called regularly. */
    @Synchronized fun tick(t:Long):Boolean {
        update(t)
        val sent=cuedAt
        val repeat=when(state) { NearState.NEAR -> 1_500_000_000L; NearState.BLIND -> blindRepeat; NearState.WATCH -> Long.MAX_VALUE }
        if(sent!=null && sent>=changedAt && t-sent<repeat) return false
        cuedAt=t
        return true
    }

    private fun update(t:Long) {
        val fresh=(validAt?.let { t-it<=BLIND_AFTER } ?: false) && measured(t)
        val next=when {
            confirmed(raw,t,RAW_WINDOW) || confirmed(full,t,FULL_WINDOW) -> NearState.NEAR
            !fresh -> NearState.BLIND
            state!=NearState.WATCH && clearSince.let { it==null || t-it<CLEAR_AFTER } -> state
            else -> NearState.WATCH
        }
        if(next!=state) { state=next; changedAt=t }
    }

    private fun measured(t:Long)=measuredAt?.let { t-it<=MEASURED_FOR } ?: false
    private fun confirmed(list:ArrayDeque<Seen>,t:Long,window:Long):Boolean {
        val recent=list.filter { t-it.t<=window }
        val hits=recent.filter { it.near }
        return hits.size>=3 && hits.size*3>=recent.size*2 && hits.last().t-hits.first().t>=SPAN
    }

    companion object {
        const val LIMIT_MM=1500
        const val CLOSE_MM=1800
        const val FULL_SHARE=.20f
        const val RAW_SHARE=.10f
        /** Only obstacles inside the corridor remain once the floor is known, so less of a cell is enough. */
        const val CORRIDOR_SHARE=.12f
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
        const val HEADER="time_ns,source,frame_ns,depth_ns,valid,near,close,cell,state,floor"
    }
}
