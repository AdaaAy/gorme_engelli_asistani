package tr.cevre

import kotlinx.serialization.json.*

enum class Outcome(val label:String) {
    OFFERED("Bildirim seçildi"), REPEAT("Aynı bulgu"), LATE("Yanıt geç"),
    CHANGED("Kadraj değişti"), UNKNOWN("Kadraj karşılaştırılamadı")
}
enum class AudioEnd(val label:String) {
    NONE("—"), PLAYING("Ses başladı"), DONE("Tamamlandı"), STOP("Kesildi"),
    REPLACED("Yeni sesle kesildi"), ERROR("Ses hatası"), EXPIRED("Başlamadan eskidi"),
    TIMEOUT("Ses zaman aşımı")
}
enum class Rating(val label:String) {
    USEFUL("Yararlıydı"), LATE("Geç kaldı"), WRONG("Yanlıştı"), POSITION("Konumu yanlıştı"),
    MISSED("Önemli bir bulgu eksikti"), CUT("Ses kesildi"), LONG("Fazla uzundu"), UNCLEAR("Anlaşılmadı")
}

data class Trial(val id:Int,val model:Model,val mode:Mode,val elapsed:Long,val outcome:Outcome,
    var phrase:String? = null,var start:Long? = null,var end:Long? = null,
    val timing:JsonObject?=null,var audio:AudioEnd = AudioEnd.NONE,var ratings:Set<Rating> = emptySet()) {
    fun label() = "#$id · ${model.title} · $elapsed ms\n${outcome.label} · ${audio.label}" +
        (phrase?.let { "\n$it" } ?: "") +
        if (ratings.isEmpty()) "" else "\n"+ratings.joinToString { it.label }
    // Keep scene content, key, questions and user identity out of the export.
    fun metrics() = buildJsonObject {
        put("frame",id)
        put("model",model.id)
        put("mode",mode.name)
        put("frame_to_reply_ms",elapsed)
        put("outcome",outcome.name)
        timing?.let { put("timeline",it) }
        put("tts",audio.name)
        start?.let { put("frame_to_tts_ms",it) }
        end?.let { put("frame_to_tts_end_ms",it) }
        putJsonArray("ratings") { ratings.forEach { add(it.name) } }
    }
}
class Trials {
    val items = ArrayDeque<Trial>()
    var local = ""
    val runs=ArrayDeque<ReplayRun>()
    fun add(trial:Trial) {
        items.addFirst(trial)
        if (items.size > 60) items.removeLast()
    }
    fun summary():String {
        val offered = items.count { it.outcome == Outcome.OFFERED }
        return "${items.size} geçerli yanıt · $offered bildirim seçildi\n" +
            "Ses başladı ${items.count { it.start != null }} · Bitti ${items.count { it.audio == AudioEnd.DONE }}\n" +
            "Geç ${items.count { it.outcome == Outcome.LATE }} · Kadraj değişti ${items.count { it.outcome == Outcome.CHANGED }} · Kontrol edilemedi ${items.count { it.outcome == Outcome.UNKNOWN }}\n" +
            "Değerlendirilen ${items.count { it.ratings.isNotEmpty() }} kare\n$local"
    }
    fun export() = buildJsonObject {
        put("version","0.5")
        putJsonArray("video_runs"){ runs.forEach { add(it.export()) } }
        put("local_trial",local)
        putJsonArray("frames") { items.forEach { add(it.metrics()) } }
    }.toString()
}
fun buildTimeline(frame:Frame,sent:Long,sentTick:Long,reply:Reply,setup:Long?) = buildJsonObject {
    put("frame_elapsed_ms",frame.time); put("frame_wall_ms",frame.wall)
    put("frame_source",if(frame.sensorClock) "sensor_realtime" else "application")
    frame.sensorNs?.let { put("sensor_ns",it) }
    put("request_start_elapsed_ms",sent)
    reply.firstResponse?.let { put("first_rx_ms_after_request",it-sentTick) }
    reply.wireDone?.let { put("response_end_ms_after_request",it-sentTick) }
    reply.validated?.let { put("validated_ms_after_request",it-sentTick) }
    setup?.let { put("setup_ms",it) }
    reply.usage?.let { put("reported_usage",it) }
    put("jpeg_bytes",frame.jpeg.size)
}
