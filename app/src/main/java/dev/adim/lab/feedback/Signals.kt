package dev.adim.lab.feedback

import android.content.Context
import android.media.*
import android.os.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.adim.core.*
import dev.adim.lab.model.now
import java.io.Closeable

data class Feedback(val speech:Boolean=false,val tones:Boolean=false,val vibration:Boolean=false) {
    val enabled get() = speech || tones || vibration
}

/** A trial warning brings its own sentence. The generic one must not replace it. */
internal fun spoken(a:Alert,generic:String)=if(a.risk.priority==1 && a.note==null) generic else a.message

class Signals(
    context:Context, private val prefs:Feedback, private val record:(String)->Unit,
    private val info:(String)->Unit,private val guiding:Boolean=false,
    private val profile:SoundProfile=SoundProfile(),private val invalidateAudio:()->Unit={},
    private val gate:((Alert,Long)->Boolean)?=null,private val sentenceDone:()->Unit={}
) :Closeable {
    private val main=Handler(Looper.getMainLooper())
    private val policy=CuePolicy()
    private val routeGate=RouteSpeechGate()
    private val resources=context.resources
    private var tts:TextToSpeech?=null
    private var speaker=false
    private val vibrator=if (Build.VERSION.SDK_INT>=31) context.getSystemService(VibratorManager::class.java).defaultVibrator
        else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
    private val tones=Tones(profile)
    private var guideAt=0L
    private var alertAt=0L
    private var urgentAt=0L
    private var spokenAt=0L
    private var previousSpoken:String?=null
    private var lastRoute:RouteState?=null
    private var lastStep=-1
    private var phase=0
    private var lastRefresh=Refresh.IDLE
    private var lastDirection:Side?=null
    private var notifiedLoss=false
    private var audioValid=profile.calibrated
    private val audio=context.getSystemService(AudioManager::class.java)
    private val deviceChange=object:AudioDeviceCallback() {
        private var initialized=false
        override fun onAudioDevicesAdded(added:Array<out AudioDeviceInfo>) {
            if(initialized && added.any { it.isSink }) disableDirections()
            initialized=true
        }
        override fun onAudioDevicesRemoved(removed:Array<out AudioDeviceInfo>) {
            if(removed.any { it.isSink }) disableDirections()
        }
        fun disableDirections() {
            if(closed || !audioValid) return
            audioValid=false
            if(lastDirection!=null) tones.stop()
            record("${now()},audio_device_changed,")
            storeProfile(context,profile.copy(calibrated=false))
            invalidateAudio()
            info("Ses çıkışı değişti. Çift ton kapatıldı. Ses testini tekrarlayın.")
        }
    }
    @Volatile private var currentGuide:Guide=Guide()
    @Volatile private var closed=false
    @Volatile private var current:Alert?=null
    private var sounding:Alert?=null
    init {
        if(guiding && audioValid) audio.registerAudioDeviceCallback(deviceChange,main)
        if(prefs.tones) runCatching { tones.prepare() }.onFailure { info("Ses hazırlığı başarısız") }
        if (prefs.vibration && !vibrator.hasVibrator()) info("Titreşim desteklenmiyor")
        if (prefs.speech) {
            tts=TextToSpeech(context.applicationContext) { status ->
                main.post {
                    if (!closed) setup(status)
                }
            }
        }
    }

    private fun setup(status:Int) {
        val engine=tts ?: return
        var first:String?=null
        if (status==TextToSpeech.SUCCESS) {
            val voice=engine.voices.orEmpty().firstOrNull {
                it.locale.language=="tr" && !it.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
            }
            if (voice!=null && engine.setVoice(voice)==TextToSpeech.SUCCESS) {
                speaker=true
                // The first trial sentence is offered before the voice is ready. Say it now.
                current?.takeIf { gate!=null && previousSpoken==null && it.risk==Risk.STALE }?.let {
                    previousSpoken=it.message; spokenAt=now()
                    first=it.message
                }
                engine.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                @Suppress("OVERRIDE_DEPRECATION")
                engine.setOnUtteranceProgressListener(object: UtteranceProgressListener() {
                    override fun onStart(id:String?) { if (!closed) record("${now()},tts_start,$id") }
                    override fun onDone(id:String?) {
                        if(id?.startsWith("route-")==true) sentenceDone()
                        if (!closed) record("${now()},tts_done,$id")
                    }
                    @kotlin.Deprecated("Android legacy callback")
                    override fun onError(id:String?) {
                        if(id?.startsWith("route-")==true) sentenceDone()
                        if (!closed) record("${now()},tts_error,$id")
                    }
                })
            }
        }
        first?.let { record("${now()},tts_request_${engine.speak(it,TextToSpeech.QUEUE_ADD,null,"first")},first") }
        info(if (speaker) "Türkçe çevrimdışı ses hazır" else "Türkçe çevrimdışı ses bulunamadı")
    }

    /** Low priority speech. It never cuts anything, and the next warning flushes it. */
    fun say(text:String,time:Long,allowed:()->Boolean,tag:String="route",started:()->Unit) {
        if(closed || !prefs.speech) return
        main.post {
            if(closed || !speaker || now()-time>250_000_000L || tts?.isSpeaking==true || !allowed()) return@post
            // Before speak, so a fast completion callback cannot arrive first.
            started()
            val code=tts?.speak(text,TextToSpeech.QUEUE_ADD,null,"$tag-$time")
            if(code!=TextToSpeech.SUCCESS && tag=="route") sentenceDone()
            record("${now()},${tag}_request_$code,$tag-$time")
        }
    }

    fun offerRoute(route:RouteHint,time:Long) {
        if(closed || !guiding || !prefs.speech) return
        main.post {
            if(closed || !speaker || now()-time !in 0L..250_000_000L ||
                !routeGate.permits(now(),current?.risk,tts?.isSpeaking==true)) return@post
            if(route.refresh==Refresh.UPDATED && lastRefresh!=route.refresh) { lastStep=-1; phase=0 }
            lastRefresh=route.refresh
            val turn=route.turn
            val isTurn=(route.state==RouteState.FOLLOW || route.state==RouteState.ALIGN && turn?.phase==3) &&
                turn!=null && turn.phase>0 && (turn.index!=lastStep || turn.phase>phase)
            val text=when {
                isTurn -> turn!!.prompt
                route.state!=lastRoute && route.state !in listOf(RouteState.LOCAL,RouteState.FOLLOW) -> route.state.label
                else -> null
            } ?: return@post
            if(tts?.speak(text,TextToSpeech.QUEUE_ADD,null,"route-$time")==TextToSpeech.SUCCESS) {
                lastRoute=route.state
                if(isTurn) { lastStep=turn!!.index; phase=turn.phase }
                record("${now()},route_request,$time")
            }
        }
    }

    fun offer(a:Alert,time:Long,guide:Guide=Guide()) {
        if (closed || !prefs.enabled) return
        current=a
        currentGuide=guide
        val fire=gate?.invoke(a,time) ?: policy.accept(a,time)
        main.post {
            val latest=current
            if (closed || latest==null) return@post
            if (latest.risk!=a.risk || latest.side!=a.side || latest.band!=a.band ||
                (!fire && currentGuide!=guide) || now()-time>250_000_000L) return@post
            if (lastDirection!=null && lastDirection!=guide.side) {
                tones.stop()
                lastDirection=null
            }
            sounding?.let { old ->
                if ((old.risk.priority>=2 && latest.risk.priority<2) ||
                    (old.risk.priority==1 && latest.risk==Risk.OBSERVE) ||
                    old.side!=latest.side || (old.band!=latest.band && old.risk.priority>=3)) silence()
            }
            val angle=guide.angle
            if (!fire) {
                if(guiding && angle==null && guideAt>0 && !notifiedLoss && time-guideAt>1_800_000_000L &&
                    guide.reason!=Hold.ROUTE && a.risk==Risk.OBSERVE) {
                    notifiedLoss=true
                    record("${now()},direction_lost,$time")
                    if(speaker) tts?.speak("Yön önerisi yok",TextToSpeech.QUEUE_FLUSH,null,time.toString())
                }
                if (guiding && audioValid && prefs.tones && angle!=null &&
                    a.risk in listOf(Risk.OBSERVE,Risk.OBSTACLE) &&
                    time-alertAt>=350_000_000L && time-guideAt>=profile.intervalMs*1_000_000L) {
                    guideAt=time
                    runCatching {
                        tones.play(0,angle)
                        notifiedLoss=false
                        lastDirection=guide.side
                        record("${now()},direction_request,$time")
                    }.onFailure { record("${now()},direction_error,$time"); info("Yön sesi çalınamadı") }
                }
                return@post
            }
            alertAt=time
            routeGate.hazardRequested(now())
            lastDirection=null
            val id=time.toString()
            record("${now()},dispatch,$id")
            if (prefs.vibration && vibrator.hasVibrator()) runCatching {
                val pattern=when {
                    a.risk==Risk.URGENT -> longArrayOf(0,95,50,95,50,140)
                    a.risk.priority>=3 -> longArrayOf(0,100,60,100)
                    else -> longArrayOf(0,70)
                }
                vibrator.vibrate(VibrationEffect.createWaveform(pattern,-1))
                record("${now()},vibrate_request,$id")
            }.onFailure { record("${now()},vibrate_error,$id") }
            if (prefs.tones) runCatching {
                val freq=when { a.risk==Risk.URGENT -> 1000; a.risk.priority>=3 -> 730; else -> 450 }
                val pan=when { guiding -> 0; a.side==Side.LEFT -> -48; a.side==Side.RIGHT -> 48; else -> 0 }
                tones.play(freq,pan)
                record("${now()},tone_request,$id")
            }.onFailure { record("${now()},tone_error,$id") }
            val message=spoken(a,resources.getString(dev.adim.lab.R.string.prototype_stop_scan))
            if(a.risk==Risk.URGENT) urgentAt=now()
            if (prefs.speech && speaker && message.isNotBlank() && (previousSpoken!=message || time-spokenAt>3_000_000_000L)) {
                spokenAt=time
                previousSpoken=message
                val code=tts?.speak(message,TextToSpeech.QUEUE_FLUSH,null,id)
                record("${now()},tts_request_${code},$id")
            }
            sounding=a
        }
    }


    /** Parking sensor beep. It cuts every sentence except the short spoken stop. */
    fun tick(time:Long) {
        if(closed) return
        main.post {
            if(closed || now()-time>250_000_000L) return@post
            if(sounding?.risk==Risk.URGENT) { if(tts?.isSpeaking==true && now()-urgentAt<700_000_000L) return@post }
            // A sentence about missing depth is out of date once something is near.
            else if(tts?.isSpeaking==true) { tts?.stop(); sounding=null }
            if(prefs.tones) runCatching { tones.play(Tones.TICK,0); record("${now()},tick_request,$time") }
                .onFailure { record("${now()},tick_error,$time") }
            if(prefs.vibration && vibrator.hasVibrator()) runCatching {
                vibrator.vibrate(VibrationEffect.createOneShot(30,VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
    }
    private fun silence() {
        tts?.stop()
        if (prefs.vibration) runCatching { vibrator.cancel() }
        tones.stop()
        sounding=null
    }
    override fun close() {
        closed=true
        if(guiding && profile.calibrated) audio.unregisterAudioDeviceCallback(deviceChange)
        silence()
        tones.close()
        tts?.shutdown()
        tts=null
    }
}
