package dev.adim.lab

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.adim.core.ReadText
import dev.adim.core.Reading
import dev.adim.core.Reframe
import dev.adim.lab.capture.LiveTextCamera
import dev.adim.lab.capture.PhotoText
import dev.adim.lab.capture.TextCamera
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Photos taken without a touch after the tablet was guided. */
private const val RETAKES=2

internal typealias OpenTextCamera=(Context,LifecycleOwner,PreviewView,(Throwable)->Unit)->TextCamera

private fun tip(r:Reframe)=when(r) {
    Reframe.LEFT -> R.string.read_left
    Reframe.RIGHT -> R.string.read_right
    Reframe.UP -> R.string.read_up
    Reframe.DOWN -> R.string.read_down
    Reframe.BACK -> R.string.read_back
}

/**
 * Reads one photo aloud. It runs outside a walk: there is no depth and no warning here, and the screen says so.
 * Nothing is saved.
 */
@Composable internal fun ReadPage(rate:Float,open:OpenTextCamera=::LiveTextCamera,leave:()->Unit) {
    val ctx=LocalContext.current
    val resources=LocalResources.current
    val view=LocalView.current
    val owner=LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed=it }
    var busy by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    var mute by remember { mutableStateOf(false) }
    var status by remember { mutableIntStateOf(R.string.read_intro) }
    var text by remember { mutableStateOf<List<ReadText>>(emptyList()) }
    var advice by remember { mutableStateOf<Int?>(null) }
    // The text is cut, and a new photo follows by itself once the tablet was moved.
    var guiding by remember { mutableStateOf(false) }
    var after by remember { mutableStateOf<(()->Unit)?>(null) }
    val tries=remember { intArrayOf(0) }
    val scope=rememberCoroutineScope()
    val reader=remember { Reader(ctx,rate,done={ speaking=false; after?.also { after=null }?.invoke() },mute={ mute=true; speaking=false }) }
    var camera by remember { mutableStateOf<TextCamera?>(null) }
    // Only the answer to the newest photo counts, and none after the app was left.
    val photo=remember { intArrayOf(0) }

    fun tell(id:Int) { status=id; reader.read(resources.getString(id)) }
    fun say(id:Int,then:()->Unit) { after=then; reader.say(resources.getString(id)) }
    fun speak() {
        photo[0]++; after=null; guiding=false; busy=false
        status=R.string.read_check
        if(mute) return
        speaking=true
        // After the text the next step is said, not tapped.
        after={ say(R.string.read_next) {} }
        reader.sayAll(Reading.parts(text)+listOfNotNull(advice?.let { ReadText(resources.getString(it)) }))
    }
    lateinit var take:()->Unit
    // An earlier photo with a cut text is still better than nothing.
    fun failed(e:Throwable) { Log.e("AdimLab","Reading",e); busy=false; if(text.isNotEmpty()) speak() else { tell(R.string.read_failed) } }
    fun found(seen:PhotoText) {
        busy=false
        val new=Reading.paragraphs(seen.blocks)
        if(new.isEmpty()) { if(text.isNotEmpty()) speak() else { val why=if(seen.dark) R.string.read_dark else R.string.read_none; tell(why) }
            return }
        text=new
        val move=Reading.reframe(seen.blocks)?.let(::tip)
        advice=move
        if(move==null || mute || tries[0]>=RETAKES) { speak(); return }
        tries[0]++
        guiding=true
        status=move
        val mine=photo[0]
        say(move) { scope.launch {
            // Time to move, then a still tablet for a sharp photo.
            delay(1200)
            if(mine==photo[0]) say(R.string.read_hold) { if(mine==photo[0]) take() }
        } }
    }
    take={ camera?.let { c ->
        busy=true
        val mine=++photo[0]
        c.read({ if(mine==photo[0]) found(it) },{ if(mine==photo[0]) failed(it) })
    } }
    fun shoot() {
        speaking=false; guiding=false; after=null
        tries[0]=0
        text=emptyList(); advice=null
        tell(R.string.read_hold)
        take()
    }

    fun hush() { after=null; guiding=false; photo[0]++; busy=false; reader.stop(); speaking=false }
    // One word ends it: the first time the reading, then the page.
    for(word in listOf("dur","durdur","sus","sustur","yeter","kapat","çık","okumayı durdur","yazı okumayı durdur","yazı okumayı kapat",
        "yazı okuma modunu durdur","yazı okuma modunu kapat")) Sayable(word,
        over={ if(speaking) text.joinToString(" ") { it.text } else null }) {
        if(speaking || guiding || busy) { hush(); say(R.string.read_stopped) {} } else leave()
    }

    DisposableEffect(Unit) {
        view.keepScreenOn=true
        onDispose { view.keepScreenOn=false; reader.close() }
    }
    LaunchedEffect(allowed) {
        if(allowed) { tell(R.string.read_intro) }
        else permission.launch(Manifest.permission.CAMERA)
    }
    // Nothing may talk into the microphone.
    val heardBefore=remember { Commands.asked }
    LaunchedEffect(Commands.asked) { if(Commands.asked!=heardBefore) { after=null; reader.stop(); speaking=false } }
    // A text must not go on, or start, after the app was left.
    LifecycleResumeEffect(Unit) { onPauseOrDispose { photo[0]++; after=null; guiding=false; reader.stop(); speaking=false; busy=false } }

    Column(Modifier.fillMaxSize()) {
        // A word can be missed over the reading, so a touch anywhere on the picture stops it too.
        val silence=if(speaking) Modifier.pointerInput(Unit) { detectTapGestures { hush() } } else Modifier
        Box(Modifier.weight(1f).fillMaxWidth().then(silence)) {
            if(allowed) {
                val preview=remember { PreviewView(ctx).apply { implementationMode=PreviewView.ImplementationMode.COMPATIBLE } }
                DisposableEffect(owner) {
                    val c=open(ctx,owner,preview,::failed)
                    camera=c
                    onDispose { camera=null; c.close() }
                }
                AndroidView({ preview },Modifier.fillMaxSize().clearAndSetSemantics {})
            }
            if(text.isNotEmpty() && !guiding || !allowed) Column(Modifier.fillMaxSize().background(ink).verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement=Arrangement.spacedBy(14.dp)) {
                if(!allowed) Body(stringResource(R.string.read_permission))
                text.forEach { Body(it.text) }
                advice?.let { Body(stringResource(it),color=tactile) }
            }
        }
        Line()
        if(allowed) Body(stringResource(status),Modifier.fillMaxWidth().padding(horizontal=24.dp,vertical=12.dp)
            .semantics { if(text.isEmpty() && !guiding) liveRegion=LiveRegionMode.Polite })
        if(mute) Body(stringResource(R.string.read_mute),Modifier.padding(horizontal=24.dp).padding(bottom=12.dp),tactile)
        // "Oku" alone always means a new photo.
        if(allowed) Sayable("oku",!busy && camera!=null,run=::shoot)
        if(allowed) Zone(stringResource(if(busy) R.string.read_busy else R.string.read_now),filled=true,enabled=!busy && camera!=null,min=150.dp,go=::shoot)
        else Zone(stringResource(R.string.read_allow),filled=true,min=150.dp) { permission.launch(Manifest.permission.CAMERA) }
        if(text.isNotEmpty() && !mute) Zone(stringResource(if(guiding) R.string.read_anyway else if(speaking) R.string.read_stop else R.string.read_again),min=96.dp) {
            if(speaking) { reader.stop(); speaking=false } else speak()
        }
        Line()
        Zone(stringResource(R.string.home),min=96.dp,go=leave)
    }
}
