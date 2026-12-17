package tr.cevre

import android.content.Context

internal const val RATE_PREFS = "journey_limits"

internal fun Context.modelRpm(model: Model) =
    getSharedPreferences(RATE_PREFS, Context.MODE_PRIVATE)
    .getInt(model.id, 0).takeIf { it > 0 }

internal fun Context.saveModelRpm(model: Model, rpm: Int?) {
    getSharedPreferences(RATE_PREFS, Context.MODE_PRIVATE).edit().apply {
        if (rpm == null) remove(model.id) else putInt(model.id, rpm)
    }.apply()
    modelPacing.getValue(model).configure(rpm)
}

internal fun rpmGap(rpm: Int): Long {
    require(rpm > 0)
    return (60_000L + rpm - 1) / rpm + 100L
}

internal fun intervalText(ms: Long): String =
    String.format(java.util.Locale.forLanguageTag("tr"), "%.1f sn", ms / 1000.0)

internal fun rpmText(rpm: Int) = "$rpm istek/dk · en az ${intervalText(rpmGap(rpm))} arayla"

/** In-memory pacing per model. Leaving a video or pausing a trip must not reset Google's cooldown. */
internal class JourneyPacing {
    private var until = 0L
    private var temporaryGap = 0L
    private var rpm: Int? = null
    private var lastSubmission: Long? = null
    var explanation = ""
        private set

    fun configure(limit: Int?) {
        if (rpm != limit) temporaryGap = 0L
        rpm = limit
    }

    fun remaining(now: Long) = (until - now).coerceAtLeast(0)

    fun interval(preference: Long, now: Long): Long {
        if (now > until && now - (lastSubmission ?: 0) >= 600_000L) temporaryGap = 0
        return maxOf(preference, temporaryGap, rpm?.let(::rpmGap) ?: 0)
    }

    fun sent(now: Long) { lastSubmission = now }

    fun nextDelay(now: Long, lastSend: Long?, preference: Long): Long {
        val personal = lastSend?.let { it + preference - now } ?: 0L
        val shared = lastSubmission?.let { it + interval(0, now) - now } ?: 0L
        return maxOf(remaining(now), personal, shared)
    }

    // Null denotes a terminal quota. Do not poll a known daily or unavailable allocation.
    fun limited(quota: QuotaInfo, now: Long, attempt: Int, previousGap: Long): Long? {
        explanation = "Google · ${quota.kind.label}" +
            (quota.limitPerMinute?.let { " · $it istek/dk" } ?: "")
        if (quota.kind == QuotaKind.DAILY || quota.kind == QuotaKind.ZERO) return null
        val hinted = quota.waitMs
        if (hinted != null && hinted > 600_000L) return null
        val retry = if (hinted != null) maxOf(1500L, hinted + 500L)
            else 60_000L * attempt.coerceIn(1, 5)
        // Pace by actual request limits where known. For ambiguous/token limits,
        // reduce pressure progressively without assuming a particular free-tier RPM.
        val known = quota.limitPerMinute?.takeIf { it > 0 }
        if (known != null) {
            configure(known)
            temporaryGap = 0L
        } else {
            temporaryGap = maxOf(temporaryGap, previousGap).coerceIn(3000L, 20_000L) * 3 / 2
        }
        until = now + maxOf(retry, nextDelay(now, null, 0))
        return remaining(now)
    }
}

internal val modelPacing = Model.entries.associateWith { JourneyPacing() }

internal fun quotaNotice(kind: QuotaKind, terminal: Boolean): String = when (kind) {
    QuotaKind.ZERO -> "Bu modelin proje kotası sıfır. Başka model seçin veya AI Studio’yu kontrol edin."
    QuotaKind.DAILY -> "Google günlük kotası doldu. Başka model seçebilir veya kotanın yenilenmesini bekleyebilirsiniz."
    else -> if (terminal) "Google kota beklemesi uzun. AI Studio’da proje sınırlarını kontrol edin."
        else "Google kota sınırı. Çevre yorumu bekliyor, otomatik olarak tekrar denenecek."
}

internal fun resultLabel(request: Int, decision: String, scene: Scene, speech: String? = null): String {
    val label = speech ?: when (decision) {
        "SCENE_CHANGED" -> "Kadraj değişti, seslendirilmedi"
        "LENS_CHANGED" -> "Kamera açısı değişti, seslendirilmedi"
        "AXIS_CHANGED" -> "Tahmini yürüyüş doğrultusu değişti, seslendirilmedi"
        "EXPIRED", "INTERRUPTED", "CAMERA_STALE" -> "Güncelliğini yitirdi, seslendirilmedi"
        "REPEAT" -> "Tekrarlanan bulgu"
        "NO_PRIORITY" -> "Yeni uyarı yok"
        "POOR_VIEW" -> "Görüntü net değil"
        else -> "Ses sırasına alındı"
    }
    val text = if (scene.clear) scene.text else ""
    return "Son model yanıtı #$request · $label\n$text".trimEnd()
}
