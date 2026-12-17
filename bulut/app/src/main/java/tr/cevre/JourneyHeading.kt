package tr.cevre

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.*
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import kotlin.math.*

internal data class TravelView(
    val axis: Float? = .5f, val courseKnown: Boolean = false, val riding: Boolean = false,
    val lensDegrees: Double? = null
)

internal data class TravelFix(
    val at: Long, val speed: Float, val speedError: Float?, val course: Float, val courseError: Float
)

internal fun reliableCourse(current: TravelFix, previous: TravelFix?): Boolean {
    if (current.courseError !in 0f..18f || current.speed < .3f) return false
    if (current.speed >= .65f) return true
    // At low speeds a single drifting location can resemble a change of heading.
    fun precise(fix: TravelFix) = fix.speed >= .3f && fix.courseError in 0f..12f &&
        fix.speedError != null && fix.speedError in 0f..(fix.speed * .5f)
    if (previous == null || current.at - previous.at !in 400L..3000L) return false
    return precise(current) && precise(previous) && abs((current.course - previous.course + 540) % 360 - 180) <= 15
}

/** No coordinates are retained on disk. Compare the rear lens axis with recent GNSS travel course. */
internal class JourneyHeading(context: Context) : SensorEventListener, LocationListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val gps = context.getSystemService(LocationManager::class.java)
    private val matrix = FloatArray(9)
    @Volatile private var lens: Pair<Double, Long>? = null
    private data class Position(val location: Location, val course: TravelFix?, val reliable: Boolean)
    @Volatile private var fix: Position? = null
    private var yawQuality = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM

    @SuppressLint("MissingPermission")
    fun start(allowed: Boolean) {
        if (!allowed) return
        sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        runCatching { gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper()) }
    }
    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(matrix, event.values)
        val east = -matrix[2].toDouble()
        val north = -matrix[5].toDouble()
        lens = if (yawQuality == SensorManager.SENSOR_STATUS_UNRELIABLE || hypot(east, north) < .5)
            null else Math.toDegrees(atan2(east, north)) to (event.timestamp / 1_000_000)
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) { yawQuality = accuracy }
    override fun onLocationChanged(location: Location) {
        val course = if (location.hasSpeed() && location.hasAccuracy() && location.accuracy <= 22 &&
            location.hasBearing() && location.hasBearingAccuracy()) {
            TravelFix(location.elapsedRealtimeNanos / 1_000_000, location.speed,
                location.speedAccuracyMetersPerSecond.takeIf { location.hasSpeedAccuracy() },
                location.bearing, location.bearingAccuracyDegrees)
        } else null
        fix = Position(location, course, course != null && reliableCourse(course, fix?.course))
    }
    override fun onProviderDisabled(provider: String) { fix = null }
    override fun onProviderEnabled(provider: String) {}
    @Deprecated("Android compatibility") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    fun view(now: Long, horizontalFov: Double): TravelView {
        val heading = lens?.takeIf { now - it.second in 0..2000 }?.first
        val unknown = TravelView(lensDegrees = heading)
        val position = fix ?: return unknown
        val loc = position.location
        if (now - loc.elapsedRealtimeNanos / 1_000_000 !in 0..4500 || !loc.hasSpeed() || loc.accuracy > 22) return unknown
        if (loc.speed > 4.5f && loc.hasSpeedAccuracy() && loc.speedAccuracyMetersPerSecond < 1.5f) return TravelView(riding = true)
        if (heading == null || !position.reliable) return unknown
        val declination = GeomagneticField(loc.latitude.toFloat(), loc.longitude.toFloat(), loc.altitude.toFloat(), loc.time).declination
        val delta = ((loc.bearing - heading - declination + 540) % 360) - 180
        val halfAngle = horizontalFov / 2
        if (abs(delta) > halfAngle * .85) return TravelView(null, true)
        val x = .5 + .5 * tan(Math.toRadians(delta)) / tan(Math.toRadians(halfAngle))
        return TravelView(x.toFloat(), true, lensDegrees = heading)
    }
    fun close() {
        sensors.unregisterListener(this)
        runCatching { gps.removeUpdates(this) }
    }
}
