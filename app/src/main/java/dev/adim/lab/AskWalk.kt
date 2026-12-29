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

/**
 * Asks one yes-or-no question by voice. It asks twice at most and then stays quiet, so touching works as before.
 * It never listens during a walk. [finished] is called once nothing more will be asked.
 */
@Composable internal fun AskWalk(rate:Float,finished:()->Unit,prompt:String,decline:(()->Unit)?=null,
                                 unavailable:(()->Unit)?=null,start:()->Unit) {
    val ctx=LocalContext.current
    if(!remember { SpeechRecognizer.isRecognitionAvailable(ctx) }) {
        LaunchedEffect(Unit) { unavailable?.invoke() }
        return
    }
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if(it) allowed=true else (unavailable ?: finished)()
    }
    if(!allowed) { LaunchedEffect(Unit) { permission.launch(Manifest.permission.RECORD_AUDIO) }; return }
    val question=prompt
    val again=stringResource(R.string.ask_yes_no)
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
                true -> { finished(); start() }
                false -> if(decline==null) say(not,finished) else { finished(); decline() }
                null -> if(++tries<2) say(again,::listen) else finished()
            }
        }
        say(question,::listen)
        onPauseOrDispose { open=false; ear?.close(); reader?.close() }
    }
}

