package dev.adim.lab.model

import ai.onnxruntime.*
import android.content.Context
import android.graphics.Bitmap
import dev.adim.core.*
import dev.adim.lab.capture.Sample
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Single-thread owner. No depth model data goes to the network. */
class MonoDepth(ctx:Context,private val metric:Boolean=false):Closeable {
    private val env=OrtEnvironment.getEnvironment()
    private val session=OrtSession.SessionOptions().use { opt ->
        opt.setIntraOpNumThreads(2)
        opt.setInterOpNumThreads(1)
        env.createSession(ctx.mappedGraph(if(metric) "outdoor-238.onnx" else "dav2-q8.onnx"),opt)
    }
    private val input=ByteBuffer.allocateDirect(280*280*12).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val pixels=IntArray(280*280)
    private val mean=floatArrayOf(.485f,.456f,.406f)
    private val std=floatArrayOf(.229f,.224f,.225f)

    fun predict(rgb:Bitmap):Triple<FloatArray,Int,Int> {
        val scale=20f/maxOf(rgb.width,rgb.height)
        val w=if(metric) 238 else 14*(rgb.width*scale).roundToInt().coerceIn(4,20)
        val h=if(metric) 238 else 14*(rgb.height*scale).roundToInt().coerceIn(4,20)
        val side=minOf(rgb.width,rgb.height)
        val region=if(metric) Bitmap.createBitmap(rgb,(rgb.width-side)/2,(rgb.height-side)/2,side,side) else rgb
        val small=Bitmap.createScaledBitmap(region,w,h,true)
        small.getPixels(pixels,0,w,0,0,w,h)
        if(small!==rgb) small.recycle()
        if(region!==rgb && region!==small) region.recycle()
        input.clear()
        for(c in 0..2) for(i in 0 until w*h) {
            input.put(((pixels[i] ushr (16-8*c) and 255)/255f-mean[c])/std[c])
        }
        input.flip()
        val shape=longArrayOf(1,3,h.toLong(),w.toLong())
        OnnxTensor.createTensor(env,input,shape).use { tensor ->
            session.run(mapOf(session.inputNames.single() to tensor)).use { results ->
                val out=results[0] as OnnxTensor
                check(out.info.shape.contentEquals(longArrayOf(1,h.toLong(),w.toLong())))
                val raw=FloatArray(w*h)
                out.floatBuffer.get(raw)
                check(raw.all { it.isFinite() })
                return Triple(raw,w,h)
            }
        }
    }
    fun run(f:Sample):Reconstruction {
        val (raw,w,h)=predict(f.rgb)
        val lens=checkNotNull(f.lens)
        return Monocular.project(f.frameTime,if(metric) Monocular.square(lens) else lens,f.features,raw,w,h,metric)
    }
    override fun close()=session.close()
}
