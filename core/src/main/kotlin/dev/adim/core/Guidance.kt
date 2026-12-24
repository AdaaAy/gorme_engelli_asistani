package dev.adim.core

import kotlin.math.abs

enum class Hold(val label:String) {
    EXPERIMENT("Deneysel derinlik · Yön kapalı"),
    DATA("Görüntü veya derinlik yetersiz"), DANGER("Öncelikli tehlike"),
    SURFACE("Yüzey belirsiz veya basamak var"), MOTION("Kamera ile hareket yönü farklı"),
    ROUTE("Rota izlenemiyor"), BLOCKED("Geçiş doğrulanamadı"), CHECKING("Yön doğrulanıyor")
}

data class Guide(val angle:Int?=null,val reason:Hold?=Hold.DATA) {
    val side get()=angle?.let { if(it<0) Side.LEFT else if(it>0) Side.RIGHT else Side.CENTRE }
    val label get()=when(side) {
        Side.LEFT -> "Sol · ${abs(angle!!)}°"
        Side.RIGHT -> "Sağ · $angle°"
        Side.CENTRE -> "Düz · 0°"
        null -> reason?.label ?: "Yön yok"
    }
}

/** Require independent masks and recent, consecutive depth observations. No holdover after a veto. */
internal class Stability {
    var last:Int?=null
        private set
    private var firstMask:Long?=null
    private var since=0L
    private var stamp=0L
    private var votes=0
    fun clear() { last=null; firstMask=null; votes=0; stamp=0L }
    fun next(angle:Int?,time:Long,mask:Long?,veto:Hold?):Guide {
        if(angle==null || veto!=null || mask==null) {
            clear()
            return Guide(reason=veto ?: Hold.BLOCKED)
        }
        val old=last
        if(old==null || time-stamp !in 1..300_000_000L || abs(old-angle)>6 ||
            (old<0)!=(angle<0) || (old>0)!=(angle>0)) {
            votes=0
            firstMask=mask
            since=time
        }
        stamp=time
        last=angle
        votes++
        return if(votes>=3 && time-since>=160_000_000L && firstMask!=mask) Guide(angle,null)
            else Guide(reason=Hold.CHECKING)
    }
}

data class SoundProfile(val frequency:Int=660,val spread:Float=.85f,val intervalMs:Int=850,
                        val volume:Float=.55f,val calibrated:Boolean=false,val pitchRange:Float=.45f) {
    init {
        require(frequency in 350..1250 && spread in .4f..1f && intervalMs in 300..1600 &&
            volume in .1f.. .9f && pitchRange in .1f.. .7f)
    }
    fun bucket(angle:Int)=((abs(angle)+7)/15).coerceAtMost(6)
    fun pitch(bucket:Int)=(frequency*(1-pitchRange*bucket.coerceIn(0,6)/6f)).toInt().coerceAtLeast(220)
    fun gains(angle:Int):Pair<Float,Float> {
        val pan=if(angle==0) 0f else spread*(.72f+.28f*(abs(angle)/48f).coerceAtMost(1f))
        return Pair(volume*if(angle>0) 1-pan else 1f,volume*if(angle<0) 1-pan else 1f)
    }
}
