package dev.adim.lab.model

import ai.onnxruntime.providers.NNAPIFlags
import java.util.EnumSet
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

enum class RuntimeMode(val title:String) {
    CPU("CPU · 4 iş parçacığı"), XNN("XNNPACK · mobil CPU"), NN("NNAPI · standart"),
    HALF("NNAPI · FP16 deneyi");
    val nn get()=this==NN || this==HALF
}

const val SMALL_SWIFT="swift-e10-256.onnx"

/** Created, run and closed on one dedicated thread, including any accelerated sessions. */
class Engine(private val context: Context, override val model: Model, gpu: Boolean,
             private val mode:RuntimeMode=if(gpu) RuntimeMode.NN else RuntimeMode.CPU,
             private val compact:Boolean=false) : Predictor {
    init { require(!compact || model==Model.SWIFT) }
    private val width = if(compact) 256 else model.input
    private val height = if(compact) 256 else model.inputHeight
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
        FloatArray(256) { (it/255f - mean)/std }
    }
    private fun create(fast:Boolean) = Ort(context,model,if(fast) mode else RuntimeMode.CPU,width,height,compact)
    private var fallback=false
    private var accelerated=mode!=RuntimeMode.CPU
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
private class Ort(private val ctx: Context, val model: Model, private val mode:RuntimeMode,
                  private val width:Int, private val height:Int,compact:Boolean) : Closeable {
    private val split=mode.nn && model.split
    val backend = when {
        mode.nn -> "ORT "+(if(split) "2-stage " else "")+"NNAPI+CPU"+(if(mode==RuntimeMode.HALF) " FP16" else "")
        mode==RuntimeMode.XNN -> "ORT XNNPACK+CPU"
        else -> "ORT CPU4"
    } + " SANPO E${model.epoch}" + (if(model.portrait>0) "+P${model.portrait}" else "") + if(compact) " 256" else ""
    private val env = OrtEnvironment.getEnvironment()
    private val shape = longArrayOf(1,3,height.toLong(),width.toLong())
    private val labels = ByteArray(width * height)
    private fun open(file:String) = OrtSession.SessionOptions().use { opt ->
        opt.setIntraOpNumThreads(if(mode==RuntimeMode.XNN) 1 else 4)
        opt.setInterOpNumThreads(1)
        opt.addConfigEntry("session.intra_op.allow_spinning","0")
        when(mode) {
            RuntimeMode.XNN -> opt.addXnnpack(mapOf("intra_op_num_threads" to "4"))
            RuntimeMode.NN -> opt.addNnapi()
            RuntimeMode.HALF -> opt.addNnapi(EnumSet.of(NNAPIFlags.USE_FP16))
            RuntimeMode.CPU -> Unit
        }
        env.createSession(ctx.mappedGraph(file),opt)
    }
    private val session=open(if(split) "${model.name}-1.onnx" else if(compact) SMALL_SWIFT else model.asset)
    private val second=try { if(split) open("${model.name}-2.onnx") else null }
        catch(e:Throwable) { session.close(); throw e }
    private val name = session.inputNames.single()
    init {
        try {
            val input=session.inputInfo.getValue(name).info as TensorInfo
            check(input.type==OnnxJavaType.FLOAT && input.shape.contentEquals(shape))
            if(second!=null) check(second.inputNames==session.outputNames)
            val info=(second ?: session).outputInfo.values.single().info as TensorInfo
            check(info.type==OnnxJavaType.INT32) { "Model çıktı tipi beklenenden farklı" }
            check(info.shape.contentEquals(longArrayOf(1,height.toLong(),width.toLong())))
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
        val ids = mask.intBuffer
        for (p in labels.indices) labels[p] = model.surface(ids.get(p))
        return Output(labels, finished)
    }
    override fun close() { second?.close(); session.close() }
}
