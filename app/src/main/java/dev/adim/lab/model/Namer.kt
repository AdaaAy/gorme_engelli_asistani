package dev.adim.lab.model

import dev.adim.core.Found
import dev.adim.core.Lens
import dev.adim.lab.capture.Sample
import java.io.Closeable
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs the object model beside a walk on its own thread. It works at most a third of the time, or two thirds
 * while somebody is close, so the surface model, depth and beeps keep the processor. A failure ends only the names.
 */
internal class Namer(finder:()->Finder,private val found:(List<Found>,Lens,Long,Long)->Boolean,private val failed:(Throwable)->Unit) : Closeable {
    private val worker=Executors.newSingleThreadExecutor()
    private val busy=AtomicBoolean()
    private val alive=AtomicBoolean(true)
    private val model=lazy(finder)
    @Volatile private var notBefore=0L

    /** Without a lens there is no direction, so the picture is skipped. */
    fun offer(f:Sample,thermal:Int) {
        val lens=f.lens ?: return
        if(!alive.get() || thermal>=3 || f.arrival<notBefore || !busy.compareAndSet(false,true)) return
        try {
            worker.execute {
                try {
                    if(!alive.get()) return@execute
                    val start=now()
                    val boxes=model.value.find(f.rgb)
                    val took=now()-start
                    notBefore=start+maxOf(PERIOD,3*took)
                    if(alive.get() && found(boxes,lens,f.frameTime,took/1_000_000) && thermal<2) notBefore=start+took*3/2
                } catch(e:Exception) { stop(e) }
                catch(e:LinkageError) { stop(e) }
                finally { busy.set(false) }
            }
        } catch(_:RejectedExecutionException) { busy.set(false) }
    }
    private fun stop(e:Throwable) { if(alive.getAndSet(false)) failed(e) }
    override fun close() {
        alive.set(false)
        // The thread may still be inside the model.
        if(!worker.isShutdown) worker.execute { if(model.isInitialized()) model.value.close() }
        worker.shutdown()
    }
    companion object { const val PERIOD=250_000_000L }
}
