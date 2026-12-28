package dev.adim.lab

import android.Manifest
import android.content.pm.PackageManager
import android.speech.SpeechRecognizer
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import dev.adim.core.matches

/** One thing that can be said on the screen that is shown. */
internal class Spoken(val label:()->String,val enabled:()->Boolean,val run:()->Unit)

/** Every button on screen is listed here, so that it can be pressed by saying its name. */
internal object Commands {
    val list=mutableStateListOf<Spoken>()
    /** Rises with every request to listen. */
    var asked by mutableIntStateOf(0)
        private set
    var quiet=false
        private set
    /** [silent] after the app's own prompt: nothing is said when nothing was understood. */
    fun ask(silent:Boolean=false) { quiet=silent; asked++ }
}

@Composable internal fun Sayable(label:String,enabled:Boolean=true,run:()->Unit) {
    val name by rememberUpdatedState(label)
    val on by rememberUpdatedState(enabled)
    val go by rememberUpdatedState(run)
    DisposableEffect(Unit) {
        val it=Spoken({ name },{ on },{ go() })
        Commands.list.add(it)
        onDispose { Commands.list.remove(it) }
    }
}

/**
 * Listens for one command whenever [Commands.ask] is called (volume down, or a screen that asks by itself).
 * [more] holds the commands without a button, such as the home screen or the question what is ahead.
 */
@Composable internal fun VoiceControl(rate:Float,more:()->List<Pair<String,()->Unit>>) {
    val ctx=LocalContext.current
    if(!remember { SpeechRecognizer.isRecognitionAvailable(ctx) }) return
    val back=LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val extra by rememberUpdatedState(more)
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val listening=stringResource(R.string.voice_listening)
    val unknown=stringResource(R.string.voice_unknown)
    val start=Commands.asked
    val first=remember { start }
    DisposableEffect(start) {
        var ear:Ear?=null
        var reader:Reader?=null
        var open=start!=first
        if(open && ContextCompat.checkSelfPermission(ctx,Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
            open=false
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
        if(open) {
            var listen=false
            reader=Reader(ctx,rate,done={ if(open && listen) { listen=false; ear?.listen() } })
            ear=Ear(ctx) { heard ->
                if(!open) return@Ear
                val said=heard.firstOrNull().orEmpty()
                // Later buttons lie on top, so they win a tie.
                val buttons=Commands.list.filter { it.enabled() }.map { it.label() to it.run }
                val all=extra()+buttons+("geri" to { back?.onBackPressed(); Unit })
                val best=all.asReversed().maxByOrNull { matches(said,it.first) }
                if(best!=null && matches(said,best.first)>0) best.second()
                else if(!Commands.quiet) reader?.say("$unknown "+(buttons.map { it.first }+extra().map { it.first }).distinct().joinToString(", "))
            }
            listen=true
            reader?.say(listening)
        }
        onDispose { open=false; ear?.close(); reader?.close() }
    }
}
