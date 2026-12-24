package dev.adim.core

import java.util.Locale
import kotlin.math.ceil

/** One and only one outcome per sampled pixel, before any ground or navigation filter. */
data class PixelStats(val samples:Int,val missing:Int,val confidence:Int,val range:Int,val isolated:Int,val kept:Int) {
    init { require(samples==missing+confidence+range+isolated+kept) }
}

enum class DepthEvent {
    NO_TRACK, WAITING, DUPLICATE, OLD, FUTURE, PAIR, RAW, FULL_WAITING, FULL_OLD, FULL, LATE
}

fun coverageText(fraction:Float):String = when {
    fraction<=0f -> "%0"
    fraction<.001f -> "<%0,1"
    else -> String.format(Locale.forLanguageTag("tr"),"%%%.1f",fraction*100)
}

data class DepthSnapshot(
    val counts:List<Int>, val pixels:PixelStats, val center:Float?,val fullCenter:Float?,
    val rawAgeMs:Long?,val fullAgeMs:Long?,val tracking:String,val compared:Boolean,
    val usableFrames:Int, val lastPoints:Int, val lastEvent:DepthEvent?,
    val pairs:Int,val pairedRaw:Double?,val pairedFull:Double?
) {
    fun count(e:DepthEvent)=counts[e.ordinal]
    val recent get()=rawAgeMs!=null && rawAgeMs<=450 && tracking=="TRACKING"
    val message get()=when {
        tracking=="INSUFFICIENT_LIGHT" -> "Işık yetersiz. Daha aydınlık bir alan seç."
        tracking=="EXCESSIVE_MOTION" -> "Telefonu daha yavaş hareket ettir."
        tracking=="INSUFFICIENT_FEATURES" -> "Takip için desenli bir yüzeye doğru bak."
        tracking!="TRACKING" -> "Kamera konumu izlenemiyor. Telefonu yavaşça yana kaydır."
        !recent -> when(lastEvent) {
            DepthEvent.PAIR -> "Derinlik ve güven görüntüleri eşleşmedi."
            DepthEvent.OLD, DepthEvent.FUTURE, DepthEvent.LATE -> "Derinlik zamanlaması geçersiz."
            DepthEvent.DUPLICATE -> "Yeni derinlik karesi bekleniyor."
            else -> "Ham derinlik yok. Telefonu desenli zemine doğru hafifçe eğ ve yana kaydır."
        }
        lastEvent==DepthEvent.LATE -> "Derinlik geç ulaştı. Güncel ölçüm bekleniyor."
        lastPoints==0 -> "Kare geldi. Güven ve tutarlılık filtrelerinden geçen nokta yok."
        (center ?: 0f)<.045f -> "Merkezde yeterli derinlik yok."
        else -> "Ham derinlik alınıyor."
    }
    fun csv(t:Long)=listOf(t,tracking,*counts.toTypedArray(),pixels.samples,pixels.missing,pixels.confidence,
        pixels.range,pixels.isolated,pixels.kept,center,fullCenter,rawAgeMs,fullAgeMs,usableFrames,compared,pairs,pairedRaw,pairedFull)
        .joinToString(","){it?.toString() ?: ""}
}

/** Cumulative counts survive pauses in tracking. Last-frame data expires on tracking loss. */
class DepthMeter(private val compare:Boolean) {
    private val counts=IntArray(DepthEvent.entries.size)
    private var tracking="STARTING"
    private var rawAt:Long?=null
    private var fullAt:Long?=null
    private var center:Float?=null
    private var full:Float?=null
    private var pairs=0
    private var sumRaw=0.0
    private var sumFull=0.0
    private var rawStamp:Long?=null
    private var rawInRange=0f
    private var usable=0
    private var points=0
    private var event:DepthEvent?=null
    private var stats=PixelStats(0,0,0,0,0,0)
    @Synchronized fun track(value:String) {
        tracking=value
        if(value!="TRACKING") {rawAt=null; fullAt=null; center=null; full=null; rawStamp=null; points=0; event=null}
    }
    @Synchronized fun record(kind:DepthEvent) {
        counts[kind.ordinal]++
        if(kind!=DepthEvent.FULL_WAITING && kind!=DepthEvent.FULL_OLD && kind!=DepthEvent.FULL) event=kind
    }
    @Synchronized fun raw(t:Long,p:PixelStats,coverage:Float) {
        record(DepthEvent.RAW)
        rawAt=t; center=coverage; points=p.kept
        if(p.kept>0) usable++
        stats=PixelStats(stats.samples+p.samples,stats.missing+p.missing,stats.confidence+p.confidence,
            stats.range+p.range,stats.isolated+p.isolated,stats.kept+p.kept)
    }
    @Synchronized fun rangeSample(stamp:Long,coverage:Float) {
        rawStamp=stamp
        rawInRange=coverage
    }
    @Synchronized fun smooth(t:Long,coverage:Float,stamp:Long=t) {
        if(compare && rawStamp==stamp && rawAt==t) {
            pairs++
            sumRaw+=rawInRange
            sumFull+=coverage
            rawStamp=null
        }
        record(DepthEvent.FULL)
        fullAt=t; full=coverage
    }
    @Synchronized fun snapshot(t:Long)=DepthSnapshot(counts.toList(),stats,center,full,
        rawAt?.let { (t-it).coerceAtLeast(0)/1000000 },fullAt?.let { (t-it).coerceAtLeast(0)/1000000 },
        tracking,compare,usable,points,event,
        pairs,if(pairs>0) sumRaw/pairs else null,if(pairs>0) sumFull/pairs else null)
    companion object {
        val header="time_ns,tracking,"+DepthEvent.entries.joinToString(","){it.name.lowercase()}+
            ",samples,missing,confidence,range,isolated,kept,raw_center,full_center,raw_age_ms,full_age_ms,nonempty,compare,pairs,paired_raw,paired_full"
    }
}

/** Contents of a raw depth image. Confidence is null when its image was unavailable. */
data class PixelProbe(val samples:Int,val nonzero:Int,val inRange:Int,val trusted:Int?,
                      val confidenceMean:Double?,val confidenceMeanNonzero:Double?)

/** Measurement only. A rejected frame stays rejected and never reaches the point cloud. */
data class RejectedDepth(
    val reason:DepthEvent,val frameNs:Long,val depthNs:Long,val confidenceNs:Long?,
    val width:Int,val height:Int,val confidenceWidth:Int?,val confidenceHeight:Int?,val pixels:PixelProbe
) {
    val delayMs get()=(frameNs-depthNs)/1e6
    val confidenceOffsetMs get()=confidenceNs?.let { (it-depthNs)/1e6 }
    fun csv(t:Long)=listOf(t,reason,frameNs,depthNs,confidenceNs,delayMs,confidenceOffsetMs,
        width,height,confidenceWidth,confidenceHeight,pixels.samples,pixels.nonzero,pixels.inRange,pixels.trusted,
        pixels.confidenceMean,pixels.confidenceMeanNonzero).joinToString(","){it?.toString() ?: ""}
    companion object {
        const val HEADER="time_ns,reason,frame_ns,depth_ns,confidence_ns,delay_ms,confidence_offset_ms,"+
            "width,height,confidence_width,confidence_height,samples,nonzero,in_range,trusted,"+
            "confidence_mean,confidence_mean_nonzero"
    }
}

enum class DepthPairing { EXACT, FRAME }

/**
 * ARCore reprojects the last raw depth to the current camera pose and keeps the older timestamp.
 * On SM-X210 the confidence image carries the current frame time instead. FRAME accepts that case
 * and is for the AR depth test only. Live guidance still requires EXACT.
 */
fun depthPairing(frame:Long,depth:Long,confidence:Long,sameSize:Boolean,depthTest:Boolean):DepthPairing? = when {
    !sameSize -> null
    depth==confidence -> DepthPairing.EXACT
    depthTest && kotlin.math.abs(frame-confidence)<=10_000_000L -> DepthPairing.FRAME
    else -> null
}

/** Optical-axis depth inside the central fifth of the image, for comparison with a tape measure. */
data class CentreDepth(val samples:Int,val used:Int,val medianMm:Int?,val p10Mm:Int?,val p90Mm:Int?) {
    fun csv(t:Long,source:String,pairing:DepthPairing?,frameNs:Long,depthNs:Long,orphans:Int?=null)=
        listOf(t,source,pairing,frameNs,depthNs,(frameNs-depthNs)/1e6,samples,used,medianMm,p10Mm,p90Mm,orphans)
            .joinToString(","){it?.toString() ?: ""}
    companion object {
        const val HEADER="time_ns,source,pairing,frame_ns,depth_ns,delay_ms,samples,used,median_mm,p10_mm,p90_mm,orphans"
    }
}

/** Same timestamp is never new evidence. All values use the ARCore frame timebase. */
fun depthReject(frame:Long,stamp:Long,last:Long):DepthEvent? = when {
    stamp<=0L -> DepthEvent.WAITING
    stamp<=last -> DepthEvent.DUPLICATE
    frame-stamp>250_000_000L -> DepthEvent.OLD
    stamp-frame>25_000_000L -> DepthEvent.FUTURE
    else -> null
}

data class SessionScore(val hz:Double?,val p95:Int?,val samples:Int,val late:Int,val summary:String)

/** Fixed memory histogram. P95 is rounded up to milliseconds and capped at 5 seconds. */
class SessionMeter {
    private val bins=IntArray(5001)
    private var samples=0
    private var measured=0
    private var late=0
    private var first=0L
    private var last=0L
    @Synchronized fun add(t:Long,age:Double?) {
        if(samples==0) first=t
        last=t
        samples++
        if(age!=null && age>=0 && age.isFinite()) {
            bins[ceil(age).toInt().coerceAtMost(bins.lastIndex)]++
            measured++
            if(age>300) late++
        }
    }
    @Synchronized fun score():SessionScore {
        val hz=if(last-first>=5_000_000_000L) (samples-1)*1e9/(last-first) else null
        var n=0
        val p95=if(measured==0) null else bins.indices.first { n+=bins[it]; n>=ceil(measured*.95).toInt() }
        val msg=when {
            hz==null || samples<10 -> "Kısa test. En az 10 saniye daha ölç."
            hz<5 -> "Model yavaş. Daha hızlı model veya işlem seçeneği dene."
            measured!=samples -> "Kamera saati doğrulanamadı. Gecikme hedefi belirsiz."
            p95!!>300 -> "Tahmin gecikiyor. Yüzey verisi her karede kullanılamaz."
            else -> "Kısa süreli hız hedefi karşılandı. Doğruluk ölçülmedi."
        }
        return SessionScore(hz,p95,samples,late,msg)
    }
}
