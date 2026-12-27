package dev.adim.core

/** Why the surface warnings are missing although the beeps may go on. */
enum class Loss { DARK, STOPPED }

/**
 * Names a surface model that sees nothing. Until now this loss was silent, like a clear path.
 * It only adds a sentence. Beeps and "Dur" neither wait for it nor depend on it.
 */
class SightVoice(start:Long) {
    private var darkSince:Long?=null
    private var lightSince:Long?=null
    private var dark=false
    private var last:Loss?=null
    private var spokenAt=0L
    private var resultAt=start+LOAD
    var loss:Loss?=null
        private set

    /** [resultAt] is the time of the newest model result, 0 before the first one. */
    @Synchronized fun update(t:Long,darkNow:Boolean,failed:Boolean,resultAt:Long) {
        if(darkNow) { lightSince=null; if(t-(darkSince ?: t.also { darkSince=it })>=HOLD) dark=true }
        else { darkSince=null; if(t-(lightSince ?: t.also { lightSince=it })>=HOLD) dark=false }
        if(resultAt>0) this.resultAt=resultAt
        loss=when {
            failed || t-this.resultAt>=SILENT -> Loss.STOPPED
            dark -> Loss.DARK
            else -> null
        }
    }
    /** While depth is missing too, that sentence comes first. */
    @Synchronized fun next(t:Long,near:NearState):Loss? =
        loss?.takeIf { near==NearState.WATCH && (it!=last || t-spokenAt>=REPEAT) }
    /** The caller confirms, so a sentence that could not start is offered again. */
    @Synchronized fun spoken(t:Long,what:Loss) { last=what; spokenAt=t }

    companion object {
        const val HOLD=2_000_000_000L
        const val SILENT=5_000_000_000L
        /** Loading the model may take this long before its silence counts. */
        const val LOAD=10_000_000_000L
        const val REPEAT=30_000_000_000L
    }
}
