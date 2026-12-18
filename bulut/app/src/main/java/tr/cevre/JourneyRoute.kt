package tr.cevre

import android.content.Context
import android.location.Location
import android.os.Build
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import kotlin.math.*

internal data class RouteStep(val instruction: String, val points: List<LatLng>, val transit: Boolean)
internal data class JourneyRoute(val points: List<LatLng>, val steps: List<RouteStep>, val meters: Int, val seconds: Long)
internal data class RouteView(val route: JourneyRoute? = null, val position: LatLng? = null,
    val instruction: String = "", val status: Int = R.string.route_waiting, val finished: Boolean = false, val stepIndex: Int = -1)

internal fun decodePolyline(encoded: String): List<LatLng> {
    var index = 0
    var latitude = 0
    var longitude = 0
    fun delta(): Int {
        var result = 0
        var shift = 0
        while (true) {
            require(index < encoded.length && shift <= 30)
            val digit = encoded[index++].code - 63
            require(digit in 0..63)
            result = result or ((digit and 31) shl shift)
            if (digit < 32) break
            shift += 5
        }
        return if (result and 1 != 0) (result shr 1).inv() else result shr 1
    }
    return buildList {
        while (index < encoded.length) {
            latitude += delta()
            longitude += delta()
            add(LatLng(latitude / 100000.0, longitude / 100000.0))
        }
    }
}

internal fun routeFromJson(json: JSONObject, context: Context): JourneyRoute {
    val route = json.getJSONArray("routes").getJSONObject(0)
    fun points(value: JSONObject) = decodePolyline(value.getJSONObject("polyline").getString("encodedPolyline"))
    val steps = buildList {
        val legs = route.getJSONArray("legs")
        for (i in 0 until legs.length()) {
            val entries = legs.getJSONObject(i).getJSONArray("steps")
            for (j in 0 until entries.length()) {
                val step = entries.getJSONObject(j)
                val transit = step.optString("travelMode") == "TRANSIT"
                val instruction = if (transit) transitInstruction(step, context)
                    else step.optJSONObject("navigationInstruction")?.optString("instructions").orEmpty()
                val line = points(step)
                require(line.isNotEmpty())
                add(RouteStep(instruction, line, transit))
            }
        }
    }
    val line = points(route)
    require(line.size >= 2 && steps.isNotEmpty())
    return JourneyRoute(line, steps, route.getInt("distanceMeters"),
        route.getString("duration").removeSuffix("s").toDouble().toLong())
}

private fun transitInstruction(step: JSONObject, context: Context): String {
    val details = step.optJSONObject("transitDetails")
    val stops = details?.optJSONObject("stopDetails")
    val departure = stops?.optJSONObject("departureStop")?.optString("name").orEmpty()
    val arrival = stops?.optJSONObject("arrivalStop")?.optString("name").orEmpty()
    val line = details?.optJSONObject("transitLine")
    val name = line?.optString("nameShort").orEmpty().ifBlank { line?.optString("name").orEmpty() }
    val headsign = details?.optString("headsign").orEmpty()
    if (name.isBlank() || departure.isBlank() || arrival.isBlank()) return context.getString(R.string.route_transit_verify)
    val label = if (headsign.isBlank()) name else "$name · $headsign"
    return context.getString(R.string.route_transit_details, label, departure, arrival)
}

internal class RoutesClient(private val context: Context) {
    private val client = OkHttpClient.Builder().callTimeout(20, java.util.concurrent.TimeUnit.SECONDS).build()
    @Suppress("DEPRECATION")
    private fun certificate(): String {
        val manager = context.packageManager
        val signature = if (Build.VERSION.SDK_INT >= 28) {
            manager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo!!.apkContentsSigners.first()
        } else manager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNATURES).signatures!!.first()
        return MessageDigest.getInstance("SHA-1").digest(signature.toByteArray()).joinToString("") { "%02X".format(it) }
    }
    suspend fun compute(origin: String, position: LatLng?, destination: String, transit: Boolean): JourneyRoute =
        withContext(Dispatchers.IO) {
            require(BuildConfig.ROUTES_API_KEY.isNotBlank())
            val start = if (origin.isNotBlank()) JSONObject().put("address", origin) else {
                requireNotNull(position)
                JSONObject().put("location", JSONObject().put("latLng", JSONObject()
                    .put("latitude", position.latitude).put("longitude", position.longitude)))
            }
            val body = JSONObject().put("origin", start).put("destination", JSONObject().put("address", destination))
                .put("travelMode", if (transit) "TRANSIT" else "WALK").put("languageCode", "tr-TR")
                .put("regionCode", "TR").put("polylineQuality", "HIGH_QUALITY")
            val request = Request.Builder().url("https://routes.googleapis.com/directions/v2:computeRoutes")
                .header("X-Goog-Api-Key", BuildConfig.ROUTES_API_KEY)
                .header("X-Android-Package", context.packageName).header("X-Android-Cert", certificate())
                .header("X-Goog-FieldMask", "routes.distanceMeters,routes.duration,routes.polyline.encodedPolyline,routes.legs.steps.polyline.encodedPolyline,routes.legs.steps.navigationInstruction.instructions,routes.legs.steps.travelMode,routes.legs.steps.transitDetails.stopDetails.departureStop.name,routes.legs.steps.transitDetails.stopDetails.arrivalStop.name,routes.legs.steps.transitDetails.transitLine.name,routes.legs.steps.transitDetails.transitLine.nameShort,routes.legs.steps.transitDetails.headsign")
                .post(body.toString().toRequestBody("application/json".toMediaType())).build()
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "Routes HTTP ${response.code}" }
                routeFromJson(JSONObject(requireNotNull(response.body).string()), context)
            }
        }
}

internal fun Location.routePosition(now: Long): LatLng? =
    if (hasAccuracy() && accuracy in 0f..15f && now - elapsedRealtimeNanos / 1_000_000 in 0..4000)
        LatLng(latitude, longitude) else null

internal fun distance(a: LatLng, b: LatLng): Double {
    val lat = Math.toRadians(b.latitude - a.latitude)
    val lon = Math.toRadians(b.longitude - a.longitude)
    val h = sin(lat / 2).pow(2) + cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(lon / 2).pow(2)
    return 12_742_000 * asin(sqrt(h.coerceIn(0.0, 1.0)))
}

private fun distanceToLine(point: LatLng, line: List<LatLng>): Double {
    if (line.size == 1) return distance(point, line.first())
    return line.zipWithNext().minOf { (a, b) ->
        val scale = cos(Math.toRadians(point.latitude))
        val x = (b.longitude - a.longitude) * scale
        val y = b.latitude - a.latitude
        val px = (point.longitude - a.longitude) * scale
        val py = point.latitude - a.latitude
        val fraction = if (x * x + y * y == 0.0) 0.0 else ((x * px + y * py) / (x * x + y * y)).coerceIn(0.0, 1.0)
        distance(point, LatLng(a.latitude + fraction * (b.latitude - a.latitude), a.longitude + fraction * (b.longitude - a.longitude)))
    }
}

/** Sequential progress requires two different accurate GPS measurements. */
internal class RouteProgress(private val route: JourneyRoute) {
    private var index = 0
    private var confirmations = 0
    private var previousFix = Long.MIN_VALUE
    private var finished = false
    private var matched = 0

    fun invalidate() {
        matched = 0
        confirmations = 0
    }

    fun update(point: LatLng, fixTime: Long): RouteView {
        if (finished) return RouteView(route, point, status = R.string.route_arrived, finished = true)
        val current = route.steps[index]
        val next = route.steps.getOrNull(index + 1)
        val near = distanceToLine(point, current.points) <= 25
        val nearNext = next != null && distanceToLine(point, next.points) <= 20
        if (!near) {
            invalidate()
            return RouteView(route, point, status = R.string.route_off_route)
        }
        if (fixTime != previousFix) {
            previousFix = fixTime
            matched++
            confirmations = if (distance(point, current.points.last()) <= 14 && (next == null || nearNext))
                confirmations + 1 else 0
        }
        if (confirmations >= 2) {
            confirmations = 0
            if (next == null) {
                finished = true
                return RouteView(route, point, status = R.string.route_arrived, finished = true)
            }
            index++
        }
        if (matched < 2) return RouteView(route, point)
        val step = route.steps[index]
        return RouteView(route, point, step.instruction, R.string.route_active, stepIndex = index)
    }
}
