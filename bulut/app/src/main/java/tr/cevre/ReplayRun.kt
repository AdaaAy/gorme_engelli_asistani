package tr.cevre

import kotlinx.serialization.json.*

data class VideoEvent(val at:Int,val until:Int,val label:String)
fun parseEvents(input:String,duration:Int):List<VideoEvent> {
    val events=input.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.map {
        val fields=it.split('|',limit=3)
        require(fields.size==3)
        val start=fields[0].trim().toInt()
        val end=fields[1].trim().toInt()
        val label=fields[2].trim()
        require(start in 0 until end && end<=duration && label.length in 1..48)
        VideoEvent(start,end,label)
    }.toList()
    require(events.size<=60 && events.distinct().size==events.size)
    return events.sortedBy { it.at }
}
class ReplayFrame(val video:Int,val at:Long,val bytes:Int) {
    var sent:Long?=null
    var done:Long?=null
    var timeline:JsonObject?=null
    var findings=listOf<Finding>()
    var changes=listOf<Change>()
    var text:String?=null
    var speech:Long?=null
    var speechEnd:Long?=null
    var audio:AudioEnd=AudioEnd.NONE
    var digest:String?=null
    var confirmed=emptySet<Int>()
    var judgement:String?=null
    var status="alındı"
    fun json()=buildJsonObject {
        digest?.let {put("jpeg_sha256_prefix",it)};judgement?.let {put("review",it)}
        putJsonArray("confirmed_event_indices"){confirmed.forEach {add(it)}}
        put("video_ms",video);put("capture_elapsed_ms",at);put("jpeg_bytes",bytes)
        sent?.let { put("request_elapsed_ms",it) }; done?.let { put("end_elapsed_ms",it) }
        timeline?.let { put("timing",it) }
        putJsonArray("findings"){ findings.forEach { f -> addJsonObject {
            put("label",f.name); f.spatial?.let { put("priority",it.priority.name);put("zone",it.zone);put("detail",it.detail);put("count",it.count);put("link",it.link) }
            put("uncertain",f.uncertain); f.box?.let { b -> putJsonArray("box"){listOf(b.top,b.left,b.bottom,b.right).forEach { add(it) }} }
        } } }
        putJsonArray("changes"){changes.forEach { add("${it.kind} · ${it.f.name}") }}
        text?.let { put("notification",it) }
        speech?.let { put("tts_start_elapsed_ms",it) };speechEnd?.let { put("tts_end_elapsed_ms",it) }
        put("audio",audio.name);put("status",status)
    }
}
class ReplayRun(val source:String,val model:Model?,val duration:Int,val events:List<VideoEvent>,
                val options:SpatialOptions,val quality:Quality,val interval:Int,val level:String) {
    var totalSourceFrames:Int?=null
    var origin=0L
    var reviewed=false
    var setup:Long?=null
    var status="hazırlanıyor"
    var skipped=0
    var errorCode:Int?=null
    var errorStage=""
    val frames= mutableListOf<ReplayFrame>()
    fun endMs()=if(origin==0L) 0 else frames.lastOrNull()?.done?.let { (it-origin).coerceAtLeast(0) } ?: 0
    private val samples get()=frames.mapNotNull { f -> f.done?.takeIf { f.timeline!=null }?.minus(f.at) }.sorted()
    private fun p(values:List<Long>,q:Double)=values.getOrNull((kotlin.math.ceil(values.size*q).toInt()-1).coerceAtLeast(0))
    fun summary()="$source · ${model?.title ?: "Yerel"} · $status\n${frames.size} örnek · ${samples.size} geçerli yanıt · P50 ${p(samples,.5) ?: "—"} ms · P95 ${p(samples,.95) ?: "—"} ms"
    fun export()=buildJsonObject {
        put("clip_ref",source);put("duration_ms",duration);put("model",model?.id ?: "offline")
        put("level",level);put("geometry",options.geometry);put("prior",options.prior);put("adaptive",options.adaptive)
        put("max_output_target_rest",options.output);put("edge",quality.edge);put("jpeg_quality",quality.jpeg)
        put("prompt_revision",Prompt.revision(Mode.AUTO));put("interval_target_ms",interval);put("play_start_elapsed_ms",origin);setup?.let {put("setup_ms",it)}
        put("review_complete",reviewed)
        if(reviewed && model!=null) {
            val coveredUntil=if(status=="tamamlandı") duration else frames.lastOrNull()?.video ?: 0
            put("review_coverage_end_ms",coveredUntil)
            put("reviewed_missed_events",events.indices.count { i -> events[i].until<=coveredUntil &&
                frames.none {i in it.confirmed && it.speech!=null} })
        }
        put("status",status);put("skipped_target_slots",skipped)
        if(errorStage.isNotBlank()) put("failure_stage",errorStage)
        errorCode?.let { put("error_code",it) }
        val latency=samples
        p(latency,.5)?.let { put("p50_ms",it) };p(latency,.95)?.let { put("p95_ms",it) }
        if(latency.isNotEmpty()) put("mean_ms",latency.average())
        val sends=frames.mapNotNull { it.sent }
        if(sends.size>=2 && sends.last()>sends.first()) put("actual_requests_per_s",(sends.size-1)*1000.0/(sends.last()-sends.first()))
        put("free_project_estimated_usd",0);put("pricing_assumption","user-confirmed free project")
        put("reviewed_false",frames.count {it.judgement=="yanlış"});put("reviewed_repeat",frames.count {it.judgement=="gereksiz tekrar"})
        totalSourceFrames?.let { count ->
            put("source_frame_count",count)
            if(status=="tamamlandı" && model!=null) put("source_frames_without_request_estimate",(count-sends.size).coerceAtLeast(0))
        }
        put("attempts",sends.size);put("valid",latency.size);put("stale",frames.count {it.status=="geç"})
        put("canceled",frames.count {it.status=="iptal"});put("errors",frames.count {it.status=="hata"})
        putJsonArray("events"){events.forEachIndexed { i,e -> addJsonObject {
            put("start_ms",e.at);put("end_ms",e.until);put("label",e.label)
            // Lexical matches are candidates for human review, not ground truth.
            val matched=frames.filter {i in it.confirmed && it.speech!=null && it.video in e.at until e.until}
            put("confirmed_count",matched.size)
            matched.firstOrNull()?.let { put("confirmed_event_to_speech_ms",it.video-e.at+it.speech!!-it.at) }
            val related=frames.filter { f -> f.video in e.at until e.until && f.text?.contains(e.label,true)==true && f.speech!=null }
            put("candidate_count",related.size)
            related.firstOrNull()?.let { put("candidate_event_to_speech_ms",it.speech!!-it.at+it.video-e.at) }
        } }}
        putJsonArray("frames"){frames.forEach { add(it.json()) }}
    }
}
