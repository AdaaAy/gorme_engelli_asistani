package dev.adim.lab

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.adim.core.*
import dev.adim.lab.capture.RgbSource
import dev.adim.lab.capture.Sample
import dev.adim.lab.capture.Sink
import dev.adim.lab.model.Finder
import dev.adim.lab.model.ObjectFinder
import dev.adim.lab.model.now
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

internal data class Look(val image:Bitmap,val found:List<Found>,val hz:Float?)

/**
 * Camera and object model of the demo screen. It is not a session: nothing is saved, and it holds no
 * reference to warnings, sounds, depth or the guidance model.
 */
internal class ObjectDemo(ctx:Context,owner:LifecycleOwner,private val show:(Look)->Unit,private val failed:(Throwable)->Unit,
                          finder:()->Finder={ ObjectFinder(ctx) },
                          camera:(Sink)->Closeable={ RgbSource(ctx,owner,it,upright=true) }) : Closeable {
    private val alive=AtomicBoolean(true)
    // Loaded with the first frame, on the camera thread.
    private val model=lazy(finder)
    private var last=0L
    private var hz:Float?=null
    private val sink=object:Sink {
        override fun frame(f:Sample) {
            val found=synchronized(model) { if(!alive.get()) return; model.value.find(f.rgb) }
            val t=now()
            if(last>0) { val v=1e9f/(t-last).coerceAtLeast(1); hz=hz?.let { it*.9f+v*.1f } ?: v }
            last=t
            if(alive.get()) show(Look(f.rgb,found,hz))
        }
        override fun cloud(data:Cloud,arrival:Long,captured:Long?) {}
        override fun tracking(ok:Boolean,reason:String) {}
        override fun wantRgb(start:Long)=alive.get()
        override fun status(text:String) {}
        override fun cameraTick() {}
        override fun fail(e:Throwable) { if(alive.getAndSet(false)) { Log.e("AdimLab","Objects",e); failed(e) } }
    }
    private val source=camera(sink)
    override fun close() {
        alive.set(false)
        source.close()
        // The camera thread may still be inside the model.
        Thread { synchronized(model) { if(model.isInitialized()) model.value.close() } }.start()
    }
}

@Composable internal fun ObjectsPage() {
    val context=LocalContext.current
    val owner=LocalLifecycleOwner.current
    val view=LocalView.current
    val main=remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) }
    var look by remember { mutableStateOf<Look?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val ask=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed=it }
    if(allowed) DisposableEffect(owner) {
        view.keepScreenOn=true
        val demo=ObjectDemo(context,owner,{ main.post { look=it } },{ e -> main.post { look=null; error="Tanıma durdu · ${e.javaClass.simpleName}" } })
        onDispose { view.keepScreenOn=false; demo.close() }
    }
    ObjectsView(look,when {
        error!=null -> error
        !allowed -> "Kamera izni gerekli."
        else -> null
    })
    if(!allowed) Button(onClick={ask.launch(Manifest.permission.CAMERA)},modifier=Modifier.heightIn(min=48.dp)) { Text("Kameraya izin ver") }
}

@Composable internal fun ObjectsView(look:Look?,problem:String?) {
    val c=MaterialTheme.colorScheme
    Text(stringResource(R.string.objects_notice),color=c.tertiary,fontSize=15.sp,lineHeight=21.sp)
    if(problem!=null) { Text(problem,color=c.error); return }
    if(look==null) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Kamera açılıyor…"); return }
    Text(Objects.summary(look.found),fontWeight=Bold,fontSize=20.sp,lineHeight=26.sp)
    val measure=rememberTextMeasurer()
    val style=TextStyle(color=Color(0xff09161d),fontSize=15.sp,fontWeight=Bold)
    Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
        Image(look.image.asImageBitmap(),"Kamera görüntüsü ve tanınan nesnelerin kutuları",contentScale=ContentScale.FillBounds,
            modifier=Modifier.heightIn(max=640.dp).aspectRatio(look.image.width.toFloat()/look.image.height)
                .clip(RoundedCornerShape(18.dp)).background(c.surface).drawWithContent {
                    drawContent()
                    for(f in look.found.asReversed()) {
                        val color=if(f.thing==Thing.PERSON) Color(0xffffc476) else Color(0xff57e4bd)
                        val at=Offset(f.left*size.width,f.top*size.height)
                        drawRect(color,at,Size((f.right-f.left)*size.width,(f.bottom-f.top)*size.height),style=Stroke(3.dp.toPx()))
                        val text=measure.measure("${f.thing.title} %${(f.score*100).toInt()}",style)
                        val pad=4.dp.toPx()
                        val box=Size(text.size.width+2*pad,text.size.height.toFloat())
                        val corner=Offset(at.x.coerceIn(0f,(size.width-box.width).coerceAtLeast(0f)),(at.y-box.height).coerceAtLeast(0f))
                        drawRect(color,corner,box)
                        drawText(text,topLeft=corner+Offset(pad,0f))
                    }
                })
    }
    Text("YOLO26n · "+(look.hz?.let { "saniyede ${it.toInt().coerceAtLeast(1)} görüntü · " } ?: "")+"Yüzde, modelin kendi güven puanıdır. Görüntü kaydedilmez.",
        color=c.onSurfaceVariant,fontSize=14.sp,lineHeight=20.sp)
}
