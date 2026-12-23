package com.gormeasistani.transit

import com.gormeasistani.core.model.GeoPoint
import kotlin.math.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

data class TransitRoute(
    val line: LineId,
    val direction: LineDirection,
    val stops: List<Stop>,
    val shape: List<GeoPoint>,
    val sourceUrl: String,
    val retrievedOn: String,
) {
    init {
        require(stops.size >= 2 && shape.size >= 2)
        require(stops.all { it.location.isValid() } && shape.all { it.isValid() })
    }
}

/** Android Location tipleri modül sözleşmesine taşınmaz. Zamanlar aynı monoton saatten. */
data class TransitFix(val point: GeoPoint, val accuracyMeters: Double, val elapsedNanos: Long)

/** İlk deney eşikleri; saha doğruluğu ölçülmeden güvenli kullanım iddiası taşımaz. */
data class StopTrackingConfig(
    val stopRadiusMeters: Double = 50.0,
    val maxAccuracyMeters: Double = 25.0,
    val routeCorridorMeters: Double = 100.0,
    val maxFixAge: Duration = 10.seconds,
    val confirmationTime: Duration = 2.seconds,
    val maxSpeedMetersPerSecond: Double = 45.0,
) {
    init {
        require(listOf(stopRadiusMeters, maxAccuracyMeters, routeCorridorMeters,
            maxSpeedMetersPerSecond).all { it.isFinite() && it > 0 })
        require(maxFixAge.isPositive() && confirmationTime.isPositive())
        require(confirmationTime <= maxFixAge)
    }
}

enum class TrackingPhase { WAITING_FOR_BOARDING, TRACKING, PREPARE_TO_ALIGHT, AT_TARGET, PAUSED }
enum class TrackingProblem { NO_LOCATION, STALE_LOCATION, INVALID_LOCATION, LOW_ACCURACY,
    OUT_OF_ORDER, IMPLAUSIBLE_JUMP, OFF_ROUTE, AMBIGUOUS_STOP, MISSED_STOP }

data class StopTrackingState(
    val phase: TrackingPhase,
    val lastConfirmedIndex: Int?,
    val targetIndex: Int,
    val problem: TrackingProblem? = null,
) {
    val remainingStops: Int? get() = if (phase == TrackingPhase.PAUSED) null
        else lastConfirmedIndex?.let { targetIndex - it }
}

/**
 * Yalnız sıralı durak doğrulaması. En yakın durağa atlamaz, tek örnekle ilerlemez.
 * Durak atlanırsa yeniden başlatma gerekir; canlı araç verisinden konum uydurulmaz.
 * Tek iş parçacığında kullanılır. Konum gelmese de state(now) düzenli çağrılmalıdır.
 */
class StopTracker(
    private val route: TransitRoute,
    private val boardingIndex: Int,
    private val targetIndex: Int,
    private val config: StopTrackingConfig = StopTrackingConfig(),
) {
    init { require(boardingIndex in route.stops.indices && targetIndex in route.stops.indices && targetIndex > boardingIndex) }
    private var confirmed: Int? = null
    private var candidateSince: Long? = null
    private var lastSeenTimestamp: Long? = null
    private var lastReliable: TransitFix? = null
    private var problem: TrackingProblem? = TrackingProblem.NO_LOCATION
    // Konum sıçraması veya kaçırılmış durak otomatik olarak yeni başlangıç yapılmaz.
    private var restartRequired: TrackingProblem? = null

    fun update(fix: TransitFix, nowNanos: Long): StopTrackingState {
        fun reject(reason: TrackingProblem): StopTrackingState {
            candidateSince = null
            problem = reason
            return state(nowNanos)
        }
        restartRequired?.let { return reject(it) }
        if (!fix.point.isValid() || !fix.accuracyMeters.isFinite() || fix.accuracyMeters < 0 ||
            fix.elapsedNanos < 0 || fix.elapsedNanos > nowNanos) return reject(TrackingProblem.INVALID_LOCATION)
        if (lastSeenTimestamp?.let { fix.elapsedNanos <= it } == true) return reject(TrackingProblem.OUT_OF_ORDER)
        lastSeenTimestamp = fix.elapsedNanos
        if (nowNanos - fix.elapsedNanos > config.maxFixAge.inWholeNanoseconds) return reject(TrackingProblem.STALE_LOCATION)
        if (fix.accuracyMeters > config.maxAccuracyMeters) return reject(TrackingProblem.LOW_ACCURACY)
        val previous = lastReliable
        if (previous != null) {
            if (fix.elapsedNanos - previous.elapsedNanos > config.maxFixAge.inWholeNanoseconds) candidateSince = null
            val seconds = (fix.elapsedNanos - previous.elapsedNanos) / 1e9
            val displacement = distanceMeters(previous.point, fix.point) - previous.accuracyMeters - fix.accuracyMeters
            if (displacement > config.maxSpeedMetersPerSecond * seconds) {
                restartRequired = TrackingProblem.IMPLAUSIBLE_JUMP
                return reject(TrackingProblem.IMPLAUSIBLE_JUMP)
            }
        }
        val routeDistance = route.shape.zipWithNext().minOf { (a, b) -> segmentDistanceMeters(fix.point, a, b) }
        if (routeDistance + fix.accuracyMeters > config.routeCorridorMeters) return reject(TrackingProblem.OFF_ROUTE)
        lastReliable = fix
        problem = null
        if (confirmed == targetIndex) return state(nowNanos)
        val expected = confirmed?.plus(1) ?: boardingIndex
        val distances = route.stops.map { distanceMeters(fix.point, it.location) }
        val insideExpected = distances[expected] + fix.accuracyMeters <= config.stopRadiusMeters
        if (insideExpected) {
            // Aynı/çok yakın koordinattaki başka durak konumla ayırt edilemiyorsa ilerleme yok.
            val ambiguous = distances.indices.any { it != expected &&
                distances[it] <= config.stopRadiusMeters + fix.accuracyMeters }
            if (ambiguous) return reject(TrackingProblem.AMBIGUOUS_STOP)
            val since = candidateSince
            if (since == null) candidateSince = fix.elapsedNanos
            else if (fix.elapsedNanos - since >= config.confirmationTime.inWholeNanoseconds) {
                confirmed = expected
                candidateSince = null
            }
        } else {
            candidateSince = null
            if (distances.indices.any { it > expected && distances[it] + fix.accuracyMeters <= config.stopRadiusMeters }) {
                restartRequired = TrackingProblem.MISSED_STOP
                return reject(TrackingProblem.MISSED_STOP)
            }
        }
        return state(nowNanos)
    }

    fun unavailable(): StopTrackingState {
        candidateSince = null
        problem = TrackingProblem.NO_LOCATION
        return StopTrackingState(TrackingPhase.PAUSED, confirmed, targetIndex, problem)
    }

    fun state(nowNanos: Long): StopTrackingState {
        val reliable = lastReliable
        if (restartRequired != null) {
            problem = restartRequired
        } else if (reliable != null && nowNanos - reliable.elapsedNanos > config.maxFixAge.inWholeNanoseconds) {
            candidateSince = null
            problem = TrackingProblem.STALE_LOCATION
        }
        val phase = when {
            problem != null -> TrackingPhase.PAUSED
            confirmed == null -> TrackingPhase.WAITING_FOR_BOARDING
            confirmed == targetIndex -> TrackingPhase.AT_TARGET
            confirmed == targetIndex - 1 -> TrackingPhase.PREPARE_TO_ALIGHT
            else -> TrackingPhase.TRACKING
        }
        return StopTrackingState(phase, confirmed, targetIndex, problem)
    }
}

private fun GeoPoint.isValid() = latitude.isFinite() && longitude.isFinite() &&
    latitude in -90.0..90.0 && longitude in -180.0..180.0

internal fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
    val lat = Math.toRadians(b.latitude - a.latitude)
    val lon = Math.toRadians(b.longitude - a.longitude)
    val h = sin(lat / 2).pow(2) + cos(Math.toRadians(a.latitude)) *
        cos(Math.toRadians(b.latitude)) * sin(lon / 2).pow(2)
    return 6_371_000 * 2 * asin(sqrt(h.coerceIn(0.0, 1.0)))
}

private fun segmentDistanceMeters(p: GeoPoint, a: GeoPoint, b: GeoPoint): Double {
    val scale = cos(Math.toRadians(p.latitude))
    fun x(point: GeoPoint) = Math.toRadians(point.longitude - p.longitude) * scale * 6_371_000
    fun y(point: GeoPoint) = Math.toRadians(point.latitude - p.latitude) * 6_371_000
    val ax = x(a); val ay = y(a); val dx = x(b) - ax; val dy = y(b) - ay
    val length = dx * dx + dy * dy
    val t = if (length == 0.0) 0.0 else (-(ax * dx + ay * dy) / length).coerceIn(0.0, 1.0)
    return hypot(ax + t * dx, ay + t * dy)
}
