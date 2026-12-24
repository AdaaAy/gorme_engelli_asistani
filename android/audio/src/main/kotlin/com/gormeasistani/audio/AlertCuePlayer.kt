package com.gormeasistani.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

/** Önceden kaydedilmiş kısa uyarı sesleri. TTS'e göre çok daha düşük gecikme. */
enum class AlertCue { STOP, OBSTACLE_LEFT, OBSTACLE_AHEAD, OBSTACLE_RIGHT, STOP_AND_SCAN }

interface AlertCuePlayer {
    /** Ses yüklü değilse false döner; çağıran taraf TTS'e düşmeli. */
    fun play(cue: AlertCue): Boolean

    fun release()
}

/**
 * SoundPool sesleri belleğe önceden çözer, bu yüzden çalma neredeyse anlıktır.
 * Ses dosyaları (`res/raw` altındaki .ogg dosyaları) henüz eklenmedi; `app` modülü eşlemeyi (cue -> R.raw.x) verir.
 */
class SoundPoolCuePlayer(
    context: Context,
    rawResIds: Map<AlertCue, Int>,
) : AlertCuePlayer {

    // Yükleme geri çağrısından önce tanımlı olmalı (sıra önemli).
    @Volatile
    private var loaded = emptySet<Int>()

    private val soundPool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
        .apply {
            setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) loaded = loaded + sampleId
            }
        }

    private val soundIds: Map<AlertCue, Int> =
        rawResIds.mapValues { (_, resId) -> soundPool.load(context, resId, 1) }

    override fun play(cue: AlertCue): Boolean {
        val id = soundIds[cue] ?: return false
        if (id !in loaded) return false
        return soundPool.play(id, 1f, 1f, 1, 0, 1f) != 0
    }

    override fun release() {
        soundPool.release()
    }
}
