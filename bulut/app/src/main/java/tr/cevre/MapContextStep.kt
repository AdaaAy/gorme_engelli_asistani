package tr.cevre

internal const val MAPS_PACKAGE = "com.google.android.apps.maps"
private const val MAP_STEP_TTL_MS = 15_000L

internal fun isMapGuidance(ongoing: Boolean, category: String?): Boolean =
    ongoing && (category == "navigation" || category == "service" || category == "transport" || category == null)

// A notification can contain an address, location or other free text. Only these
// fixed labels may leave the parser. Conflicting instructions have no safe cue.
internal enum class MapStep(val label: String, pattern: String) {
    LEFT("sola dönüş", """sola (?:hafif |keskin )?dön(?:ün|ünüz|üş)?|turn (?:slightly |sharp )?left"""),
    RIGHT("sağa dönüş", """sağa (?:hafif |keskin )?dön(?:ün|ünüz|üş)?|turn (?:slightly |sharp )?right"""),
    STRAIGHT("düz devam", """düz (?:devam edin|ilerleyin|gidin)|(?:continue|go) straight"""),
    WALK("yürüyüş etabı", """(?:doğru |kadar )?yürüyün|walk (?:to|towards?)"""),
    BOARD("toplu taşımaya biniş", """(?:otobüse|tramvaya|metroya|trene|vapura) binin|board (?:the )?(?:bus|train|metro|tram)"""),
    ALIGHT("toplu taşımadan iniş", """(?:durağında|istasyonunda|otobüsten|tramvaydan|metrodan|trenden|vapurdan) inin|get off at|alight at""");

    private val instruction = Regex("""(?<![\p{L}\p{N}_])(?:$pattern)(?![\p{L}\p{N}_])""", RegexOption.IGNORE_CASE)

    companion object {
        fun parse(lines: List<CharSequence?>): MapStep? {
            var result: MapStep? = null
            for (line in lines) {
                if (line == null || line.isEmpty()) continue
                val text = line.take(512).toString().replace(spaces, " ")
                if (unavailable.containsMatchIn(text)) return null
                for (step in entries) {
                    if (step.instruction.containsMatchIn(text)) {
                        if (result != null && result != step) return null
                        result = step
                    }
                }
            }
            return result
        }

        private val spaces = Regex("""[\s\p{Z}]+""")
        private val unavailable = Regex(
            """\b(?:yasak|yasaktır|yapmayın|dönmeyin|yeniden hesaplanıyor|navigasyon duraklatıldı|""" +
                """rerouting|do not turn|don['’]t turn|navigation paused|no (?:left|right) turn)\b""",
            RegexOption.IGNORE_CASE
        )
    }
}

internal class MapStepWindow {
    private data class Signal(val source: Int, val posted: Long, val step: MapStep)
    private var signal: Signal? = null
    private var since = 0L

    // Use elapsed time after the callback, including the age on arrival.
    fun update(source: Int, now: Long, ageMs: Long, step: MapStep?) {
        if (ageMs !in 0..MAP_STEP_TTL_MS) return
        val posted = now - ageMs
        if (posted < since || posted < (signal?.posted ?: Long.MIN_VALUE)) return
        if (step == null) remove(source, posted) else signal = Signal(source, posted, step)
    }

    fun current(now: Long): MapStep? = signal?.takeIf { now - it.posted in 0..MAP_STEP_TTL_MS }?.step

    fun remove(source: Int, now: Long) {
        if (signal?.source == source) clear(now)
    }

    fun clear(now: Long) {
        since = now
        signal = null
    }
}
