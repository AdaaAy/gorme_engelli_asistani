package dev.adim.lab.feedback

import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice

/** The voice the user picked, stored as engine package and voice name. Empty means the device decides. */
internal data class VoiceChoice(val engine:String="",val name:String="") {
    fun save(ctx:Context)=ctx.getSharedPreferences("navigation",Context.MODE_PRIVATE).edit()
        .putString("voiceEngine",engine).putString("voiceName",name).apply()
    companion object {
        fun load(ctx:Context):VoiceChoice {
            val p=ctx.getSharedPreferences("navigation",Context.MODE_PRIVATE)
            return VoiceChoice(p.getString("voiceEngine","").orEmpty(),p.getString("voiceName","").orEmpty())
        }
    }
}

/** Installed speech engines as package and label. */
internal fun engines(ctx:Context)=ctx.packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE),0)
    .map { it.serviceInfo.packageName to it.loadLabel(ctx.packageManager).toString() }.distinctBy { it.first }

/** An engine that was removed since it was picked must not leave the app mute. */
internal fun speechEngine(ctx:Context,choice:VoiceChoice=VoiceChoice.load(ctx),ready:(Int)->Unit)=
    if(choice.engine.isNotEmpty() && engines(ctx).any { it.first==choice.engine }) TextToSpeech(ctx.applicationContext,ready,choice.engine)
    else TextToSpeech(ctx.applicationContext,ready)

internal fun offlineTurkish(engine:TextToSpeech)=offline(engine,"tr")
internal fun offline(engine:TextToSpeech,language:String):List<Voice> =engine.voices.orEmpty().filter {
    it.locale.language==language && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
}.sortedBy { it.name }
