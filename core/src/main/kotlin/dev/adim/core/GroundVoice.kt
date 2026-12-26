package dev.adim.core

/**
 * Surface sentences of the main guidance screen. They come after every depth warning.
 * Obstacle sentences are left out, because beeps and "Dur" already cover them and they name a side.
 */
class GroundVoice {
    private var last:Risk?=null
    private var spokenAt=0L

    @Synchronized fun next(t:Long,risk:Risk,near:NearState):String? =
        risk.text.takeIf { risk.priority==2 && near!=NearState.NEAR && (risk!=last || t-spokenAt>=REPEAT) }
    /** The caller confirms, so a sentence that could not start is offered again. */
    @Synchronized fun spoken(t:Long,risk:Risk) { last=risk; spokenAt=t }

    companion object { const val REPEAT=8_000_000_000L }
}
