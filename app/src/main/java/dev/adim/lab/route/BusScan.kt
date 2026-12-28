package dev.adim.lab.route

import android.graphics.Bitmap
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dev.adim.core.Thing
import dev.adim.lab.*
import dev.adim.lab.model.ObjectFinder
import dev.adim.lab.R
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** One bus per frame. Reject competing line numbers and never infer route direction from OCR. */
internal fun lineCandidate(text:String):String? =
    Regex("(?<![\\p{L}0-9])([0-9]{1,3})(?![\\p{L}0-9])").findAll(text)
        .map { it.value }.distinct().toList().singleOrNull()

private fun crop(finder:ObjectFinder,b:Bitmap):Bitmap? {
    val rect=finder.find(b).filter { it.thing==Thing.BUS && it.score>=.5f }.singleOrNull() ?: return null
    val x=(rect.left*b.width).roundToInt().coerceAtLeast(0)
    val y=(rect.top*b.height).roundToInt().coerceAtLeast(0)
    val w=(rect.right*b.width).roundToInt().coerceAtMost(b.width)-x
    val h=((rect.bottom-rect.top)*.6f*b.height).roundToInt().coerceAtMost(b.height-y)
    if(w<100 || h<32) return null
    return Bitmap.createBitmap(b,x,y,w,h)
}

@Composable internal fun BusScan(line:String,prefs:Preferences,finish:()->Unit) {
    val ctx=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current
    val resources=LocalResources.current
    val view=remember { PreviewView(ctx).apply { implementationMode=PreviewView.ImplementationMode.COMPATIBLE } }
    var result by remember { mutableStateOf<String?>(null) }
    var ready by remember { mutableStateOf(false) }
    AndroidView(factory={view},modifier=Modifier.height(320.dp).fillMaxWidth())
    DisposableEffect(lifecycle) {
        val future=ProcessCameraProvider.getInstance(ctx)
        var disposed=false
        val preview=Preview.Builder().build()
        var provider:ProcessCameraProvider?=null
        future.addListener({
            if(!disposed) try {
                val p=future.get()
                provider=p
                preview.setSurfaceProvider(view.surfaceProvider)
                p.bindToLifecycle(lifecycle,CameraSelector.DEFAULT_BACK_CAMERA,preview)
                ready=true
            } catch(_:Exception) { result=resources.getString(R.string.bus_scan_failed) }
        },ContextCompat.getMainExecutor(ctx))
        onDispose { disposed=true; provider?.unbind(preview) }
    }
    LaunchedEffect(ready) {
        if(!ready) return@LaunchedEffect
        try {
            val reader=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                withContext(Dispatchers.Default) {
                    ObjectFinder(ctx,2).use { detector ->
                        var previous:String?=null
                        repeat(12) {
                            delay(650)
                            val full=withContext(Dispatchers.Main) { view.bitmap }
                            val bus=full?.let { crop(detector,it) }
                            if(bus==null) { previous=null; return@repeat }
                            val found=suspendCancellableCoroutine<String?> { cont ->
                                reader.process(InputImage.fromBitmap(bus,0)).addOnCompleteListener {
                                    if(cont.isActive) cont.resume(if(it.isSuccessful) lineCandidate(it.result.text) else null)
                                }
                            }
                            if(found!=null && previous==found) {
                                withContext(Dispatchers.Main) {
                                    result=resources.getString(if(found==line) R.string.bus_scan_match else R.string.bus_scan_other,found)
                                }
                                return@withContext
                            }
                            previous=found
                        }
                    }
                }
                if(result==null) result=resources.getString(R.string.bus_scan_unknown)
            } finally { reader.close() }
        } catch(e:CancellationException) { throw e }
        catch(_:Exception) { result=resources.getString(R.string.bus_scan_failed) }
    }
    val text=result ?: stringResource(R.string.bus_scan_aim)
    Body(text,color=tactile)
    Announce(text,prefs)
    Zone(stringResource(R.string.bus_scan_stop),min=76.dp,go=finish)
}
