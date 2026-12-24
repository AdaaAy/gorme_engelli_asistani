package dev.adim.lab

import android.content.Context
import android.hardware.*
import android.media.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.adim.core.*
import dev.adim.lab.data.Outcome
import dev.adim.lab.data.SessionLog
import dev.adim.lab.feedback.Tones
import dev.adim.lab.model.now
import kotlinx.coroutines.delay
import kotlin.math.*

private class Yaw:SensorEventListener {
    var stamp=0L
    var degrees=0.0
    private val r=FloatArray(9)
    override fun onAccuracyChanged(s:Sensor?,accuracy:Int) {}
    override fun onSensorChanged(e:SensorEvent) {
        SensorManager.getRotationMatrixFromVector(r,e.values)
        if(hypot(r[2],r[5])<.7f) { stamp=0L; return }
        degrees=Math.toDegrees(atan2(-r[2].toDouble(),-r[5].toDouble()))
        stamp=e.timestamp
    }
}

@Composable internal fun ListeningPanel(base:SoundProfile,apply:(SoundProfile)->Unit,reset:()->Unit) {
    val ctx=LocalContext.current
    val sensors=remember { ctx.getSystemService(SensorManager::class.java) }
    val audio=remember { ctx.getSystemService(AudioManager::class.java) }
    val yaw=remember { Yaw() }
    val study=remember { AudioStudy(base,now()) }
    var log by remember { mutableStateOf<SessionLog?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var active by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }
    var remaining by remember { mutableIntStateOf(5) }
    val tones=remember { arrayOfNulls<Tones>(1) }
    DisposableEffect(Unit) {
        val callback=object:AudioDeviceCallback() {
            var started=false
            override fun onAudioDevicesAdded(added:Array<out AudioDeviceInfo>) {
                if(started && added.any { it.isSink }) invalidate()
                started=true
            }
            override fun onAudioDevicesRemoved(removed:Array<out AudioDeviceInfo>) {
                if(removed.any { it.isSink }) invalidate()
            }
            private fun invalidate() { tones[0]?.stop(); active=false; reset() }
        }
        audio.registerAudioDeviceCallback(callback,null)
        onDispose {
            audio.unregisterAudioDeviceCallback(callback)
            log?.finish(if(study.done) Outcome.SAVED else Outcome.INCOMPLETE) {}
        }
    }
    LifecycleResumeEffect(Unit) {
        val sensor=sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        ready=sensor!=null && sensors.registerListener(yaw,sensor,SensorManager.SENSOR_DELAY_GAME)
        onPauseOrDispose {
            sensors.unregisterListener(yaw)
            tones[0]?.stop()
            ready=false
            active=false
            yaw.stamp=0L
        }
    }
    LaunchedEffect(active,ready) {
        if(!active || !ready) return@LaunchedEffect
        try {
            val item=study.next()
            val p=item.profile
            val recorder=log ?: SessionLog(ctx,"AUDIO",null,false,{ error="Kayıt yazılamadı" }).also {
                it.row("tuning","time_ns,stage,generation,index,target_deg,frequency_hz,spread,interval_ms,pitch_range,normalized_error")
                log=it
            }
            Tones(p).use { player ->
                tones[0]=player
                val start=now()
                check(start-yaw.stamp in 0L..150_000_000L)
                val trial=TurnTrial(yaw.degrees,item.target,start)
                var next=start
                while(active && ready) {
                    val t=now()
                    check(t-yaw.stamp in 0L..150_000_000L)
                    val score=trial.sample(yaw.degrees,t)
                    if(score!=null) {
                        recorder.row("tuning",listOf(t,item.stage,study.generation,study.index,item.target,
                            p.frequency,p.spread,p.intervalMs,p.pitchRange,score).joinToString(","))
                        study.finish(score)
                        version++
                        break
                    }
                    remaining=5-((t-start)/1_000_000_000L).toInt()
                    if(t>=next) {
                        player.play(0,trial.error(yaw.degrees).roundToInt())
                        next=t+p.intervalMs*1_000_000L
                    }
                    delay(20)
                }
            }
        } catch(e:kotlinx.coroutines.CancellationException) { throw e }
        catch(_:Exception) { error="Deneme sayılmadı. Telefonu dik tutun, ses çıkışını ve sensörü kontrol edin." }
        finally { active=false; tones[0]=null }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Kişisel ses deneyi",fontWeight=FontWeight.Bold)
        Text("Oturarak deneyin. Telefonu dik ve önünüzde tutun. Sesi ortalamak için sadece telefonu sağa veya sola çevirin. Hedefe yaklaştıkça ses incelir. Yürümeyin.")
        Text("Her deneme 5 saniye. Bir tur 7 deneme. En fazla 28 turun ardından 32 çift karşılaştırma yapılır. Ara verebilirsiniz. Geri dönerseniz ölçümler saklanır ve deney sona erer.")
        if(!ready) Text("Dönüş sensörü bekleniyor veya desteklenmiyor.",color=MaterialTheme.colorScheme.error)
        error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        key(version) {
            if(study.done) {
                Text("Ortalama bağıl hata · Mevcut %.3f · Yeni %.3f".format(study.baseError,study.tunedError))
                val chosen=study.recommendation
                if(chosen==null) Text("Yeni ayar daha iyi sonuç vermedi. Mevcut ayar korundu.")
                else {
                    Text("Yeni ayarda hata daha düşüktü. Kaydetmeden önce altı yön sesini tekrar doğrulayın.")
                    Button(onClick={apply(chosen)},modifier=Modifier.fillMaxWidth()) { Text("Yeni ayarı dene") }
                }
            } else {
                Text(if(study.validation) "Karşılaştırma · ${study.index+1} / ${study.total}"
                    else "Tur ${study.generation+1} · Ses ${study.index+1} / 7",fontWeight=FontWeight.Bold)
                Button(enabled=ready,onClick={ error=null; remaining=5; active=!active },modifier=Modifier.fillMaxWidth()) {
                    Text(if(active) "İptal · $remaining sn" else "Telefon ortada · Başla")
                }
                if(study.canCheck && !active) for(full in listOf(false,true)) {
                    OutlinedButton(onClick={study.validate(full); version++},modifier=Modifier.fillMaxWidth()) {
                        Text(if(full) "32 çiftle karşılaştır" else "4 çiftle ön kontrol")
                    }
                }
            }
        }
        Text("Süre, hedef açısı, ses ayarları ve hata telefonda saklanır. Ham hareket, mikrofon ve kamera kaydı alınmaz.")
    }
}
