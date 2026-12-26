package dev.adim.lab.model

import android.content.Context
import dev.adim.core.*
import dev.adim.lab.capture.Sample
import java.io.Closeable
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs both single-camera depth models next to ARCore about once a second and only records them.
 * Nothing here reaches the warning, and a failure ends this measurement but not the warning test.
 */
internal class DepthTrial(private val ctx:Context,private val row:(String)->Unit,private val event:(String)->Unit,
                          private val keep:(Cloud,String)->Unit,private val status:(String)->Unit):Closeable {
    private val worker=Executors.newSingleThreadExecutor()
    private val busy=AtomicBoolean()
    @Volatile private var closed=false
    @Volatile private var broken=false
    private var last=0L
    private var relative:MonoDepth?=null
    private var outdoor:MonoDepth?=null
    private var measured=0

    fun offer(f:Sample,thermal:Int) {
        if(closed || broken || thermal>=3 || f.lens==null || f.arrival-last<PERIOD || !busy.compareAndSet(false,true)) return
        last=f.arrival
        try {
            worker.execute {
                try { if(!closed) measure(f) }
                catch(e:Exception) { fail(e) }
                catch(e:LinkageError) { fail(e) }
                finally { busy.set(false) }
            }
        } catch(_:RejectedExecutionException) { busy.set(false) }
    }
    private fun fail(e:Throwable) {
        broken=true
        event("depth_trial_error_${e.javaClass.simpleName}")
        status("İkinci ölçüm durdu. Engel uyarısı sürüyor.")
    }
    private fun measure(f:Sample) {
        val full=checkNotNull(f.lens)
        val raw=f.raw?.takeIf { it.view.session==full.view.session && f.frameTime-it.stamp in 0L..500_000_000L }
        val measuredPoints=raw?.let { c -> val step=(c.points.size/1200).coerceAtLeast(1)
            c.points.filterIndexed { i,_ -> i%step==0 }.map(full.view::local) }.orEmpty()
        for(metric in listOf(false,true)) {
            if(closed) return
            val model=if(metric) outdoor ?: MonoDepth(ctx,true).also { outdoor=it } else relative ?: MonoDepth(ctx,false).also { relative=it }
            val start=now()
            val (values,w,h)=model.predict(f.rgb)
            val done=now()
            val lens=if(metric) Monocular.square(full) else full
            for((anchor,points) in listOf("FEATURES" to f.features,"RAW" to measuredPoints)) {
                val pairs=Monocular.pairs(lens,points,values,w,h)
                val scale=Monocular.fit(pairs,metric)
                write(f,metric,anchor,pairs.size,scale,ms(done-start),done,values,w,h,lens)
            }
            // The metric model also claims metres of its own. That needs no ARCore point at all.
            if(metric) write(f,true,"NONE",0,Scale(1.0,0.0,0,.2f,20f,true),ms(done-start),done,values,w,h,lens)
        }
        measured++
        status("İkinci ölçüm: $measured kare")
    }
    private fun write(f:Sample,metric:Boolean,anchor:String,matches:Int,scale:Scale?,compute:Double,done:Long,
                      values:FloatArray,w:Int,h:Int,lens:Lens) {
        val view=lens.view
        val grid=scale?.let { Monocular.grid(values,w,h,lens,it) }
        val centre=grid?.let { DepthProjector.centre(it.w,it.h,it.plane) }
        val near=grid?.let { DepthProjector.near(it.w,it.h,it.plane,null,it.k,view,f.ground) }
        row(listOf(done,f.frameTime,if(metric) "OUTDOOR" else "RELATIVE",anchor,matches,scale?.count,scale?.fitError,scale?.near,scale?.far,
            compute,f.captured?.let { ms(done-it) },if(f.ground!=null) 1 else 0,centre?.medianMm,centre?.p10Mm,centre?.p90Mm,
            near?.near,near?.stop,near?.reach,near?.cell).joinToString(",") { it?.toString() ?: "" })
        if(grid!=null && anchor!="FEATURES")
            keep(DepthProjector.decode(f.frameTime,grid.w,grid.h,grid.plane,null,grid.k,view),if(metric) "outdoor" else "relative")
    }
    override fun close() {
        closed=true
        try { worker.execute { relative?.close(); outdoor?.close() } } catch(_:RejectedExecutionException) {}
        worker.shutdown()
    }
    companion object {
        private const val PERIOD=1_000_000_000L
        const val HEADER="time_ns,frame_ns,model,anchor,matches,inliers,fit_residual,near_m,far_m,compute_ms,age_ms,floor,centre_mm,p10_mm,p90_mm,near,stop,reach_m,cell"
    }
}
