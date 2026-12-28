package dev.adim.lab

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adim.core.NearGuard
import dev.adim.core.ReadText
import dev.adim.core.SoundProfile
import dev.adim.lab.feedback.Tones
import dev.adim.lab.feedback.VoiceChoice
import dev.adim.lab.feedback.offline
import dev.adim.lab.feedback.speechEngine
import dev.adim.lab.feedback.turkish
import java.io.Closeable
import kotlinx.coroutines.*

@Composable internal fun BigTitle(text:String,modifier:Modifier=Modifier)=
    Text(text,modifier.semantics { heading() },fontSize=40.sp,lineHeight=46.sp,fontWeight=FontWeight.Black)

/** Reads the introduction aloud. It stays silent with a screen reader, which reads the same text. */
internal class Reader(ctx:Context,private val rate:Float=1f,choice:VoiceChoice=VoiceChoice.load(ctx),private val done:(()->Unit)?=null,
                      private val mute:(()->Unit)?=null):Closeable {
    private val screenReader=ctx.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled==true
    private var ready=false
    private var waiting:List<ReadText>?=null
    private var turkish:Voice?=null
    /** Null when the engine has no offline English voice. The Turkish one reads English then. */
    private var english:Voice?=null
    /** Only the end of the newest text counts as done. */
    private var turn=0
    private var tts:TextToSpeech?=null
    val speaking get()=tts?.isSpeaking==true
    init {
        open.add(this)
        tts=speechEngine(ctx,choice) { status ->
            val engine=tts
            val voice=if(status==TextToSpeech.SUCCESS) runCatching { engine?.let { turkish(it,choice.name) } }.getOrNull() else null
            ready=voice!=null && engine?.setVoice(voice)==TextToSpeech.SUCCESS
            if(ready) engine?.setSpeechRate(rate)
            turkish=voice
            english=if(ready) runCatching { engine?.let { offline(it,"en") }?.maxByOrNull { it.quality } }.getOrNull() else null
            if(ready && done!=null) engine?.setOnUtteranceProgressListener(object:UtteranceProgressListener() {
                private val main=Handler(Looper.getMainLooper())
                override fun onStart(id:String?) {}
                override fun onDone(id:String?) { main.post { ended(id) } }
                // An unheard sentence must not hold up what follows it.
                @Deprecated("Deprecated in Java") override fun onError(id:String?) { main.post { ended(id) } }
            })
            if(!ready) mute?.invoke()
            waiting?.let(::now)
        }
    }
    private fun ended(id:String?) { if(id=="end-$turn") done?.invoke() }
    private fun now(parts:List<ReadText>) {
        waiting=null
        if(!ready) return
        turn++
        parts.forEachIndexed { i,part ->
            if(english!=null) tts?.setVoice(if(part.english) english else turkish)
            tts?.speak(part.text,if(i==0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,null,if(i==parts.lastIndex) "end-$turn" else "part-$turn")
        }
        if(english!=null) tts?.setVoice(turkish)
    }
    fun read(text:String) { if(!screenReader) say(text) }
    fun say(text:String)=sayAll(listOf(ReadText(text)))
    /** A long text goes in parts, because engines limit the length of one. */
    fun sayAll(parts:List<ReadText>):Boolean { if(ready) now(parts) else waiting=parts; return ready }
    fun stop() { waiting=null; tts?.stop() }
    override fun close() { open.remove(this); waiting=null; tts?.shutdown(); tts=null }
    companion object {
        private val open=java.util.concurrent.CopyOnWriteArraySet<Reader>()
        /** True while the app itself talks, so that it does not listen to itself. */
        val anySpeaking get()=open.any { it.speaking }
    }
}

/** First launch, and later from the settings. [accept] is null when it was accepted before. */
@Composable internal fun Welcome(speech:Boolean,rate:Float,leave:()->Unit,accept:(()->Unit)?) {
    val ctx=LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    val titles=listOf(R.string.intro_hold,R.string.intro_sounds,R.string.intro_silence,R.string.intro_trial)
    val texts=listOf(R.string.intro_hold_text,R.string.intro_sounds_text,R.string.intro_silence_text,R.string.intro_trial_text)
    val patterns=listOf(Pattern.BARS,Pattern.DOTS,Pattern.BROKEN,Pattern.FULL)
    val reader=remember { Reader(ctx,rate) }
    val tones=remember { Tones(SoundProfile()) }
    val scope=rememberCoroutineScope()
    var beeps by remember { mutableStateOf<Job?>(null) }
    fun quiet() { beeps?.cancel(); tones.stop(); reader.stop() }
    DisposableEffect(Unit) { onDispose { beeps?.cancel(); tones.close(); reader.close() } }
    val title=stringResource(titles[step]); val text=stringResource(texts[step])
    LaunchedEffect(step) { if(speech) reader.read("$title. $text") }
    BackHandler(enabled=step>0 || accept==null) { quiet(); if(step>0) step-- else leave() }
    key(step) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                Tile(patterns[step],tactile,Modifier.fillMaxWidth().height(170.dp).padding(horizontal=24.dp,vertical=20.dp),.5f)
                Column(Modifier.padding(horizontal=24.dp).padding(bottom=20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    BigTitle(title)
                    Body(text)
                    if(step==3) Body(stringResource(R.string.prototype_safety))
                }
                if(step==1) {
                    Line()
                    Zone(stringResource(R.string.hear_beep),note=stringResource(R.string.hear_beep_note)) {
                        quiet()
                        beeps=scope.launch {
                            // The same pace as in a walk, from 1.5 m down to 0.6 m.
                            for(i in 0..14) { runCatching { tones.play(Tones.TICK,0) }; delay(NearGuard.pace(1.5f-.9f*i/14)) }
                        }
                    }
                    Line()
                    Zone(stringResource(R.string.hear_stop),note=stringResource(R.string.hear_stop_note)) { quiet(); reader.say(NearGuard.STOP) }
                }
            }
            val last=step==titles.lastIndex
            Zone(stringResource(if(!last) R.string.next else if(accept!=null) R.string.accept else R.string.close),filled=true,min=128.dp,
                note=stringResource(R.string.step_of,step+1,titles.size)) {
                quiet()
                if(!last) step++ else (accept ?: leave)()
            }
        }
    }
}
