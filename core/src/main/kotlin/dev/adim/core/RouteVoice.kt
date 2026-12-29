package dev.adim.core

/**
 * Decides which route sentence may be spoken. Depth is not an input, only the obstacle state is:
 * nothing is said during an obstacle warning or within three seconds of any warning.
 */
class RouteVoice {
    private data class Told(val step:Int=-1,val phase:Int=0,val status:String?=null,val statusAt:Long?=null,val begun:Boolean=false,
                            val crossing:Int=0,val unknown:Boolean=false,val renewed:Boolean=false,
                            val failed:Boolean=false,val offReported:Boolean=false,
                            val remaining:Int?=null,val distanceAt:Long=0L)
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
        if(hint.refresh==Refresh.UPDATED && refresh!=hint.refresh) {
            // Yeni yolun geçişleri ve dönüşleri önceki yolun sıra numaralarıyla karışmasın.
            told=Told(renewed=true)
            if(before!=null) before=told
        }
        refresh=hint.refresh
        pending=null
        if(before!=null || !permits(t,near)) return null
        // A road crossing comes before the turn. It is named ahead and once more at the place.
        val cross=hint.crossing
        if(cross==null || cross>30) { if(cross!=null) told=told.copy(crossing=0) }
        else {
            val stage=if(cross<=7) 2 else if(cross<=20) 1 else 0
            if(stage>told.crossing) {
                pending=told.copy(crossing=stage)
                return if(stage==2) "Yol geçişi olabilir. Dur, dinle ve kontrol et."
                    else "$cross metre sonra karşıdan karşıya geçiş olabilir. Yaklaşınca dur."
            }
        }
        if(hint.crossingUnknown && !told.unknown && told.begun) {
            pending=told.copy(unknown=true)
            return "Yol geçişi bilgisi alınamadı. Geçişleri kendin kontrol et."
        }
        val turn=hint.turn
        if(hint.refresh==Refresh.FAILED && !told.failed && hint.state==RouteState.OFF) {
            pending=told.copy(failed=true,offReported=true,status=status,statusAt=t)
            return "Yeni rota alınamadı. Konumunu kontrol et."
        }
        // GPS kısa süre kaybolunca aynı sapmayı baştan duyurma.
        if(hint.state==RouteState.OFF && told.offReported) return null
        if(hint.state==RouteState.FOLLOW && t-since>=3_000_000_000L && told.offReported)
            told=told.copy(failed=false,offReported=false,status=if(told.status==RouteState.OFF.label) null else told.status)
        // The first sentence says that the route runs, however far the first turn is.
        val length=hint.remaining
        if(!told.begun && length!=null && hint.state in STARTED) {
            val first=turn?.takeIf { hint.state==RouteState.FOLLOW }
            pending=told.copy(begun=true,step=first?.index ?: told.step,phase=first?.phase ?: told.phase,
                status=if(told.renewed && hint.state==RouteState.FOLLOW) status else told.status,
                distanceAt=t,remaining=length)
            val opening=if(told.renewed) "Rota yenilendi." else "Rota başladı."
            val limit=if(hint.partial) " Son bölüm için tarif yok." else ""
            return "$opening Yaklaşık $length metre."+first?.let { " ${it.prompt}." }.orEmpty()+limit
        }
        // A new turn is named once at any distance, then again as it comes closer.
        if(turn!=null && (hint.state==RouteState.FOLLOW || hint.state==RouteState.ALIGN && turn.phase==3) &&
            (turn.index!=told.step || turn.phase>told.phase)) {
            pending=told.copy(step=turn.index,phase=turn.phase,distanceAt=t,remaining=length)
            return turn.prompt
        }
        if(hint.state==RouteState.FOLLOW && length!=null && (turn?.distance ?: length.toDouble())>100 &&
            kotlin.math.abs(hint.aim ?: 180)<=30 && (hint.accuracy ?: 99)<=8 && (hint.deviation ?: 99)<=6 &&
            t-told.distanceAt>=40_000_000_000L && (told.remaining ?: length)-length>=25) {
            pending=told.copy(distanceAt=t,remaining=length)
            return turn?.prompt ?: "Tarifin sonuna yaklaşık $length metre kaldı."
        }
        if(status!=told.status && hint.state!=RouteState.LOCAL && t-since>=2_000_000_000L &&
            told.statusAt.let { it==null || t-it>=8_000_000_000L }) {
            pending=told.copy(status=status,statusAt=t,offReported=told.offReported || hint.state==RouteState.OFF)
            return status
        }
        return null
    }
    @Synchronized fun started() { pending?.let { before=told; told=it }; pending=null }
    @Synchronized fun finished() { before=null }

    companion object {
        const val QUIET=3_000_000_000L
        private val STARTED=setOf(RouteState.FOLLOW,RouteState.COMPASS,RouteState.ALIGN)
        const val HEADER="time_ns,near,route,turn_m,turn_deg,remaining_m,deviation_m,accuracy_m,refresh"
    }
}
