package com.gormeasistani.transit

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import com.gormeasistani.core.model.GeoPoint
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow

sealed interface TransitLocationEvent {
    data class Fix(val value: TransitFix) : TransitLocationEvent
    data object Unavailable : TransitLocationEvent
}

/** Yalnız ön planda toplanır; abonelik kapanınca GPS dinleyicisi kaldırılır. */
class PhoneTransitLocation(context: Context) {
    private val manager = context.applicationContext.getSystemService(LocationManager::class.java)

    @SuppressLint("MissingPermission") // Çağıran ekran izin ister; geri çekilme de aşağıda yakalanır.
    fun events() = callbackFlow<TransitLocationEvent> {
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (!location.hasAccuracy()) { trySend(TransitLocationEvent.Unavailable); return }
                trySend(TransitLocationEvent.Fix(TransitFix(
                    GeoPoint(location.latitude, location.longitude), location.accuracy.toDouble(), location.elapsedRealtimeNanos)))
            }
            override fun onProviderDisabled(provider: String) { trySend(TransitLocationEvent.Unavailable) }
        }
        try {
            if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) trySend(TransitLocationEvent.Unavailable)
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, listener, Looper.getMainLooper())
        } catch (_: SecurityException) { trySend(TransitLocationEvent.Unavailable) }
        catch (_: IllegalArgumentException) { trySend(TransitLocationEvent.Unavailable) }
        awaitClose { manager.removeUpdates(listener) }
    }
}
