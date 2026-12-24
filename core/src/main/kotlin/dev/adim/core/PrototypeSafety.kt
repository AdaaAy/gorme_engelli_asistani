package dev.adim.core

/** Cihaz/mesafe doğrulaması bitene kadar engel konumu uyarılır; kaçınma yönü verilmez. */
object PrototypeSafety {
    const val depthValidated = false
    fun apply(scene:Scene):Scene = scene.copy(
        alert=scene.alert.copy(distance=null,ttc=null),
        passage=null, guide=Guide(reason=Hold.EXPERIMENT), outlook=null,
    )
}

/** Rota konuşması kritik uyarıyı kesemez. Aynı monoton saat ve ana ses işçisi kullanılır. */
class RouteSpeechGate {
    private var hazardAt:Long?=null
    fun hazardRequested(time:Long) { hazardAt=time }
    fun permits(time:Long,risk:Risk?,speaking:Boolean):Boolean =
        !speaking && (risk?.priority ?: 0)<2 &&
            (hazardAt?.let { time-it>=3_000_000_000L } ?: true)
}
