package dev.adim.lab.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.core.content.edit
import dev.adim.core.SoundProfile
import java.io.Closeable
import kotlin.math.*

fun loadProfile(context:Context):SoundProfile {
    val p=context.getSharedPreferences("audio",Context.MODE_PRIVATE)
    return SoundProfile(p.getInt("pitch",660),p.getFloat("pan",.85f),
        p.getInt("interval",850),p.getFloat("level",.55f),p.getBoolean("passed",false) && p.contains("range"),
        p.getFloat("range",.45f))
}
fun storeProfile(context:Context,profile:SoundProfile) {
    context.getSharedPreferences("audio",Context.MODE_PRIVATE).edit {
        putInt("pitch",profile.frequency).putFloat("pan",profile.spread)
        putInt("interval",profile.intervalMs).putFloat("level",profile.volume)
        putBoolean("passed",profile.calibrated)
        putFloat("range",profile.pitchRange)
    }
}

/** Static PCM on one thread. A rising pair always means a heading, a single tone is an alert,
 * three falling tones mean that the warnings have ended. Without a voice, three rising tones mean that
 * measuring began and two low ones that nothing can be seen. */
class Tones(private val profile:SoundProfile):Closeable {
    private val bank=mutableMapOf<Int,AudioTrack>()
    private var playing:AudioTrack?=null
    /** Stereo samples at 24 kHz. */
    internal fun wave(key:Int):ShortArray {
        val code=key.coerceAtLeast(0)
        val notes=NOTES[code]
        val pitch=profile.pitch(-key)
        val frames=when(code) { 0 -> 4560; TICK -> 1680; else -> notes?.let { it.size*4800 } ?: 2880 }
        val samples=ShortArray(frames*2)
        for(i in 0 until frames) {
            val j=if(notes!=null) i%4800 else if (code==0 && i>=2640) i-2640 else i
            val n=if(code==0) 1920 else if(notes!=null) 4800 else frames
            val hz=if(notes!=null) notes[i/4800] else if(code!=0) code else if(i>=2640) pitch*5/4 else pitch
            val envelope=min(1.0,min(j,n-1-j).coerceAtLeast(0)/190.0)
            val wave=(11000*envelope*sin(2*PI*hz*j/24000)).roundToInt().toShort()
            samples[2*i]=wave
            samples[2*i+1]=wave
        }
        return samples
    }
    private fun build(key:Int):AudioTrack {
        val samples=wave(key)
        val track=AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(24000)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size*2).build()
        try {
            check(track.write(samples,0,samples.size)==samples.size)
            return track
        } catch(e:Exception) { track.release(); throw e }
    }
    fun prepare() { for(code in listOf(1000,730,450,TICK,END,READY,LOST,0,-1,-2,-3)) bank.getOrPut(code) { build(code) } }
    @Suppress("DEPRECATION")
    fun play(code:Int,angle:Int,level:Float=1f) {
        stop()
        val key=if(code==0) -profile.bucket(angle) else code
        val player=bank.getOrPut(key) { build(key) }
        val (left,right)=profile.gains(angle)
        check(player.reloadStaticData()==AudioTrack.SUCCESS)
        check(player.setStereoVolume(left*level,right*level)==AudioTrack.SUCCESS)
        player.play()
        playing=player
    }
    fun stop() {
        playing?.let { runCatching { it.stop() } }
        playing=null
    }
    companion object {
        const val TICK=1200
        /** Keys, not frequencies. */
        const val END=9000
        const val READY=9001
        const val LOST=9002
        const val END_MS=650L
        /** Notes of 0.2 s. Zero is a pause. */
        private val NOTES=mapOf(END to intArrayOf(880,587,392),READY to intArrayOf(392,587,880),LOST to intArrayOf(330,0,330))
    }
    override fun close() { stop(); bank.values.forEach { it.release() }; bank.clear() }
}
