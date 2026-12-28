package dev.adim.lab.route

import dev.adim.core.*
import dev.adim.lab.BuildConfig
import dev.adim.lab.R
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.util.concurrent.CancellationException
import org.json.JSONObject

internal class RouteProblem(val notice:Int):Exception()

internal data class Planned<T>(val result:T,val fallback:Int?=null)

/** Fallback only before a user selects a journey. Never silently replace one in progress. */
internal inline fun <T> plan(mode:Routing,remote:()->T,local:()->T):Planned<T> {
    if(!mode.network) return Planned(local())
    val reason=try {
        return Planned(remote())
    } catch(e:CancellationException) { throw e }
    catch(e:RouteProblem) { e.notice }
    catch(_:Exception) { R.string.g_unreachable }
    if(mode==Routing.GOOGLE) throw RouteProblem(reason)
    return Planned(local(),reason)
}

/** Google first when the app has a key. Without one the walk works as before and no transit is offered. */
internal val startRouting get()=if(RouteAccess.embedded) Routing.AUTO else Routing.WALK_ONLY

internal object RouteAccess {
    private const val GOOGLE="https://routes.googleapis.com/directions/v2:computeRoutes"
    private const val BRIDGE="http://127.0.0.1:18749/routes"
    private const val MASK="routes.warnings,routes.legs.steps.travelMode,routes.legs.steps.polyline,"+
        "routes.legs.steps.navigationInstruction.maneuver,routes.legs.steps.distanceMeters,routes.legs.steps.transitDetails"
    // The key built into the app, or one typed for this session in a debug build. Never in preferences, URL or diagnostics.
    val embedded get()=BuildConfig.ROUTES_KEY.isNotEmpty()
    @Volatile private var typed=""
    private val credential get()=typed.ifEmpty { BuildConfig.ROUTES_KEY }
    val connected get()=credential.isNotEmpty()
    fun configure(value:String) {
        require(value.isEmpty() || BuildConfig.DEBUG && valid(value))
        typed=value
    }
    fun valid(value:String)=value.matches(Regex("[0-9]{10}|[A-Za-z0-9_-]{20,160}"))
    private fun point(p:Geo)=JSONObject().put("latitude",p.lat).put("longitude",p.lon)
    private fun place(p:Geo)=JSONObject().put("location",JSONObject().put("latLng",point(p)))
    internal fun request(start:Geo,end:Geo,transit:Boolean,bridge:Boolean):JSONObject {
        val mode=if(transit) "TRANSIT" else "WALK"
        if(bridge) return JSONObject().put("mode",mode).put("from",point(start)).put("to",point(end))
        return JSONObject().put("origin",place(start)).put("destination",place(end))
            .put("travelMode",mode).put("languageCode","tr-TR").put("units","METRIC")
            .put("polylineEncoding","GEO_JSON_LINESTRING").apply {
                if(transit) {
                    put("computeAlternativeRoutes",true)
                    put("transitPreferences",JSONObject().put("routingPreference","FEWER_TRANSFERS"))
                }
            }
    }

    private fun call(start:Geo,end:Geo,transit:Boolean):JSONObject {
        val secret=credential
        if(secret.isEmpty()) throw RouteProblem(R.string.g_missing)
        val bridge=secret.length==10
        val conn=(if(bridge) URL(BRIDGE).openConnection(Proxy.NO_PROXY) else URL(GOOGLE).openConnection()) as HttpURLConnection
        return try {
            conn.requestMethod="POST"
            conn.instanceFollowRedirects=false
            conn.useCaches=false
            conn.doOutput=true
            conn.connectTimeout=4500
            conn.readTimeout=12000
            conn.setRequestProperty("Content-Type","application/json; charset=utf-8")
            if(bridge) conn.setRequestProperty("Authorization","Bearer "+secret)
            else {
                conn.setRequestProperty("X-Goog-Api-Key",secret)
                conn.setRequestProperty("X-Goog-FieldMask",MASK)
            }
            val bytes=request(start,end,transit,bridge).toString().toByteArray()
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }
            when(conn.responseCode) {
                200 -> Unit
                401,403 -> throw RouteProblem(R.string.g_denied)
                429 -> throw RouteProblem(R.string.g_quota)
                else -> throw RouteProblem(R.string.g_unreachable)
            }
            val data=conn.inputStream.bufferedReader().use { reader ->
                val buf=CharArray(8192)
                val body=StringBuilder()
                while(true) {
                    val n=reader.read(buf)
                    if(n<0) break
                    require(body.length+n<=3_000_000)
                    body.append(buf,0,n)
                }
                body.toString()
            }
            JSONObject(data)
        } finally { conn.disconnect() }
    }
    fun walk(start:Geo,end:Geo,finalWalk:Boolean=true):FootRoute {
        val reply=call(start,end,false)
        return try { RoutesParser.walking(reply,start,end,finalWalk) }
        catch(_:Exception) { throw RouteProblem(R.string.g_no_walk) }
    }
    fun transit(start:Geo,end:Geo):List<TransitRoute> {
        val routes=RoutesParser.transit(call(start,end,true),start,end)
        if(routes.isEmpty()) throw RouteProblem(R.string.g_no_transit)
        return routes
    }
}
