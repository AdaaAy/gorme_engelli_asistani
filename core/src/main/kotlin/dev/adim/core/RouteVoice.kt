package dev.adim.core

/**
 * Decides which route sentence may be spoken. Depth is not an input, only the obstacle state is:
 * nothing is said during an obstacle warning or within three seconds of any warning.
 */
class RouteVoice {
    private data class Told(val step:Int=-1,val phase:Int=0,val status:String?=null,val statusAt:Long?=null)
    private var told=Told()
    private var before:Told?=null
    private var pending:Told?=null
    private var warnedAt:Long?=null
    private var seen:String?=null
    private var since=0L
    private var refresh=Refresh.IDLE

    /** A warning cuts route speech, so an unfinished sentence must be offered again. */
    @Synchronized fun warned(t:Long) {
        warnedAt=t
        before?.let { told=it }
        before=null
        pending=null
    }
    @Synchronized fun permits(t:Long,near:NearState):Boolean =
        near!=NearState.NEAR && warnedAt.let { it==null || t-it>=QUIET }

    @Synchronized fun next(t:Long,hint:RouteHint,near:NearState):String? {
        val status=hint.label
        if(status!=seen) { seen=status; since=t }
        if(hint.refresh==Refresh.UPDATED && refresh!=hint.refresh) told=told.copy(step=-1,phase=0)
        refresh=hint.refresh
        pending=null
        if(before!=null || !permits(t,near)) return null
        val turn=hint.turn
        if(turn!=null && turn.phase>0 && (hint.state==RouteState.FOLLOW || hint.state==RouteState.ALIGN && turn.phase==3) &&
            (turn.index!=told.step || turn.phase>told.phase)) {
            pending=told.copy(step=turn.index,phase=turn.phase)
            return turn.prompt
        }
        if(status!=told.status && hint.state!=RouteState.LOCAL && t-since>=2_000_000_000L &&
            told.statusAt.let { it==null || t-it>=8_000_000_000L }) {
            pending=told.copy(status=status,statusAt=t)
            return status
        }
        return null
    }
    @Synchronized fun started() { pending?.let { before=told; told=it }; pending=null }
    @Synchronized fun finished() { before=null }

    companion object {
        const val QUIET=3_000_000_000L
        const val HEADER="time_ns,near,route,turn_m,turn_deg,remaining_m,deviation_m,accuracy_m,refresh"
    }
}
