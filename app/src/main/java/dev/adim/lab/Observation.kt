package dev.adim.lab

import android.content.Context
import dev.adim.core.*
import dev.adim.lab.data.SessionLog
import dev.adim.lab.feedback.Feedback
import dev.adim.lab.feedback.Signals
import dev.adim.lab.route.Gps
import dev.adim.lab.model.ms
import dev.adim.lab.model.now
import java.io.Closeable
import kotlin.math.atan2

data class FieldOptions(val feedback:Feedback=Feedback(), val settings:Settings=Settings(),
                        val accessible:Boolean=false,val quickCapture:Boolean=false,
                        val guiding:Boolean=false,val route:FootRoute?=null,
                        val profile:SoundProfile=SoundProfile(),val reroute:Boolean=false,
                        val monocular:Boolean=false,val outdoor:Boolean=false,
                        val compareDepth:Boolean=false,val compact:Boolean=false,
                        val runtime:dev.adim.lab.model.RuntimeMode=dev.adim.lab.model.RuntimeMode.CPU,
                        val previewAR:Boolean=false,val speedTest:Boolean=false,
                        val nearTest:Boolean=false,val scanTest:Boolean=false,val pairDepth:Boolean=false,
                        /** Say the names of objects while walking. Needs the object model. */
                        val names:Boolean=false,
                        /** Set by the session: the object model runs. People who walk also raise the beeps. */
                        val objects:Boolean=false)

/** Owns all decisions. Only one writer at a time, independent of neural inference. */
internal class Observation(
    ctx:Context,
    private val options:FieldOptions,
    private val log:SessionLog,
    private val render:(Scene,Long)->Unit,
    info:(String)->Unit,private val meter:DepthMeter?=null,invalidateAudio:()->Unit={},
    private val routeRender:(RouteHint)->Unit={}
):Closeable {
    private val nav=Navigator(options.settings)
    private val signals=Signals(ctx,options.feedback,{ log.row("signals",it) },info,options.guiding,options.profile,invalidateAudio)
    private val gps=options.route?.let { Gps(ctx,it,options.reroute).apply { start(ctx) } }
    @Synchronized fun odometry(p:Odom) { if(!closed) gps?.pose(p) }
    private var tracked=false
    private var closed=false
    private var lastAt=now()
    private var lastRisk:Risk?=null
    @Volatile var semantic:Semantics?=null
    init {
        if(options.guiding) {
            val p=options.profile
            log.row("events","${now()},pitch_range_${p.pitchRange}_volume_${p.volume}")
            log.row("events","${now()},guide_${if(gps==null) "local" else "gps"}_calibrated_${p.calibrated}_hz_${p.frequency}_pan_${p.spread}_interval_${p.intervalMs}")
        }
        log.row("events","${now()},width_${options.settings.bodyWidth}_margin_${options.settings.margin}")
        log.row("events","${now()},speech_${options.feedback.speech}_tone_${options.feedback.tones}_vibration_${options.feedback.vibration}")
    }
    @Synchronized fun tracking(ok:Boolean) {
        if (closed) return
        tracked=ok
        semantic=null
        nav.reset()
        lastAt=now()
        publish(Scene(0,Alert(if(ok) Risk.UNCERTAIN else Risk.TRACKING),0f,0),lastAt)
    }
    @Synchronized fun odometryLost() { if(!closed) gps?.trackingLost() }
    private fun routeHint(t:Long):RouteHint = try { gps?.hint(t) ?: RouteHint() }
        catch(e:Exception) {
            log.row("events","$t,route_failure_${e.javaClass.simpleName}")
            RouteHint(RouteState.LOST)
        }
    /** GPS ilerlemesi derinlik/maske gelmesine bağlı değildir; ağ işçisi Gps içindedir. */
    @Synchronized fun routeTick() {
        if(closed || gps==null) return
        val t=now()
        val route=routeHint(t)
        routeRender(route)
        signals.offerRoute(route,t)
    }
    @Synchronized fun watchdog() {
        val t=now()
        if (closed || t-lastAt<450_000_000L) return
        nav.reset()
        semantic=null
        val a=Alert(if(tracked) Risk.STALE else Risk.TRACKING)
        publish(Scene(0,a,0f,0),t)
    }
    private fun publish(scene:Scene,t:Long,view:View?=null) {
        if (lastRisk!=scene.alert.risk) {
            log.row("events","$t,risk_${scene.alert.risk}")
            lastRisk=scene.alert.risk
        }
        if(options.guiding) {
            val r=scene.route
            val yaw=view?.let { Math.toDegrees(atan2(it.fx.toDouble(),-it.fz.toDouble())) }
            log.row("guidance",listOf(t,scene.stamp,scene.alert.risk,scene.passage?.angle,scene.guide.angle,
                scene.guide.reason,if(gps!=null && r.state==RouteState.LOCAL) null else r.state,r.aim,
                r.remaining,r.deviation,r.accuracy,view?.session,yaw,r.alignedSamples,r.alignment?.rms,r.correction,
                r.turn?.delta,r.turn?.distance,r.refresh,scene.outlook?.angle,scene.outlook?.extent,
                scene.outlook?.branch?.distance,scene.outlook?.branch?.delta,r.travel).joinToString(","){ it?.toString() ?: "" })
        }
        signals.offer(scene.alert,t,scene.guide)
        render(scene,t)
    }

    @Synchronized fun evaluate(c:Cloud,start:Long,captured:Long?) {
        if (closed || !tracked) return
        val before=now()
        val result=nav.update(c,semantic,before,routeHint(before)) ?: return
        val scene=PrototypeSafety.apply(result)
        val t=now()
        val age=captured?.let { ms(t-it) }
        if (t-(captured ?: start)>350_000_000L || (captured!=null && captured>t)) {
            nav.reset()
            publish(Scene(c.stamp,Alert(Risk.STALE),c.coverage,c.points.size),t)
            meter?.record(DepthEvent.LATE)
            log.row("events","$t,late_depth")
            return
        }
        lastAt=t
        val a=scene.alert
        gps?.observe(if(!options.monocular && a.risk==Risk.OBSERVE && !scene.conflict && !scene.stepPattern)
            scene.outlook?.branch else null,t)
        log.row("depth","$t,${c.stamp},${scene.coverage},${scene.points},${a.distance ?: ""}")
        log.row("scene",listOf(t,c.stamp,ms(t-before),age,a.risk,a.band,a.side,a.distance,a.ttc,
            scene.cameraHeight,scene.slope,scene.fit,scene.speed,scene.obstacleCount,scene.moving,
            scene.fused,scene.roadShare,scene.sidewalkShare,scene.passage?.angle,scene.gap,
            scene.stepPattern,scene.conflict,scene.floorHeld).joinToString(",") { it?.toString() ?: "" })
        publish(scene,t,c.view)
    }
    override fun close()=close(false)
    @Synchronized fun close(unexpected:Boolean) {
        closed=true
        gps?.close()
        signals.close(unexpected)
        semantic=null
        nav.reset()
    }
}
