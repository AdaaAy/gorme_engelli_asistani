package com.gormeasistani.core.metrics

/**
 * Her olayı `benchmark/templates/latency_event.schema.json` şemasına uygun tek satır JSON
 * olarak yazar. Zorunlu alanlar (run_id, frame_ts_ns, stage, t_ns) yazılır; isteğe bağlı
 * alanlar (guidance, model adları) ileride eklenebilir.
 *
 * Satırın nereye yazılacağı (dosya, logcat) çağıranın işidir: [writeLine] dışarıdan verilir.
 * [writeLine] çağıran taraf tarafından thread-safe olmalıdır.
 */
class JsonlLatencyRecorder(
    runId: String,
    private val writeLine: (String) -> Unit,
) : LatencyRecorder {

    private val escapedRunId = escape(runId)

    override fun record(frameTimestampNs: Long, stage: PipelineStage, timeNs: Long) {
        writeLine(
            """{"run_id":"$escapedRunId","frame_ts_ns":$frameTimestampNs,"stage":"${stage.name}","t_ns":$timeNs}""",
        )
    }

    override fun recordEvent(frameTimestampNs: Long?, stage: PipelineStage, timeNs: Long,
                             details: Map<String, String>) {
        val context = details.toSortedMap().entries.joinToString("") { (key, value) ->
            ",\"${escape(key)}\":\"${escape(value)}\""
        }
        writeLine("""{"schema_version":2,"run_id":"$escapedRunId","frame_ts_ns":$frameTimestampNs,"stage":"${stage.name}","t_ns":$timeNs$context}""")
    }

    private fun escape(text: String): String = buildString {
        for (c in text) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
            }
        }
    }
}
