package com.gormeasistani.audio.guidance

import com.gormeasistani.core.model.Direction
import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.core.safety.Risk
import com.gormeasistani.core.time.MonotonicClock
import kotlin.time.Duration

/**
 * Hat her karede `Guidance` üretir; kullanıcıya aynı uyarıyı saniyede onlarca kez söylemek
 * kullanılamaz. Kapı yalnızca şu durumlarda "söyle" der:
 *  - Uyarının içeriği değiştiyse (yön, seviye, neden), özellikle seviye yükseldiyse.
 *  - Aynı uyarı [repeatInterval] kadar süredir sürüyorsa (hatırlatma).
 *
 * `Clear` hiçbir zaman söylenmez. Asgari aralık varsa `Clear` bu aralığı sıfırlamaz.
 * Yeni kamera veya algılama kesintisi asgari aralığı beklemez.
 * Durumludur; tek thread'den çağrılmalıdır.
 */
class AnnouncementGate(
    private val clock: MonotonicClock,
    private val repeatInterval: Duration,
    private val minimumGap: Duration = Duration.ZERO,
    private val stopRepeatInterval: Duration = repeatInterval,
) {
    init {
        require(repeatInterval.isPositive()) { "repeatInterval pozitif olmalı: $repeatInterval" }
        require(stopRepeatInterval.isPositive()) { "stopRepeatInterval pozitif olmalı: $stopRepeatInterval" }
    }

    private sealed interface Key {
        data class Warn(val direction: Direction, val level: Risk) : Key
        data class Stop(val reason: Guidance.StopAndScan.Reason) : Key
    }

    private var lastKey: Key? = null
    private var lastAnnouncedNs: Long = 0
    private var interruptionAnnounced = false

    fun shouldAnnounce(guidance: Guidance): Boolean = suppressionReason(guidance) == null

    /** null kabul; diğer değerler kararlı kayıt kodlarıdır. Durumu yalnızca bir kez ilerletir. */
    fun suppressionReason(guidance: Guidance): String? {
        if (guidance is Guidance.Clear || guidance is Guidance.Warn) interruptionAnnounced = false
        val key = keyOf(guidance)
        if (key == null) {
            if (minimumGap == Duration.ZERO) lastKey = null
            return "CLEAR_SILENT"
        }
        val now = clock.nowNanos()
        val interrupted = guidance.isPerceptionInterrupted()
        val newInterruption = interrupted && !interruptionAnnounced
        // Aynı kesinti sürerken neden değişmesi ikinci bir acil anons oluşturmasın.
        if (key is Key.Stop && lastKey is Key.Stop && !newInterruption &&
            now - lastAnnouncedNs < stopRepeatInterval.inWholeNanoseconds
        ) return "STOP_REPEAT_INTERVAL"
        val changed = key != lastKey
        val newlyCritical = key is Key.Warn && key.level == Risk.CRITICAL &&
            (lastKey as? Key.Warn)?.level != Risk.CRITICAL
        if (lastKey != null && now - lastAnnouncedNs < minimumGap.inWholeNanoseconds &&
            !newlyCritical && !newInterruption
        ) return "MINIMUM_GAP"
        val interval = if (key is Key.Stop) stopRepeatInterval else repeatInterval
        val reminderDue = now - lastAnnouncedNs >= interval.inWholeNanoseconds
        if (!changed && !reminderDue && !newInterruption) return "REPEAT_INTERVAL"

        lastKey = key
        lastAnnouncedNs = now
        if (interrupted) interruptionAnnounced = true
        return null
    }

    private fun keyOf(guidance: Guidance): Key? = when (guidance) {
        is Guidance.Warn -> Key.Warn(guidance.direction, guidance.level)
        is Guidance.StopAndScan -> Key.Stop(guidance.reason)
        is Guidance.Clear -> null
    }
}

internal fun Guidance.isPerceptionInterrupted(): Boolean = this is Guidance.StopAndScan &&
    (reason == Guidance.StopAndScan.Reason.CAMERA_UNAVAILABLE ||
        reason == Guidance.StopAndScan.Reason.PIPELINE_STALLED)
