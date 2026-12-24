package com.gormeasistani.audio

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Android'in yerleşik TextToSpeech motoru. Uygulama ömrü boyunca tek örnek tutulur:
 * motoru başlatmak yüzlerce ms sürebilir, uyarı anında bunu ödemek istemeyiz.
 *
 * Not: TTS'in kendisi de gecikmeli olabilir. Kritik uyarılar için `AlertCuePlayer`
 * (önceden kaydedilmiş kısa sesler) kullanılır; TTS ayrıntıyı sonra söyler.
 */
class AndroidTtsSpeaker(
    context: Context,
    private val locale: Locale = Locale.forLanguageTag("tr-TR"),
) : SpeechOutput {

    private val _state = MutableStateFlow<SpeechState>(SpeechState.Initializing)
    override val state: StateFlow<SpeechState> = _state.asStateFlow()

    private val utteranceCounter = AtomicLong()

    // Başlatma geri çağrısı asenkron gelir; o ana kadar tts atanmış olur.
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status -> onInit(status) }
    override val isSpeaking: Boolean get() = tts.isSpeaking

    private fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            _state.value = SpeechState.Error("TTS motoru başlatılamadı (status=$status)")
            return
        }
        tts.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        _state.value = when (tts.setLanguage(locale)) {
            TextToSpeech.LANG_MISSING_DATA ->
                SpeechState.Error("Türkçe ses verisi eksik. Ayarlar > Metin okuma çıkışı'ndan indirin.")
            TextToSpeech.LANG_NOT_SUPPORTED ->
                SpeechState.Error("TTS motoru Türkçe desteklemiyor.")
            else -> SpeechState.Ready
        }
    }

    override fun speak(text: String, priority: SpeechPriority): Boolean {
        if (_state.value !is SpeechState.Ready) return false
        val queueMode = when (priority) {
            SpeechPriority.CRITICAL -> TextToSpeech.QUEUE_FLUSH
            SpeechPriority.NORMAL -> TextToSpeech.QUEUE_ADD
        }
        return tts.speak(text, queueMode, null, "utt-${utteranceCounter.incrementAndGet()}") == TextToSpeech.SUCCESS
    }

    override fun stop() {
        tts.stop()
    }

    override fun shutdown() {
        tts.shutdown()
    }
}
