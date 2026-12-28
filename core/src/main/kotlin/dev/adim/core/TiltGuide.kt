package dev.adim.core

/**
 * Asks to raise a tablet that looks too far down. With a 66 degree view and the camera at 1.3 m,
 * a 70 cm table is inside the picture up to 2 m at 50 degrees, but only up to 1.2 m at 60 degrees.
 * It is a hint about holding the tablet and says nothing about the path.
 */
class TiltGuide {
    private var since:Long?=null
    private var spokenAt:Long?=null
    private var sampledAt=0L
    var low=false
        private set

    /** Degrees below the horizon. */
    @Synchronized fun sample(t:Long,tilt:Float) {
        sampledAt=t
        if(tilt>(if(low) RELEASE else LIMIT)) {
            val from=since ?: t.also { since=it }
            if(t-from>=HOLD) low=true
        } else { since=null; low=false }
    }
    /** The caller confirms with [spoken], so a sentence that could not start is offered again. */
    @Synchronized fun due(t:Long,near:NearState):Boolean =
        low && near!=NearState.NEAR && t-sampledAt<=FRESH && spokenAt.let { it==null || t-it>=REPEAT }
    @Synchronized fun spoken(t:Long) { spokenAt=t }

    companion object {
        const val MESSAGE="Telefonu biraz kaldır"
        const val LIMIT=50f
        const val RELEASE=45f
        private const val HOLD=1_000_000_000L
        private const val FRESH=500_000_000L
        private const val REPEAT=8_000_000_000L
    }
}
