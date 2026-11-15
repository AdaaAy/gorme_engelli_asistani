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
 * `Clear` hiçbir zaman söylenmez ve durumu sıfırlar: sonraki engel hemen duyurulur.
 * Durumludur; tek thread'den çağrılmalıdır.
 */
class AnnouncementGate(
    private val clock: MonotonicClock,
    private val repeatInterval: Duration,
) {
    init {
        require(repeatInterval.isPositive()) { "repeatInterval pozitif olmalı: $repeatInterval" }
    }

    private sealed interface Key {
        data class Warn(val direction: Direction, val level: Risk) : Key
        data class Stop(val reason: Guidance.StopAndScan.Reason) : Key
    }

    private var lastKey: Key? = null
    private var lastAnnouncedNs: Long = 0

    fun shouldAnnounce(guidance: Guidance): Boolean {
        val key = keyOf(guidance)
        if (key == null) {
            lastKey = null
            return false
        }
        val now = clock.nowNanos()
        val changed = key != lastKey
        val reminderDue = now - lastAnnouncedNs >= repeatInterval.inWholeNanoseconds
        if (!changed && !reminderDue) return false

        lastKey = key
        lastAnnouncedNs = now
        return true
    }

    private fun keyOf(guidance: Guidance): Key? = when (guidance) {
        is Guidance.Warn -> Key.Warn(guidance.direction, guidance.level)
        is Guidance.StopAndScan -> Key.Stop(guidance.reason)
        is Guidance.Clear -> null
    }
}
