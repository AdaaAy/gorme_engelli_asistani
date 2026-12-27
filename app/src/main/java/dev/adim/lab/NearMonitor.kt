package dev.adim.lab

import android.content.Context
import dev.adim.core.*
import dev.adim.lab.data.SessionLog
import dev.adim.lab.feedback.Feedback
import dev.adim.lab.feedback.Signals
import dev.adim.lab.feedback.quiet
import dev.adim.lab.model.now
import dev.adim.lab.route.Gps
import java.io.Closeable

/**
 * Beeps and "Dur" for the main guidance screen and the trials, separate from Navigator and its
 * direction and passage decisions. On the main screen it is the only source of sound.
 * Optional route sentences never depend on depth. The side scan is only drawn and logged.
 */
internal class NearMonitor(private val ctx:Context,private val log:SessionLog,private val options:FieldOptions,info:(String)->Unit,
                           private val showRoute:(RouteHint?)->Unit,private val showScan:(ScanResult?)->Unit,
                           private val ready:()->Unit,private val showTilt:(Boolean)->Unit,private val showGround:(Risk?)->Unit,private val showQuiet:(Boolean)->Unit,private val showPace:(Long)->Unit,private val showLoss:(Loss?)->Unit,private val showNamed:(String?)->Unit,private val showSpots:(List<Spot>,Lens?)->Unit,private val show:(NearState,Boolean)->Unit):Closeable {
    private val routed=options.route!=null
    // With a route the blind reminder leaves room for a turn sentence.
    private val guard=NearGuard(now(),if(routed) 8_000_000_000L else 4_000_000_000L)
    private val voice=RouteVoice()
    private val unseen=BlindVoice()
    private val tilt=TiltGuide()
    private var tooLow=false
    private val ground=GroundVoice()
    private var asked=false
    private val surface=if(options.guiding) SurfaceWatch(options.settings.radius) else null
    @Volatile private var surfaceShown:Risk?=null
    private val sight=if(options.guiding) SightVoice(now()) else null
    /** Set by the session: the camera image is too dark, the model failed, time of its newest result. */
    @Volatile var dark=false
    @Volatile var modelFailed=false
    @Volatile var modelAt=0L
    private var loss:Loss?=null
    private val things=if(options.objects) ObjectWatch() else null
    /** Set by the session when the object model fails. */
    @Volatile var namesFailed=false
    private var failureSaid=false
    @Volatile private var namedAt=0L
    private var pace=0L
    private var low=false
    @Volatile private var lowSaid=false
    private var volumeAt=0L
    private val signals=Signals(ctx,if(options.guiding) options.feedback else Feedback(speech=true,tones=true,vibration=true),
        { log.row("signals",it) },info,gate={ _,_ -> true },sentenceDone=voice::finished)
    private val scan=if(options.scanTest) SideScan(options.settings.radius) else null
    @Volatile private var gps=options.route?.let { Gps(ctx,it,options.reroute).apply { start(ctx) } }
    @Volatile var semantic:Semantics?=null
    @Volatile private var rescan=false
    @Volatile private var shown="PENDING"
    private val keepClouds=options.nearTest
    private var last:NearState?=null
    private var stopped=false
    private var fromBlind=true
    private var scanLog=0L
    var warnings=0
        private set
    var stops=0
        private set

    init {
        if(routed) log.row("walk",RouteVoice.HEADER)
        if(scan!=null) log.row("scan",SideScan.HEADER)
        if(surface!=null) log.row("ground",SurfaceWatch.HEADER)
        if(things!=null) log.row("objects",ObjectWatch.HEADER)
    }
    fun pose(p:Odom) { gps?.pose(p) }
    fun poseLost() { gps?.trackingLost() }
    fun tracking(ok:Boolean) {
        guard.tracking(ok)
        semantic=null
        things?.let { it.clear(); if(options.previewAR) showSpots(emptyList(),null) }
        surface?.clear()
        if(surface!=null) shown(null)
        if(scan!=null) { scan.clear(); publish(null) }
    }
    fun sample(processed:Boolean,frame:Long,stamp:Long,v:NearView) {
        val t=now()
        guard.sample(t,processed,v)
        log.row("near","$t,${if(processed) "FULL" else "RAW"},$frame,$stamp,${v.valid},${v.near},${v.close},${v.cell},${guard.state},${if(v.floor) 1 else 0},${v.stop},${v.reach ?: ""},${if(guard.stop) 1 else 0},${v.tilt?.toInt() ?: ""}")
        v.tilt?.let { tilt.sample(t,it) }
    }
    fun scan(cloud:Cloud,processed:Boolean) {
        if(keepClouds) log.recordScan(cloud,if(processed) "full" else "raw")
        things?.depth(cloud)
        if(!processed) surface?.let { watch(it,cloud) }
        val s=scan ?: return
        if(rescan) { s.begin(cloud.view); rescan=false }
        else if(!s.active && guard.stop) s.begin(cloud.view)
        val t=now()
        val r=s.add(cloud,processed,semantic,t)
        publish(r)
        if(r!=null && !keepClouds) log.recordScan(cloud,if(processed) "full" else "raw")
        if(r==null || t-scanLog<200_000_000L) return
        scanLog=t
        log.row("scan",listOf(t,if(processed) "FULL" else "RAW",cloud.stamp,r.left,r.centre,r.right,r.ground,
            r.floorCells,semantic!=null,r.code,r.leftAngle ?: "",r.rightAngle ?: "",r.turnedLeft,r.turnedRight).joinToString(","))
    }
    private fun publish(r:ScanResult?) { shown=r?.code ?: "PENDING"; showScan(r) }
    /** The observer records which sides were really open, then the next scan starts. */
    fun truth(open:String) {
        log.row("events","${now()},truth_${open}_shown_$shown")
        rescan=true
    }
    private fun shown(risk:Risk?) { if(risk!=surfaceShown) { surfaceShown=risk; showGround(risk) } }
    /** A surface warning from the model. The beeps and "Dur" never wait for it. */
    private fun watch(s:SurfaceWatch,cloud:Cloud) {
        val t=now()
        val look=s.add(cloud,semantic,t)
        shown(look?.risk)
        if(look==null) return
        log.row("ground","$t,${cloud.stamp},${look.cells},${look.roads},${look.seen ?: ""},${look.risk ?: ""},${look.maskAgeMs},${look.low},${look.lowRoads}")
        val risk=look.risk ?: return
        val text=ground.next(t,risk,guard.state) ?: return
        signals.say(text,t,{ guard.state!=NearState.NEAR },"ground") { ground.spoken(now(),risk) }
    }
    /** Boxes of one picture, from the object thread. */
    fun objects(found:List<Found>,lens:Lens,frame:Long,took:Long):Boolean {
        val t=now()
        val spots=things?.look(found,lens,frame,t) ?: return false
        val someone=spots.mapNotNull { it.inTheWay }.minOrNull()
        guard.person(t,someone)
        log.row("objects","$t,$frame,$took,${found.size},${ObjectWatch.note(spots)}")
        if(options.previewAR) showSpots(spots,lens)
        // Somebody is within a few steps, so the next look must come sooner.
        return someone!=null && someone<HURRY
    }
    /** Names come last: beeps, "Dur", surface sentences and turns are all offered before them. */
    private fun name(w:ObjectWatch,t:Long) {
        if(namedAt!=0L && t-namedAt>=SHOWN) { namedAt=0L; showNamed(null) }
        if(namesFailed) {
            if(!failureSaid) signals.say(ctx.getString(R.string.objects_stopped),t,{ !failureSaid && guard.state==NearState.WATCH },"object") { failureSaid=true }
            return
        }
        if(!options.names) return
        val n=w.next(t,guard.state,guard.leaving) ?: return
        // Two attempts may wait in the queue. Only one may speak.
        signals.say(n.text,t,{ w.next(now(),guard.state,guard.leaving)==n },if(n.urgent) "close" else if(guard.state==NearState.NEAR) "what" else "object") { w.spoken(now(),n); named(n.text) }
    }
    private fun named(text:String) { namedAt=now(); showNamed(text) }
    /** The user touched the screen. During a warning the beeps go on under the answer. */
    fun describe() {
        val w=things ?: return
        val t=now()
        if(guard.state==NearState.BLIND) return
        // A turn that is cut here is offered again.
        voice.warned(t)
        val n=if(namesFailed) Naming(ctx.getString(R.string.objects_stopped),emptySet()) else w.describe(t)
        w.spoken(t,n)
        signals.answer(n.text,t) { guard.state!=NearState.BLIND }
        named(n.text)
    }
    /** On the main screen the hint is said once. If measuring never starts, the missing data is named. */
    private fun blind():String {
        val hint=!guard.started && !(options.guiding && asked)
        asked=true
        return when {
            hint -> NearGuard.PREPARING
            options.guiding && loss==Loss.DARK -> ctx.getString(R.string.dark_blind)
            options.guiding -> ctx.getString(R.string.prototype_stop_scan)
            else -> NearState.BLIND.message
        }
    }
    private fun missing(s:SightVoice,t:Long,state:NearState,cue:Boolean) {
        s.update(t,dark,modelFailed,modelAt)
        if(s.loss!=loss) { loss=s.loss; showLoss(loss); log.row("events","$t,surface_${loss ?: "OK"}") }
        val what=s.next(t,state) ?: return
        if(!cue) signals.say(ctx.getString(if(what==Loss.DARK) R.string.dark_surface else R.string.surface_stopped),t,
            // Two attempts may wait in the queue. Only one may speak.
            { s.next(now(),guard.state)==what },"sight") { s.spoken(now(),what) }
    }
    /** Said once near the start. The note on the screen stays until the volume is raised. */
    private fun volume(t:Long,state:NearState,cue:Boolean) {
        if(volumeAt==0L || t-volumeAt>=1_000_000_000L) {
            val first=volumeAt==0L
            volumeAt=t
            val q=quiet(ctx)
            if(q!=low) { low=q; log.row("events","$t,volume_${if(q) "LOW" else "OK"}"); showQuiet(q) }
            if(first) { if(q) signals.nudge() else lowSaid=true }
        }
        if(low && !lowSaid && !cue && state!=NearState.NEAR && (asked || guard.started))
            signals.say(ctx.getString(R.string.low_volume),t,{ !lowSaid && guard.state!=NearState.NEAR },"volume") { lowSaid=true }
    }
    fun tick() {
        val t=now()
        val cue=guard.tick(t)
        val state=guard.state
        val stop=guard.stop
        if(state!=last || stop!=stopped) {
            if(state!=last) {
                fromBlind=last==null || last==NearState.BLIND
                if(state==NearState.NEAR) warnings++
                log.row("events","$t,near_$state")
            }
            if(stop!=stopped) {
                if(stop) stops++
                log.row("events","$t,halt_${if(stop) "ON" else "OFF"}")
            }
            last=state
            stopped=stop
            show(state,stop)
            if(guard.started) ready()
        }
        if(guard.pulse(t)) { voice.warned(t); signals.tick(t,guard.level); if(guard.gap!=pace) { pace=guard.gap; showPace(pace) } }
        if(tilt.low!=tooLow) {
            tooLow=tilt.low
            log.row("events","$t,tilt_${if(tooLow) "LOW" else "OK"}")
            showTilt(tooLow)
        }
        sight?.let { missing(it,t,state,cue) }
        if(options.guiding) volume(t,state,cue)
        if(!cue) things?.let { name(it,t) }
        // Lowest priority: it waits for silence, and any warning cuts it.
        if(!cue && tilt.due(t,state)) signals.say(TiltGuide.MESSAGE,t,{ guard.state!=NearState.NEAR },"tilt") { tilt.spoken(now()) }
        if(cue) {
            if(state!=NearState.WATCH) voice.warned(t)
            // The start of measuring is a short tone. After an obstacle the beeps just end.
            val unseenText=if(state==NearState.BLIND) blind() else ""
            val how=if(state==NearState.BLIND) unseen.next(t,unseenText) else null
            if(how==BlindCue.TONE) signals.lost(t)
            else if(how!=BlindCue.NONE && (state!=NearState.WATCH || fromBlind)) signals.offer(Alert(when(state) {
                NearState.NEAR -> Risk.URGENT
                NearState.BLIND -> Risk.STALE
                NearState.WATCH -> Risk.UNCERTAIN
            },note=when(state) {
                NearState.NEAR -> NearGuard.STOP
                NearState.WATCH -> ""
                NearState.BLIND -> unseenText
            }),t)
        }
    }
    /** A route failure must never stop the warning loop. */
    fun route() {
        val source=gps ?: return
        try {
            val t=now()
            val h=source.hint(t)
            showRoute(h)
            log.row("walk",listOf(t,guard.state,h.state,h.turn?.distance?.toInt(),h.turn?.delta,h.remaining,h.deviation,
                h.accuracy,h.refresh).joinToString(",") { it?.toString() ?: "" })
            val text=voice.next(t,h,guard.state) ?: return
            signals.say(text,t,{ voice.permits(now(),guard.state) },started=voice::started)
        } catch(e:Exception) {
            gps=null
            runCatching { source.close() }
            log.row("events","${now()},error_route_${e.javaClass.simpleName}")
            showRoute(null)
            signals.say("Rota durdu",now(),{ guard.state!=NearState.NEAR }) {}
        }
    }
    override fun close()=close(false)
    fun close(unexpected:Boolean) { gps?.close(); signals.close(unexpected) }
    private companion object { const val SHOWN=5_000_000_000L; const val HURRY=4f }
}
