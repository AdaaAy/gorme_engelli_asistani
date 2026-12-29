package dev.adim.core

/** Her sapma için birbirinden farklı ve yeterince hassas konumlar gerekir.
 * Başarısız isteklerde 15, 30 ve ardından 60 saniye beklenir. */
class RouteRenewal {
    private val gate=DetourGate(12_000_000_000L)
    private var retryAt=0L
    private var failures=0

    fun due(state:RouteState,fix:Fix?,now:Long):Boolean =
        now>=retryAt && gate.shouldRefresh(state,fix,now)

    fun complete(now:Long,accepted:Boolean) {
        failures=if(accepted) 0 else (failures+1).coerceAtMost(3)
        retryAt=now+when(failures) {
            0 -> 10_000_000_000L
            1 -> 15_000_000_000L
            2 -> 30_000_000_000L
            else -> 60_000_000_000L
        }
    }
}

/** Aynı hedef ve sağlayıcı korunur. Yeni çizgi kullanıcı yürürken eskimiş olabilir.
 * Tam tarifi eksik bir tarifle değiştirme, eksik son bölümü uzatma. */
fun FootRoute.accepts(next:FootRoute,here:Geo):Boolean {
    val goal=refreshTarget ?: return false
    if(next.google!=google || next.refreshTarget!=goal ||
        here.distance(next.line.first())>25 || next.closest(here,0.0).second>13) return false
    val gap=goal.distance(next.line.last())
    return if(next.partial) partial && gap>25 && gap<=60 && gap<=goal.distance(line.last())+2
    else gap<=25
}
