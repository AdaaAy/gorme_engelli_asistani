package dev.adim.lab

import android.content.Context
import dev.adim.core.*
import dev.adim.lab.data.SessionLog
import dev.adim.lab.feedback.Feedback
import dev.adim.lab.feedback.Signals
import dev.adim.lab.model.now
import java.io.Closeable

/** Trial obstacle warning, separate from Navigator and its direction and passage decisions. */
internal class NearMonitor(ctx:Context,private val log:SessionLog,info:(String)->Unit,
                           private val show:(NearState)->Unit):Closeable {
    private val guard=NearGuard(now())
    private val signals=Signals(ctx,Feedback(speech=true,tones=true,vibration=true),
        { log.row("signals",it) },info,gate={ _,_ -> true })
    private var last:NearState?=null
    var warnings=0
        private set

    fun tracking(ok:Boolean) = guard.tracking(ok)
    fun sample(processed:Boolean,frame:Long,stamp:Long,v:NearView) {
        val t=now()
        guard.sample(t,processed,v)
        log.row("near","$t,${if(processed) "FULL" else "RAW"},$frame,$stamp,${v.valid},${v.near},${v.close},${v.cell},${guard.state}")
    }
    fun tick() {
        val t=now()
        val cue=guard.tick(t)
        val state=guard.state
        if(state!=last) {
            if(state==NearState.NEAR) warnings++
            last=state
            log.row("events","$t,near_$state")
            show(state)
        }
        if(cue) signals.offer(Alert(when(state) {
            NearState.NEAR -> Risk.URGENT
            NearState.BLIND -> Risk.STALE
            NearState.WATCH -> Risk.UNCERTAIN
        },note=state.message),t)
    }
    override fun close() = signals.close()
}
