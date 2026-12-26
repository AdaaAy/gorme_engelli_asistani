package dev.adim.core

/** Monotonic nanoseconds only. Higher priority hazards can interrupt a preceding cue. */
class CuePolicy {
    private var last:Alert?=null
    private var whenSent=0L
    private var pending:Risk?=null
    private var since=0L
    @Synchronized fun accept(a:Alert,t:Long):Boolean {
        if (pending!=a.risk) { pending=a.risk; since=t }
        if (a.risk==Risk.OBSERVE) { last=null; return false }
        if (a.risk.priority==1 && t-since<800_000_000L) return false
        val old=last
        val elapsed=t-whenSent
        val wait=when {
            old==null || a.risk.priority>old.risk.priority -> 0L
            a.risk.priority==1 -> 15_000_000_000L
            a.risk!=old.risk || a.side!=old.side || a.band!=old.band -> 850_000_000L
            a.risk==Risk.URGENT -> 450_000_000L
            a.risk.priority>=3 && a.distance!=null -> (a.distance.coerceIn(.5f,2.5f)*650_000_000L).toLong()
            else -> 3_200_000_000L
        }
        if (elapsed<wait) return false
        whenSent=t; last=a
        return true
    }
}

data class Quality(val mean:Int,val contrast:Int,val detail:Int) {
    val dark get() = mean<22
    val issue get() = when {
        dark -> "Çok karanlık"
        mean>242 -> "Aşırı parlak"
        contrast<16 || detail<2 -> "Görüntü ayrıntısı düşük"
        else -> null
    }
}

/** Thermal adaptation is restricted to live semantic work. Never delay the depth lane. */
fun intervalNs(thermal:Int,inferenceMs:Double):Long {
    val base=when { thermal>=4 -> 900; thermal>=3 -> 400; thermal>=2 -> 220; thermal==1 -> 130; thermal<0 -> 130; else -> 80 }
    return maxOf(base,(inferenceMs*1.03).toInt().coerceAtMost(1000))*1_000_000L
}
