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
import dev.adim.core.Choice
import dev.adim.core.choice

/** Listens for one short answer. */
/** [question] is false for the ear that waits for commands; every other ear asks something and has priority. */
internal class Ear(ctx:Context,private val question:Boolean=true,partial:((List<String>)->Unit)?=null,private val heard:(List<String>)->Unit) {
    private val early=partial!=null
    private fun done(results:List<String>) { if(question) Commands.questions.remove(this); heard(results) }
    private val recognizer=SpeechRecognizer.createSpeechRecognizer(ctx).apply {
        setRecognitionListener(object:RecognitionListener {
            override fun onResults(results:Bundle?) = done(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty())
            override fun onError(error:Int) { android.util.Log.i("AdimLab","Voice: recogniser error $error"); done(emptyList()) }
            override fun onReadyForSpeech(params:Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB:Float) {}
            override fun onBufferReceived(buffer:ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults:Bundle?) { partial?.invoke(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()) }
            override fun onEvent(eventType:Int,params:Bundle?) {}
        })
    }
    /** A place name is recognised better online; a yes or a mode name is short enough for the device. */
    fun listen(offline:Boolean=true) { if(question) Commands.questions.add(this); recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"tr-TR").putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,offline).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,early)) }
    fun close() { Commands.questions.remove(this); recognizer.destroy() }
}

/**
 * Asks on the home screen which mode is wanted, and opens the one that is named. It asks twice at most and then stays
 * quiet, so touching works as before. It never listens during a walk. [finished] is called once nothing more will be asked.
 */
@Composable internal fun AskMode(rate:Float,finished:()->Unit,open:(Choice)->Unit) {
    val ctx=LocalContext.current
    if(!remember { SpeechRecognizer.isRecognitionAvailable(ctx) }) return
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if(it) allowed=true else finished() }
    if(!allowed) { LaunchedEffect(Unit) { permission.launch(Manifest.permission.RECORD_AUDIO) }; return }
    val question=stringResource(R.string.ask_mode)
    val again=stringResource(R.string.ask_again)
    val names=mapOf(Choice.WALK to stringResource(R.string.ask_starting),Choice.ROUTE to stringResource(R.string.ask_route),
        Choice.READ to stringResource(R.string.ask_read))
    val not=stringResource(R.string.ask_not)
    LifecycleResumeEffect(Unit) {
        var ear:Ear?=null
        var reader:Reader?=null
        var after:(()->Unit)?=null
        var tries=0
        var alive=true
        fun say(text:String,then:()->Unit) { after=then; reader?.say(text) }
        fun listen() { if(alive) ear?.listen() }
        reader=Reader(ctx,rate,done={ if(alive) after?.also { after=null }?.invoke() })
        ear=Ear(ctx) { heard ->
            if(alive) when(val picked=choice(heard)) {
                Choice.NONE -> say(not,finished)
                null -> if(++tries<2) say(again,::listen) else finished()
                else -> say(names.getValue(picked)) { finished(); open(picked) }
            }
        }
        say(question,::listen)
        onPauseOrDispose { alive=false; ear?.close(); reader?.close() }
    }
}

/** Asks where to go and hands over what was heard. It asks twice at most, then [heard] gets null and touching works as before. */
@Composable internal fun AskPlace(rate:Float,prompt:String,heard:(String?)->Unit) {
    val ctx=LocalContext.current
    if(!remember { SpeechRecognizer.isRecognitionAvailable(ctx) }) return
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if(it) allowed=true else heard(null) }
    if(!allowed) { LaunchedEffect(Unit) { permission.launch(Manifest.permission.RECORD_AUDIO) }; return }
    val again=stringResource(R.string.ask_target_again)
    val done by rememberUpdatedState(heard)
    LifecycleResumeEffect(prompt) {
        var ear:Ear?=null
        var reader:Reader?=null
        var after:(()->Unit)?=null
        var tries=0
        var open=true
        fun say(text:String,then:()->Unit) { after=then; reader?.say(text) }
        fun listen() { if(open) ear?.listen(offline=false) }
        reader=Reader(ctx,rate,done={ if(open) after?.also { after=null }?.invoke() })
        ear=Ear(ctx) { results ->
            val text=results.firstOrNull()?.trim()
            if(open) if(!text.isNullOrEmpty()) done(text) else if(++tries<2) say(again,::listen) else done(null)
        }
        say(prompt,::listen)
        onPauseOrDispose { open=false; ear?.close(); reader?.close() }
    }
}
