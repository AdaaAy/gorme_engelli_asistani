package dev.adim.lab.feedback

import android.content.Context
import android.media.*
import android.os.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.adim.core.*
import dev.adim.lab.model.now
import java.io.Closeable

/** [rate] is the speed of speech, 1 is the normal speed of the device. */
data class Feedback(val speech:Boolean=false,val tones:Boolean=false,val vibration:Boolean=false,val rate:Float=1f) {
    val enabled get() = speech || tones || vibration
}

/** Warnings share the media volume. Below 40 % a street easily covers them. */
internal fun quiet(context:Context):Boolean {
    val audio=context.getSystemService(AudioManager::class.java) ?: return false
    val max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    return !audio.isVolumeFixed && max>0 && audio.getStreamVolume(AudioManager.STREAM_MUSIC)*10<max*4
}

/** The best installed Turkish voice that works offline. */
internal fun turkish(engine:TextToSpeech)=engine.voices.orEmpty().filter {
    it.locale.language=="tr" && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
}.maxByOrNull { it.quality }

/** A name is worth less than any other sentence. An answer the user asked for only gives way to surface warnings. */
internal fun cuts(next:String,speaking:String?)=when(speaking) {
    "object" -> next!="object"
    "answer" -> next=="ground" || next=="sight" || next=="close"
    // Somebody in the way is worth more than a note about the model, the tablet or the volume.
    "sight","tilt","volume" -> next=="close"
    else -> false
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
    private val app=context.applicationContext
    private val resources=context.resources
    private var tts:TextToSpeech?=null
    private var speaker=false
    /** Speech is off, or this device has no offline Turkish voice. False while the voice is still loading. */
    private var voiceless=!prefs.speech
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
    /** Tag of the low priority sentence that was requested last. */
    private var saying:String?=null
    /** The session is over and its last message is still on the way. */
    @Volatile private var ending=false
    private var wake:PowerManager.WakeLock?=null
    private val finish=Runnable { release() }
    private val shakeAgain=Runnable { if(ending) shake() }
    init {
        // A new session has its own voice. The last message of the previous one is out of date.
        last?.release()
        if(guiding && audioValid) audio.registerAudioDeviceCallback(deviceChange,main)
        if(prefs.tones) runCatching { tones.prepare() }.onFailure { info("Ses hazırlığı başarısız") }
        if (prefs.vibration && !vibrator.hasVibrator()) info("Titreşim desteklenmiyor")
        if (prefs.speech) {
            tts=TextToSpeech(context.applicationContext) { status ->
                main.post {
                    if (!closed) setup(status)
                    else if(ending) { setup(status); farewell() }
                }
            }
        }
    }

    private fun setup(status:Int) {
        val engine=tts ?: return
        var first:String?=null
        if (status==TextToSpeech.SUCCESS) {
            val voice=turkish(engine)
            if (voice!=null && engine.setVoice(voice)==TextToSpeech.SUCCESS) {
                speaker=true
                engine.setSpeechRate(prefs.rate)
                // The first trial sentence is offered before the voice is ready. Say it now.
                current?.takeIf { gate!=null && previousSpoken==null && it.risk==Risk.STALE && !closed }?.let {
                    previousSpoken=it.message; spokenAt=now()
                    first=it.message
                }
                engine.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                @Suppress("OVERRIDE_DEPRECATION")
                engine.setOnUtteranceProgressListener(object: UtteranceProgressListener() {
                    override fun onStart(id:String?) { if (!closed) record("${now()},tts_start,$id") }
                    override fun onDone(id:String?) {
                        if(id==END) main.post(finish)
                        if(id?.startsWith("route-")==true) sentenceDone()
                        if (!closed) record("${now()},tts_done,$id")
                    }
                    @kotlin.Deprecated("Android legacy callback")
                    override fun onError(id:String?) {
                        if(id==END) main.post(finish)
                        if(id?.startsWith("route-")==true) sentenceDone()
                        if (!closed) record("${now()},tts_error,$id")
                    }
                })
            }
        }
        voiceless=!speaker
        first?.let { record("${now()},tts_request_${engine.speak(it,TextToSpeech.QUEUE_ADD,null,"first")},first") }
        if(!closed) info(if (speaker) "Türkçe çevrimdışı ses hazır" else if(gate!=null) resources.getString(dev.adim.lab.R.string.no_voice)
            else "Türkçe çevrimdışı ses bulunamadı")
    }

    /** Low priority speech. It cuts nothing but a name, and the next warning flushes it. */
    fun say(text:String,time:Long,allowed:()->Boolean,tag:String="route",started:()->Unit) {
        if(closed || !prefs.speech) return
        main.post {
            if(closed || !speaker || now()-time>250_000_000L || !allowed()) return@post
            val busy=tts?.isSpeaking==true
            if(busy && !cuts(tag,saying)) return@post
            saying=tag
            // Heard before the first word.
            if(tag=="close") attention(time)
            // Before speak, so a fast completion callback cannot arrive first.
            started()
            val code=tts?.speak(text,if(busy) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,null,"$tag-$time")
            if(code!=TextToSpeech.SUCCESS && tag=="route") sentenceDone()
            record("${now()},${tag}_request_$code,$tag-$time")
        }
    }

    /** The user asked, so this cuts ordinary sentences. It never cuts "Dur", and the next warning cuts it. */
    fun answer(text:String,time:Long,allowed:()->Boolean) {
        if(closed || !prefs.speech) return
        main.post {
            if(closed || !speaker || !allowed() || sounding?.risk==Risk.URGENT && tts?.isSpeaking==true) return@post
            saying="answer"
            val code=tts?.speak(text,TextToSpeech.QUEUE_FLUSH,null,"answer-$time")
            record("${now()},answer_request_$code,answer-$time")
        }
    }

    private fun attention(time:Long) {
        if(prefs.tones) runCatching { tones.play(730,0); record("${now()},close_tone_request,$time") }.onFailure { record("${now()},close_tone_error,$time") }
        if(prefs.vibration && vibrator.hasVibrator()) runCatching { vibrator.vibrate(VibrationEffect.createOneShot(100,VibrationEffect.DEFAULT_AMPLITUDE)) }
    }

    /** Two low tones instead of the sentence about missing depth. A warning that still runs is out of date and ends. */
    fun lost(time:Long) {
        if(closed) return
        main.post {
            if(closed || now()-time>250_000_000L) return@post
            if(sounding?.risk==Risk.URGENT) silence()
            if(prefs.tones || voiceless) runCatching { tones.play(Tones.LOST,0); record("${now()},lost_request,$time") }
                .onFailure { record("${now()},lost_error,$time") }
        }
    }

    /** One long vibration for a message that may not be heard. */
    fun nudge() {
        if(closed || !prefs.vibration || !vibrator.hasVibrator()) return
        main.post { if(!closed) runCatching {
            vibrator.vibrate(VibrationEffect.createOneShot(400,VibrationEffect.DEFAULT_AMPLITUDE))
            record("${now()},nudge_request,")
        } }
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
            // Without a sentence, "measuring began" and "cannot see" must not sound the same.
            val sign=if(gate==null || !voiceless) null else when(a.risk) { Risk.UNCERTAIN -> Tones.READY; Risk.STALE -> Tones.LOST; else -> null }
            if (prefs.vibration && vibrator.hasVibrator()) runCatching {
                val pattern=when {
                    a.risk==Risk.URGENT -> longArrayOf(0,95,50,95,50,140)
                    a.risk.priority>=3 -> longArrayOf(0,100,60,100)
                    sign==Tones.LOST -> longArrayOf(0,300,150,300)
                    else -> longArrayOf(0,70)
                }
                vibrator.vibrate(VibrationEffect.createWaveform(pattern,-1))
                record("${now()},vibrate_request,$id")
            }.onFailure { record("${now()},vibrate_error,$id") }
            val kind=when(sign) { Tones.READY -> "_ready"; Tones.LOST -> "_lost"; else -> "" }
            if (prefs.tones) runCatching {
                val freq=sign ?: when { a.risk==Risk.URGENT -> 1000; a.risk.priority>=3 -> 730; else -> 450 }
                val pan=when { guiding -> 0; a.side==Side.LEFT -> -48; a.side==Side.RIGHT -> 48; else -> 0 }
                tones.play(freq,pan)
                record("${now()},tone_request$kind,$id")
            }.onFailure { record("${now()},tone_error$kind,$id") }
            val message=spoken(a,resources.getString(dev.adim.lab.R.string.prototype_stop_scan))
            if(a.risk==Risk.URGENT) urgentAt=now()
            if (prefs.speech && speaker && message.isNotBlank() && (previousSpoken!=message || time-spokenAt>3_000_000_000L)) {
                spokenAt=time
                previousSpoken=message
                saying=null
                val code=tts?.speak(message,TextToSpeech.QUEUE_FLUSH,null,id)
                record("${now()},tts_request_${code},$id")
            }
            sounding=a
        }
    }


    /** Parking sensor beep. It cuts every sentence that is not about what is near. */
    fun tick(time:Long,level:Float=1f) {
        if(closed) return
        main.post {
            if(closed || now()-time>250_000_000L) return@post
            if(sounding?.risk==Risk.URGENT) { if(tts?.isSpeaking==true && now()-urgentAt<700_000_000L) return@post }
            // A sentence about missing depth is out of date once something is near.
            // Which thing it is and what the user asked for are heard together with the beeps.
            else if(tts?.isSpeaking==true && saying !in listOf("what","answer","close")) { tts?.stop(); sounding=null }
            if(prefs.tones) runCatching { tones.play(Tones.TICK,0,level); record("${now()},tick_request,$time") }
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
    override fun close()=close(false)

    /**
     * Main thread. When warnings end without the user asking for it, silence would sound like a clear path.
     * Then a falling tone, a long vibration and one sentence follow, and only after that everything is released.
     */
    fun close(unexpected:Boolean) {
        if(closed) return
        closed=true
        if(guiding && profile.calibrated) audio.unregisterAudioDeviceCallback(deviceChange)
        silence()
        if(!unexpected || !prefs.enabled) { release(); return }
        ending=true
        last=this
        // The screen may already be off. The limit is a fallback, normally the end of the sentence releases it.
        wake=runCatching { app.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"adimlab:ending").apply { acquire(ENDING_MS+1_000) } }.getOrNull()
        main.postDelayed(finish,ENDING_MS)
        if(prefs.vibration && vibrator.hasVibrator()) {
            shake()
            // Android cancels an app's vibration at the moment the screen turns off.
            main.postDelayed(shakeAgain,1_200)
        }
        // Without an offline Turkish voice the tone is the only sound left, so it ignores its own setting.
        if(prefs.tones || !speaker) runCatching { tones.play(Tones.END,0); record("${now()},end_tone_request,") }
            .onFailure { record("${now()},end_tone_error,") }
        farewell()
    }
    private fun shake() {
        runCatching {
            // Other usages are refused for an app in the background.
            @Suppress("DEPRECATION")
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0,400,150,400),-1),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            record("${now()},end_vibrate_request,")
        }.onFailure { record("${now()},end_vibrate_error,") }
    }
    private fun farewell() {
        if(!prefs.speech || !speaker) return
        val engine=tts ?: return
        engine.playSilentUtterance(Tones.END_MS,TextToSpeech.QUEUE_FLUSH,null)
        val code=engine.speak(resources.getString(dev.adim.lab.R.string.warnings_stopped),TextToSpeech.QUEUE_ADD,null,END)
        record("${now()},end_tts_request_$code,")
    }
    private fun release() {
        ending=false
        if(last===this) last=null
        main.removeCallbacks(finish)
        main.removeCallbacks(shakeAgain)
        tones.close()
        tts?.shutdown()
        tts=null
        wake?.let { runCatching { if(it.isHeld) it.release() } }
        wake=null
    }
    companion object {
        private const val END="ending"
        private const val ENDING_MS=7_000L
        /** At most one, only while its last message runs. Main thread. */
        private var last:Signals?=null
    }
}
