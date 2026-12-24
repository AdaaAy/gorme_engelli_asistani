package dev.adim.lab.model

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import dev.adim.core.Fit
import dev.adim.core.Mask
import dev.adim.core.Model
import java.io.Closeable
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

fun now() = SystemClock.elapsedRealtimeNanos()
fun ms(nanos: Long) = nanos / 1e6

data class Prediction(val mask: Mask, val pre: Double, val infer: Double, val post: Double) {
    val total get() = pre + infer + post
}

private fun direct(bytes: Int) = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())

// Models are stored uncompressed. A read-only mapping avoids a second large Java heap buffer.
internal fun Context.mappedGraph(file:String):ByteBuffer = assets.openFd("models/$file").use { fd ->
    FileInputStream(fd.fileDescriptor).channel.use { fileChannel ->
        fileChannel.map(FileChannel.MapMode.READ_ONLY,fd.startOffset,fd.declaredLength)
    }
}

interface Predictor : Closeable {
    val model:Model
    val backend:String
    fun run(source:Bitmap):Prediction
}

/** Created, run and closed on one dedicated thread, including any accelerated sessions. */
class Engine(private val context: Context, override val model: Model, gpu: Boolean,
             private val walk8:Boolean=false,compact:Boolean=false) : Predictor {
    private val width = if(walk8) (if(compact) 384 else 512) else model.input
    private val height = if(walk8) width else model.inputHeight
    private val area = width * height
    private val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(image)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pixels = IntArray(area)
    private val input = direct(area * 12)
    private val floats = input.asFloatBuffer()
    private val channel = FloatArray(area)
    private val lookup = Array(3) { c ->
        val mean = floatArrayOf(.485f, .456f, .406f)[c]
        val std = floatArrayOf(.229f, .224f, .225f)[c]
        FloatArray(256) { if (model == Model.YOLO) it/255f else (it/255f - mean)/std }
    }
    private fun create(fast:Boolean) = Ort(context,model,fast && !walk8,walk8,width,height)
    private var fallback=false
    private var accelerated=gpu && !walk8
    private var runner:Ort=try { create(accelerated) } catch(e:Exception) {
        if(!accelerated) throw e
        fallback=true; accelerated=false; create(false)
    } catch(e:LinkageError) {
        if(!accelerated) throw e
        fallback=true; accelerated=false; create(false)
    }
    override val backend get() = runner.backend+if(fallback) " fallback" else ""
    private fun retry():Output {
        accelerated=false; fallback=true
        runner.close()
        runner=create(false)
        input.rewind()
        return runner.predict(input)
    }

    override fun run(source: Bitmap): Prediction {
        val start = now()
        val fit = Fit(source.width, source.height, width, height)
        canvas.drawColor(0xff727272.toInt())
        canvas.drawBitmap(source, null, Rect(fit.left, fit.top, fit.left+fit.width, fit.top+fit.height), paint)
        image.getPixels(pixels, 0, width, 0, 0, width, height)
        floats.clear()
        for (c in 0..2) {
            val offset = 16 - 8*c
            val lut = lookup[c]
            for (i in pixels.indices) channel[i] = lut[pixels[i] ushr offset and 255]
            floats.put(channel)
        }
        input.rewind()
        val prepared = now()
        val result = try { runner.predict(input) }
            catch(e:Exception) { if(!accelerated) throw e else retry() }
            catch(e:LinkageError) { if(!accelerated) throw e else retry() }
        val mask = fit.unpack(result.labels, width, height)
        val end = now()
        return Prediction(mask, ms(prepared-start), ms(result.finished-prepared), ms(end-result.finished))
    }

    override fun close() {
        runner.close()
        image.recycle()
    }
}

private data class Output(val labels: ByteArray, val finished: Long)
private class Ort(private val ctx: Context, val model: Model, private val accelerated:Boolean,
                  private val walk8:Boolean, private val width:Int, private val height:Int) : Closeable {
    private val split=accelerated && model!=Model.PID
    val backend = when {
        walk8 -> "SwiftNet R18 MVD $width CPU4"
        split -> "ORT 2-stage NNAPI+CPU"
        accelerated -> "ORT NNAPI+CPU"
        else -> "ORT CPU4"
    } + if(!walk8 && model.sanpo) " SANPO E${model.epoch}" else ""
    private val env = OrtEnvironment.getEnvironment()
    private val shape = longArrayOf(1,3,height.toLong(),width.toLong())
    private val labels = ByteArray(width * height)
    private fun open(file:String) = OrtSession.SessionOptions().use { opt ->
        opt.setIntraOpNumThreads(4)
        opt.setInterOpNumThreads(1)
        if(accelerated) opt.addNnapi()
        env.createSession(ctx.mappedGraph(file),opt)
    }
    private val session=open(if(split) "${model.name}-1.onnx" else if(walk8) "walk8.onnx" else model.asset)
    private val second=try { if(split) open("${model.name}-2.onnx") else null }
        catch(e:Throwable) { session.close(); throw e }
    private val name = session.inputNames.single()
    init {
        try {
            fun accepts(actual:LongArray,wanted:LongArray)=actual.size==wanted.size && actual.indices.all {
                actual[it]==wanted[it] || walk8 && actual[it]<0
            }
            check(accepts((session.inputInfo.getValue(name).info as TensorInfo).shape,shape))
            if(second!=null) check(second.inputNames==session.outputNames)
            val info=(second ?: session).outputInfo.values.single().info as TensorInfo
            val expected=if(model==Model.YOLO) OnnxJavaType.UINT8 else OnnxJavaType.INT32
            check(info.type==expected) { "Model çıktı tipi beklenenden farklı" }
            check(accepts(info.shape,
                longArrayOf(1, height.toLong(), width.toLong())))
        } catch(e:Throwable) { close(); throw e }
    }
    fun predict(input: ByteBuffer): Output {
        OnnxTensor.createTensor(env, input.asFloatBuffer(), shape).use { tensor ->
            session.run(mapOf(name to tensor)).use { first ->
                if(second==null) return decode(first)
                val intermediate=second.inputNames.associateWith { first.get(it).get() as OnnxTensor }
                // Yield to the camera and UI between subgraphs without queuing the next RGB image.
                val barrier=java.util.concurrent.CountDownLatch(1)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.view.Choreographer.getInstance().postFrameCallback { barrier.countDown() }
                }
                barrier.await(22,java.util.concurrent.TimeUnit.MILLISECONDS)
                second.run(intermediate).use { return decode(it) }
            }
        }
    }
    private fun decode(result:OrtSession.Result):Output {
        val finished = now()
        val mask = result[0] as OnnxTensor
        check(mask.info.shape.contentEquals(longArrayOf(1,height.toLong(),width.toLong())))
        if (model == Model.YOLO) {
            val ids = mask.byteBuffer
            for (p in labels.indices) labels[p] = model.surface(ids.get(p).toInt() and 255)
        } else {
            val ids = mask.intBuffer
            for (p in labels.indices) {
                val id=ids.get(p)
                labels[p]=if(walk8) { require(id in 0..8); id.toByte() } else model.surface(id)
            }
        }
        return Output(labels, finished)
    }
    override fun close() { second?.close(); session.close() }
}
