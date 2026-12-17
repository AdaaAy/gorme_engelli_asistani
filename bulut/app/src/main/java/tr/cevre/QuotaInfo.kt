package tr.cevre

import java.math.RoundingMode
import kotlinx.serialization.json.*

enum class QuotaKind(val label: String) {
    MINUTE("Dakikalık sınıra ulaşıldı"),
    DAILY("Günlük kota doldu"),
    ZERO("Bu proje için ilgili kota sıfır"),
    UNKNOWN("Kota veya hız sınırı")
}

// No remote messages, project identifiers, links or quota dimensions escape the parser.
data class QuotaInfo(
    val kind: QuotaKind = QuotaKind.UNKNOWN,
    val waitMs: Long? = null,
    val limitPerMinute: Int? = null
)

private val seconds = Regex("""[0-9]{1,12}(?:\.[0-9]{1,9})?""")
private val retryHint = Regex("""(?i)please retry in ([0-9.]+)s\b""")
private val zeroHint = Regex("""(?i)quota exceeded for metric[^\r\n]*?\blimit:\s*0(?:,|\s|$)""")

private fun milliseconds(value: String?): Long? = value?.trim()?.takeIf { seconds.matches(it) }
    ?.toBigDecimal()?.movePointRight(3)?.setScale(0, RoundingMode.CEILING)?.toLong()

private fun JsonObject.value(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull

internal fun quotaInfo(detail: String, retryAfter: String?): QuotaInfo {
    val root = runCatching { Json.parseToJsonElement(detail) as? JsonObject }.getOrNull()
    val error = root?.get("error") as? JsonObject ?: root
    val message = error?.value("message") ?: if (root == null) detail else ""
    var waitMs = milliseconds(retryAfter)
    var zero = zeroHint.containsMatchIn(message)
    var daily = false
    var minute = false
    var rpm: Int? = null

    fun violation(id: String?, metric: String?, limit: String?) {
        val quantity = limit?.toIntOrNull()
        if (quantity == 0) zero = true
        val name = "$id $metric".lowercase().replace("_", "").replace(" ", "")
        if ("perday" in name) daily = true
        if ("perminute" in name) {
            minute = true
            // A tokens-per-minute ceiling cannot set the request cadence.
            if ("requests" in name && "token" !in name && quantity != null && quantity > 0)
                rpm = minOf(rpm ?: quantity, quantity)
        }
    }

    for (item in (error?.get("details") as? JsonArray).orEmpty()) {
        val entry = item as? JsonObject ?: continue
        when (entry.value("@type")?.substringAfterLast('/')) {
            "google.rpc.QuotaFailure" -> for (v in (entry["violations"] as? JsonArray).orEmpty()) {
                val obj = v as? JsonObject ?: continue
                violation(obj.value("quotaId"), obj.value("quotaMetric"), obj.value("quotaValue"))
            }
            "google.rpc.ErrorInfo" -> (entry["metadata"] as? JsonObject)?.let {
                violation(it.value("quota_limit"), it.value("quota_metric"), it.value("quota_limit_value"))
            }
            "google.rpc.RetryInfo" -> {
                val delay = entry.value("retryDelay")?.takeIf { it.endsWith('s') }?.dropLast(1)
                milliseconds(delay)?.let { waitMs = maxOf(waitMs ?: 0, it) }
            }
        }
    }
    if (waitMs == null) waitMs = milliseconds(retryHint.find(message)?.groupValues?.get(1))
    val kind = when {
        zero -> QuotaKind.ZERO
        daily -> QuotaKind.DAILY
        minute -> QuotaKind.MINUTE
        else -> QuotaKind.UNKNOWN
    }
    return QuotaInfo(kind, waitMs, rpm.takeIf { kind == QuotaKind.MINUTE })
}
