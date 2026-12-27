package dev.adim.lab.model

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import dev.adim.core.Fit
import dev.adim.core.Found
import dev.adim.core.Objects
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

const val OBJECT_MODEL="yolo26n-320.onnx"
/** The file is not in the repository, so a build without it only lacks the demo screen and the spoken names. */
fun Context.hasObjectModel()=assets.list("models")?.contains(OBJECT_MODEL)==true

interface Finder : Closeable { fun find(source:Bitmap):List<Found> }

/** Separate from [Engine]. During a walk it gets fewer [threads], because the surface model and depth come first. */
class ObjectFinder(ctx:Context,threads:Int=4) : Finder {
    private val side=Objects.SIDE
    private val env=OrtEnvironment.getEnvironment()
    private val session:OrtSession=OrtSession.SessionOptions().use { opt ->
        opt.setIntraOpNumThreads(threads)
        opt.setInterOpNumThreads(1)
        opt.addConfigEntry("session.intra_op.allow_spinning","0")
        env.createSession(ctx.mappedGraph(OBJECT_MODEL),opt)
    }
    private val name=session.inputNames.single()
    private val image=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888)
    private val canvas=Canvas(image)
    private val paint=Paint(Paint.FILTER_BITMAP_FLAG)
    private val pixels=IntArray(side*side)
    private val channel=FloatArray(side*side)
    private val input=ByteBuffer.allocateDirect(side*side*12).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private var closed=false

    @Synchronized override fun find(source:Bitmap):List<Found> {
        if(closed) return emptyList()
        val fit=Fit(source.width,source.height,side)
        canvas.drawColor(0xff727272.toInt())
        canvas.drawBitmap(source,null,Rect(fit.left,fit.top,fit.left+fit.width,fit.top+fit.height),paint)
        image.getPixels(pixels,0,side,0,0,side,side)
        input.clear()
        for(shift in intArrayOf(16,8,0)) {
            for(i in pixels.indices) channel[i]=(pixels[i] ushr shift and 255)/255f
            input.put(channel)
        }
        input.rewind()
        OnnxTensor.createTensor(env,input,longArrayOf(1,3,side.toLong(),side.toLong())).use { tensor ->
            session.run(mapOf(name to tensor)).use { result ->
                val out=result[0] as OnnxTensor
                val shape=out.info.shape
                check(shape.size==3 && shape[0]==1L && shape[2]==Objects.ROW.toLong()) { "Model çıktısı beklenenden farklı" }
                val rows=FloatArray((shape[1]*shape[2]).toInt())
                out.floatBuffer.get(rows)
                return Objects.read(rows,fit)
            }
        }
    }
    /** Waits for the frame in progress. */
    @Synchronized override fun close() {
        if(closed) return
        closed=true
        session.close()
        image.recycle()
    }
}
