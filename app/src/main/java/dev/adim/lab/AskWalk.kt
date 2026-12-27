package dev.adim.lab

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.adim.core.answer

/** Listens for one short answer. */
private class Ear(ctx:Context,private val heard:(List<String>)->Unit) {
    private val recognizer=SpeechRecognizer.createSpeechRecognizer(ctx).apply {
        setRecognitionListener(object:RecognitionListener {
            override fun onResults(results:Bundle?) = heard(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty())
            override fun onError(error:Int) = heard(emptyList())
            override fun onReadyForSpeech(params:Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB:Float) {}
            override fun onBufferReceived(buffer:ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults:Bundle?) {}
            override fun onEvent(eventType:Int,params:Bundle?) {}
        })
    }
    fun listen()=recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"tr-TR").putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true))
    fun close()=recognizer.destroy()
}

/**
 * Asks on the home screen whether to start, and starts on a plain yes. It asks twice at most and then stays quiet,
 * so touching works as before. It never listens during a walk. [finished] is called once nothing more will be asked.
 */
@Composable internal fun AskWalk(rate:Float,finished:()->Unit,prompt:String?=null,decline:(()->Unit)?=null,start:()->Unit) {
    val ctx=LocalContext.current
    if(!remember { SpeechRecognizer.isRecognitionAvailable(ctx) }) return
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if(it) allowed=true else finished() }
    if(!allowed) { LaunchedEffect(Unit) { permission.launch(Manifest.permission.RECORD_AUDIO) }; return }
    val question=prompt ?: stringResource(R.string.ask_walk)
    val again=stringResource(R.string.ask_again)
    val starting=stringResource(R.string.ask_starting)
    val not=stringResource(R.string.ask_not)
    LifecycleResumeEffect(Unit) {
        var ear:Ear?=null
        var reader:Reader?=null
        var after:(()->Unit)?=null
        var tries=0
        var open=true
        fun say(text:String,then:()->Unit) { after=then; reader?.say(text) }
        fun listen() { if(open) ear?.listen() }
        reader=Reader(ctx,rate,done={ if(open) after?.also { after=null }?.invoke() })
        ear=Ear(ctx) { heard ->
            if(open) when(answer(heard)) {
                true -> if(prompt==null) say(starting) { finished(); start() } else { finished(); start() }
                false -> if(decline==null) say(not,finished) else { finished(); decline() }
                null -> if(++tries<2) say(again,::listen) else finished()
            }
        }
        say(question,::listen)
        onPauseOrDispose { open=false; ear?.close(); reader?.close() }
    }
}
