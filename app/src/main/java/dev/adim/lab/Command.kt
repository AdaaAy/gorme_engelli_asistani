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
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.*
import dev.adim.core.matches
import dev.adim.core.saidOver

/** One thing that can be said on the screen that is shown. */
internal class Spoken(val label:()->String,val enabled:()->Boolean,val run:()->Unit,
    /** The text the app is reading, when the word also counts while it reads; null otherwise. */
    val over:()->String?)

/** Every button on screen is listed here, so that it can be pressed by saying its name. */
internal object Commands {
    val list=mutableStateListOf<Spoken>()
    /** Ears that are waiting for the answer to a question. */
    val questions=java.util.concurrent.CopyOnWriteArraySet<Any>()
    /** Rises with every request to listen. */
    var asked by mutableIntStateOf(0)
        private set
    fun ask() { asked++ }
}

@Composable internal fun Sayable(label:String,enabled:Boolean=true,over:()->String?={ null },run:()->Unit) {
    val name by rememberUpdatedState(label)
    val on by rememberUpdatedState(enabled)
    val go by rememberUpdatedState(run)
    val reading by rememberUpdatedState(over)
    DisposableEffect(Unit) {
        val it=Spoken({ name },{ on },{ go() },{ reading() })
        Commands.list.add(it)
        onDispose { Commands.list.remove(it) }
    }
}

/**
 * Waits for commands without a touch on every screen but the walk. During a walk the microphone stays closed, because
 * listening can lower the warning sounds; there a long press on the screen listens once ([Commands.ask]).
 * Without the press only a whole command counts, or one that starts with "Adım", so talk nearby does nothing.
 * [more] holds the commands without a button, such as the home screen or the question what is ahead.
 */
@Composable internal fun VoiceControl(rate:Float,walking:Boolean,more:()->List<Pair<String,()->Unit>>) {
    val ctx=LocalContext.current
    if(!remember { SpeechRecognizer.isRecognitionAvailable(ctx) }) return
    val back=LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val extra by rememberUpdatedState(more)
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed=it }
    val listening=stringResource(R.string.voice_listening)
    val unknown=stringResource(R.string.voice_unknown)
    fun buttons()=Commands.list.filter { it.enabled() }.map { it.label() to it.run }
    fun all()=extra()+buttons()+("geri" to { back?.onBackPressed(); Unit })
    // Later buttons lie on top, so they win a tie.
    fun run(said:String,least:Int):Boolean {
        val best=all().asReversed().maxByOrNull { matches(said,it.first) } ?: return false
        if(matches(said,best.first)<least) return false
        best.second(); return true
    }
    if(!walking && allowed) LifecycleResumeEffect(Unit) {
        val scope=MainScope()
        scope.launch {
            var quiet=0
            var misses=0
            var ear:Ear?=null
            var busy=false
            // True while the ear listens over the app's own reading, for the stop words only.
            var over=false
            fun stopped(heard:List<String>):Boolean {
                val said=heard.firstOrNull() ?: return false
                val word=Commands.list.lastOrNull { c -> c.enabled() && c.over()?.let { saidOver(said,c.label(),it) }==true } ?: return false
                word.run(); return true
            }
            try {
                while(isActive) {
                    delay(300)
                    val talking=Reader.anySpeaking
                    val stoppable=talking && Commands.list.any { it.enabled() && it.over()!=null }
                    // An ear that heard the reading is not used for commands, and the other way round.
                    if(Commands.questions.isNotEmpty() || talking && !stoppable || busy && over!=stoppable) {
                        ear?.close(); ear=null; busy=false; quiet=0; over=false
                    } else if(!busy && (++quiet>=4 || stoppable)) {
                        ear?.close()
                        busy=true
                        over=stoppable
                        val overReading=stoppable
                        var handled=false
                        ear=Ear(ctx,question=false,partial={ if(overReading && !handled && stopped(it)) handled=true }) { heard ->
                            busy=false
                            if(overReading) { if(!handled) stopped(heard); quiet=0; return@Ear }
                            // Unheard speech waits longer before the next try, so the recogniser is not restarted without end.
                            misses=if(heard.isEmpty()) minOf(misses+1,4) else 0
                            quiet=-3*misses
                            if(heard.isEmpty()) android.util.Log.i("AdimLab","Voice: nothing heard ($misses)")
                            val said=heard.firstOrNull().orEmpty().trim()
                            val named=said.startsWith("adım",ignoreCase=true)
                            if(said.isNotEmpty()) run(if(named) said.drop(4) else said,if(named) 1 else 3)
                        }
                        ear?.listen()
                    }
                }
            } finally { ear?.close() }
        }
        onPauseOrDispose { scope.cancel() }
    }
    val start=Commands.asked
    val first=remember { start }
    DisposableEffect(start) {
        var ear:Ear?=null
        var reader:Reader?=null
        var open=start!=first
        if(open && !allowed) { open=false; permission.launch(Manifest.permission.RECORD_AUDIO) }
        if(open) {
            var listen=false
            reader=Reader(ctx,rate,done={ if(open && listen) { listen=false; ear?.listen() } })
            ear=Ear(ctx) { heard ->
                if(open && !run(heard.firstOrNull().orEmpty(),1))
                    reader?.say("$unknown "+(buttons().map { it.first }+extra().map { it.first }).distinct().joinToString(", "))
            }
            listen=true
            reader?.say(listening)
        }
        onDispose { open=false; ear?.close(); reader?.close() }
    }
}
