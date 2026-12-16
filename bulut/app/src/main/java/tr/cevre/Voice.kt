package tr.cevre

import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.content.Context
import java.util.Locale

class Voice(context: Context, private val finished:(Notice,AudioEnd,Long)->Unit, private val started: (Notice,Long) -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private var serial = 0
    private var speaking = false
    private var current: Notice? = null
    private var engine: TextToSpeech? = null
    var status = "Türkçe ses hazırlanıyor"
        private set
    var ready = false
        private set
    var navigationAudio = false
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
        if (navigationAudio) {
            tts.setAudioAttributes(android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
        }
        ready = true
        status = "Türkçe ses hazır"
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {
                val now = clock()
                handler.post {
                    if (id == serial.toString()) current?.let {
                        if (it.expired(now)) interrupt(AudioEnd.EXPIRED)
                        else {
                            speaking = true
                            started(it,now)
                            handler.postDelayed({
                                if (id == serial.toString() && current != null) interrupt(AudioEnd.TIMEOUT)
                            },it.speechBudget)
                        }
                    }
                }
            }
            override fun onDone(id: String) {
                val at = clock()
                handler.post { if (id == serial.toString()) finish(AudioEnd.DONE,at) }
            }
            override fun onStop(id:String, interrupted:Boolean) {
                handler.post { if (id == serial.toString()) finish(AudioEnd.STOP) }
            }
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onError(id: String) { handler.post { if (id == serial.toString()) error() } }
        })
    }
    private fun error() { finish(AudioEnd.ERROR); status = "Ses üretilemedi. Türkçe ses paketini ve medya sesini kontrol edin." }
    fun speak(text: String, notice: Notice? = null) {
        if (!ready || notice?.expired() == true) {
            notice?.let { finished(it,if (!ready) AudioEnd.ERROR else AudioEnd.EXPIRED,clock()) }
            return
        }
        finish(AudioEnd.REPLACED)
        val id = ++serial
        current = notice
        status = "Türkçe ses hazır"
        if (engine?.speak(text,TextToSpeech.QUEUE_FLUSH,null,id.toString()) != TextToSpeech.SUCCESS) error()
        if (notice != null) handler.postDelayed({ if (id == serial && current != null && !speaking) interrupt(AudioEnd.EXPIRED) },
            (notice.ttl - (clock() - notice.at)).coerceAtLeast(0))
    }
    private fun finish(reason:AudioEnd,at:Long = clock()) {
        current?.let { finished(it,reason,at) }
        current = null
        speaking = false
    }
    private fun interrupt(reason:AudioEnd) { serial++; engine?.stop(); finish(reason) }
    fun stop() = interrupt(AudioEnd.STOP)
    fun close() { stop(); engine?.shutdown(); engine = null; handler.removeCallbacksAndMessages(null) }
}
