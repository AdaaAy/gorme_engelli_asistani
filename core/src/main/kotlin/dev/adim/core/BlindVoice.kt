package dev.adim.core

enum class BlindCue { SENTENCE, TONE, NONE }

/**
 * How missing depth is told. The sentence comes first, then two low tones stand for it, because a sentence that
 * repeats every few seconds covers the street and tires. It never becomes silent: silence would sound like a clear path.
 */
class BlindVoice {
    private var last:String?=null
    private var spokenAt=0L
    private var soundAt=0L

    /** Call when [NearGuard] wants its BLIND state announced. A new reason is always said in words. */
    fun next(t:Long,text:String):BlindCue {
        val words=text!=last || t-spokenAt>=AGAIN
        if(!words && t-soundAt<GAP) return BlindCue.NONE
        soundAt=t
        if(!words) return BlindCue.TONE
        last=text; spokenAt=t
        return BlindCue.SENTENCE
    }
    companion object {
        /** Also counts when depth came back in between, because it often flickers. */
        const val AGAIN=30_000_000_000L
        const val GAP=2_500_000_000L
    }
}
