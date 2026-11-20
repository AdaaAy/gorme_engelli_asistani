package com.gormeasistani.audio

import kotlinx.coroutines.flow.StateFlow

enum class SpeechPriority {
    /** Sıraya girer (navigasyon talimatı, bilgi). */
    NORMAL,

    /** O an konuşulan her şeyi keser (engel uyarısı). */
    CRITICAL,
}

sealed interface SpeechState {
    data object Initializing : SpeechState
    data object Ready : SpeechState
    data class Error(val message: String) : SpeechState
}

/** Metni sese çeviren her şey. Testlerde sahte uygulama verilir. */
interface SpeechOutput {
    val state: StateFlow<SpeechState>
    val isSpeaking: Boolean get() = false

    /** Motor isteği kabul ederse true döner. */
    fun speak(text: String, priority: SpeechPriority = SpeechPriority.NORMAL): Boolean

    fun stop()

    fun shutdown()
}
