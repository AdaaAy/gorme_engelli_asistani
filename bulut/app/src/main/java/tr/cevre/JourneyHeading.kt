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

internal data class TravelView(val axis: Float? = .5f, val courseKnown: Boolean = false, val riding: Boolean = false)

/** No coordinates are retained on disk. Compare the rear lens axis with recent GNSS travel course. */
internal class JourneyHeading(context: Context) : SensorEventListener, LocationListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val gps = context.getSystemService(LocationManager::class.java)
    private val matrix = FloatArray(9)
    @Volatile private var lens: Pair<Double, Long>? = null
    @Volatile private var fix: Location? = null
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
    override fun onLocationChanged(location: Location) { fix = location }
    override fun onProviderDisabled(provider: String) { fix = null }
    override fun onProviderEnabled(provider: String) {}
    @Deprecated("Android compatibility") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    fun view(now: Long, horizontalFov: Double): TravelView {
        val loc = fix ?: return TravelView()
        if (now - loc.elapsedRealtimeNanos / 1_000_000 !in 0..4500 || !loc.hasSpeed() || loc.accuracy > 22) return TravelView()
        if (loc.speed > 4.5f && loc.hasSpeedAccuracy() && loc.speedAccuracyMetersPerSecond < 1.5f) return TravelView(riding = true)
        val (heading, at) = lens ?: return TravelView()
        if (now - at !in 0..2000 || loc.speed < .65f || !loc.hasBearing() ||
            !loc.hasBearingAccuracy() || loc.bearingAccuracyDegrees > 18f) return TravelView()
        val declination = GeomagneticField(loc.latitude.toFloat(), loc.longitude.toFloat(), loc.altitude.toFloat(), loc.time).declination
        val delta = ((loc.bearing - heading - declination + 540) % 360) - 180
        val halfAngle = horizontalFov / 2
        if (abs(delta) > halfAngle * .85) return TravelView(null, true)
        val x = .5 + .5 * tan(Math.toRadians(delta)) / tan(Math.toRadians(halfAngle))
        return TravelView(x.toFloat(), true)
    }
    fun close() {
        sensors.unregisterListener(this)
        runCatching { gps.removeUpdates(this) }
    }
}
