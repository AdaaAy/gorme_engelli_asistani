package com.gormeasistani.navigation

import com.gormeasistani.core.model.GeoPoint
import com.gormeasistani.core.model.Meters

/** Açık karar: Google Routes mı Mapbox mı? ESHOT veri erişimi netleşince seçilecek. */
interface RouteProvider {
    suspend fun walkingRoute(from: GeoPoint, to: Destination): RouteResult
}

sealed interface Destination {
    data class Point(val location: GeoPoint, val label: String) : Destination

    /** Sesli girilen serbest metin ("Konak meydanı"); sağlayıcı geocode eder. */
    data class Query(val text: String) : Destination
}

sealed interface RouteResult {
    data class Success(val route: Route) : RouteResult

    /** Ağ yok, kota, bulunamadı... Navigasyon hatası algılamayı ASLA durdurmaz. */
    data class Failure(val reason: Reason, val message: String) : RouteResult {
        enum class Reason { NO_NETWORK, NOT_FOUND, QUOTA, UNKNOWN }
    }
}

data class Route(
    val steps: List<RouteStep>,
    val totalDistance: Meters,
    val providerId: String,
)

data class RouteStep(
    val instruction: String,
    val start: GeoPoint,
    val end: GeoPoint,
    val distance: Meters,
)
