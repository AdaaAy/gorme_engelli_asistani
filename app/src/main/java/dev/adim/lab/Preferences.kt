package dev.adim.lab

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.ar.core.ArCoreApk
import dev.adim.core.*
import dev.adim.lab.feedback.Feedback
import dev.adim.lab.feedback.loadProfile
import dev.adim.lab.route.BusData
import dev.adim.lab.route.startRouting
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val widthsCm = listOf(46,56,66,76)
/** Speech speeds with their labels. */
internal val rates = listOf(.8f to R.string.rate_slow,1f to R.string.rate_normal,1.4f to R.string.rate_fast)

internal data class Preferences(
    val model: Model = Model.LIVE,
    val width: Int = 56,
    val speech: Boolean = true,
    val vibration: Boolean = true,
    /** The introduction with the limits was accepted. */
    val welcomed:Boolean=false,
    /** Show marks and measurements of the observer instead of the walking screen. */
    val observer:Boolean=false,
    /** Say what kind of object is ahead. */
    val names:Boolean=true,
    val rate:Float=1f,
    /** Ask by voice on the home screen whether to start. */
    val ask:Boolean=true,
    val routing:Routing=startRouting,
    val reroute:Boolean=true
) {
    val corridor get()=Settings(bodyWidth=width/100f)
    val feedback get()=Feedback(speech,true,vibration,rate)
    fun save(ctx:Context) {
        ctx.getSharedPreferences("navigation",Context.MODE_PRIVATE).edit {
            putString("model",model.name)
            putInt("width",width)
            putBoolean("speech",speech)
            putBoolean("vibration",vibration)
            remove("smallSwift")
            putBoolean("welcomed",welcomed)
            putBoolean("observer",observer)
            putBoolean("names",names)
            putFloat("rate",rate)
            putBoolean("ask",ask)
            putString("routing",routing.name)
            putBoolean("reroute",reroute)
        }
    }
    companion object {
        fun load(ctx:Context):Preferences {
            val p=ctx.getSharedPreferences("navigation",Context.MODE_PRIVATE)
            return Preferences(Model.entries.firstOrNull { it.name==p.getString("model",null) } ?: Model.LIVE,
                p.getInt("width",56).takeIf { it in widthsCm } ?: 56,
                p.getBoolean("speech",true),p.getBoolean("vibration",true),
                p.getBoolean("welcomed",false),p.getBoolean("observer",false),
                p.getBoolean("names",true),p.getFloat("rate",1f).takeIf { r -> rates.any { it.first==r } } ?: 1f,p.getBoolean("ask",true),
                Routing.entries.firstOrNull { it.name==p.getString("routing",null) }?.takeIf { it!=Routing.LOCAL || BusData.available(ctx) } ?: startRouting,
                reroute=p.getBoolean("reroute",true))
        }
    }
}

internal enum class ArStatus(val label:String) {
    CHECKING("Cihaz kontrol ediliyor"), UNKNOWN("AR durumu belirsiz"),
    INSTALL("AR kurulumu gerekli"), CAMERA("Yalnız kamera"), READY("ARCore yüklü")
}

internal fun arStatus(ctx:Context):ArStatus = try {
    // Our AR session requires a rear camera. Camera-less devices need no Play service lookup.
    if (!ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA)) ArStatus.UNKNOWN
    else when (ArCoreApk.getInstance().checkAvailability(ctx)) {
        ArCoreApk.Availability.SUPPORTED_INSTALLED -> ArStatus.READY
        ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED,
        ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD -> ArStatus.INSTALL
        ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE -> ArStatus.CAMERA
        ArCoreApk.Availability.UNKNOWN_CHECKING -> ArStatus.CHECKING
        else -> ArStatus.UNKNOWN
    }
} catch (_:Exception) { ArStatus.UNKNOWN } catch (_:LinkageError) { ArStatus.UNKNOWN }

// Never request camera or location while checking the device. Raw depth is checked at session start.
@Composable internal fun rememberArStatus():ArStatus {
    val ctx=LocalContext.current
    var status by remember { mutableStateOf(ArStatus.CHECKING) }
    val scope=rememberCoroutineScope()
    LifecycleResumeEffect(ctx) {
        val job=scope.launch {
            repeat(12) {
                status=arStatus(ctx)
                if(status!=ArStatus.CHECKING) return@launch
                delay(350)
            }
            status=ArStatus.UNKNOWN
        }
        onPauseOrDispose { job.cancel() }
    }
    return status
}

internal typealias StartLive = (Model?,Boolean,Boolean,Boolean,FieldOptions)->Unit

internal fun Preferences.guidance(ctx:Context,route:FootRoute?=null,reroute:Boolean=this.reroute,
                                  mono:Boolean=false,outdoor:Boolean=false) =
    FieldOptions(feedback=feedback,settings=corridor,guiding=true,route=route,
        profile=loadProfile(ctx),reroute=reroute && route?.refreshTarget!=null,
        monocular=mono,outdoor=mono && outdoor,
        // Beeps and "Dur" need ARCore depth. The single camera experiment only measures.
        nearTest=!mono,compareDepth=!mono,names=names && speech && !mono,
        runtime=if(mono) dev.adim.lab.model.RuntimeMode.CPU else dev.adim.lab.model.RuntimeMode.XNN)
