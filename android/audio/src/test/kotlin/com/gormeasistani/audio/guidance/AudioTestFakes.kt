package com.gormeasistani.audio.guidance

import com.gormeasistani.audio.AlertCue
import com.gormeasistani.audio.AlertCuePlayer
import com.gormeasistani.audio.SpeechOutput
import com.gormeasistani.audio.SpeechPriority
import com.gormeasistani.audio.SpeechState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Cue ve konuşma çağrılarını tek listede sırayla tutar: sıra testi için. */
class EventLog {
    val events = mutableListOf<String>()
}

class FakeCuePlayer(private val log: EventLog, var canPlay: Boolean = true) : AlertCuePlayer {
    val played = mutableListOf<AlertCue>()
    override fun play(cue: AlertCue): Boolean {
        if (!canPlay) return false
        played += cue
        log.events += "cue:$cue"
        return true
    }
    override fun release() = Unit
}

class FakeSpeech(private val log: EventLog) : SpeechOutput {
    val spoken = mutableListOf<Pair<String, SpeechPriority>>()
    override var isSpeaking = false
    override val state: StateFlow<SpeechState> = MutableStateFlow(SpeechState.Ready)
    var acceptsSpeech = true
    override fun speak(text: String, priority: SpeechPriority): Boolean {
        if (!acceptsSpeech) return false
        spoken += text to priority
        log.events += "speak:$priority"
        return true
    }
    override fun stop() = Unit
    override fun shutdown() = Unit
}
