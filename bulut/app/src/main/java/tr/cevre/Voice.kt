package tr.cevre

import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.content.Context
import java.util.Locale

class Voice(context: Context, private val started: (Notice,Long) -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private var serial = 0
    private var current: Notice? = null
    private var engine: TextToSpeech? = null
    var status = "Türkçe ses hazırlanıyor"
        private set
    private var ready = false
    init {
        engine = TextToSpeech(context.applicationContext) { code ->
            handler.post { setup(code) }
        }
    }
    private fun setup(code: Int) {
        val tts = engine ?: return
        status = "Türkçe ses yok. Ayarlardan çevrimdışı Türkçe ses yükleyin."
        if (code != TextToSpeech.SUCCESS || tts.setLanguage(Locale.forLanguageTag("tr-TR")) < 0) return
        val voice = tts.voices?.firstOrNull {
            it.locale.language == "tr" && !it.isNetworkConnectionRequired &&
                !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        } ?: return
        if (tts.setVoice(voice) != TextToSpeech.SUCCESS) return
        ready = true
        status = "Türkçe ses hazır"
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {
                val now = clock()
                handler.post {
                    if (id == serial.toString()) current?.let {
                        if (it.expired()) stop() else started(it,now)
                    }
                }
            }
            override fun onDone(id: String) {}
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onError(id: String) { handler.post { if (id == serial.toString()) error() } }
        })
    }
    private fun error() { status = "Ses üretilemedi. Türkçe ses paketini ve medya sesini kontrol edin." }
    fun speak(text: String, notice: Notice? = null) {
        if (!ready || (notice != null && notice.expired())) return
        val id = ++serial
        current = notice
        status = "Türkçe ses hazır"
        if (engine?.speak(text,TextToSpeech.QUEUE_FLUSH,null,id.toString()) != TextToSpeech.SUCCESS) error()
        if (notice != null) handler.postDelayed({ if (id == serial) stop() },
            (notice.ttl - (clock() - notice.at)).coerceAtLeast(0))
    }
    fun stop() { serial++; current = null; engine?.stop() }
    fun close() { stop(); engine?.shutdown(); engine = null; handler.removeCallbacksAndMessages(null) }
}
