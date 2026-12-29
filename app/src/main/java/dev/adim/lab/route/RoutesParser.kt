package dev.adim.lab.route

import dev.adim.core.*
import org.json.JSONObject
import java.time.Instant

/** computeRoutes v2. Vehicle geometry must never become a pedestrian route. */
internal object RoutesParser {
    private fun JSONObject.text(key:String)=optString(key,"").trim().take(180)
    private fun station(o:JSONObject):Station {
        val p=o.getJSONObject("location").getJSONObject("latLng")
        return Station(o.text("name").also { require(it.isNotBlank()) },
            Geo(p.getDouble("latitude"),p.getDouble("longitude")))
    }

    private fun waypoints(route:JSONObject):List<JSONObject> {
        val legs=route.getJSONArray("legs")
        require(legs.length()==1) // no intermediate waypoints in our requests
        val steps=legs.getJSONObject(0).getJSONArray("steps")
        require(steps.length() in 1..1200)
        return List(steps.length()) { steps.getJSONObject(it) }
    }

    private fun walk(steps:List<JSONObject>,start:Geo,end:Geo,finalWalk:Boolean=false,transfer:Boolean=false):FootRoute? {
        val points=ArrayList<Geo>()
        val maneuvers=mutableMapOf<Int,Int>()
        for(step in steps) {
            require(step.getString("travelMode")=="WALK")
            val shape=step.optJSONObject("polyline")?.optJSONObject("geoJsonLinestring")
            if(shape==null && step.optInt("distanceMeters",-1)==0) continue
            require(shape!=null && shape.getString("type")=="LineString")
            val coords=shape.getJSONArray("coordinates")
            require(coords.length() in 1..10000 && points.size+coords.length()<=11000)
            for(i in 0 until coords.length()) {
                val xy=coords.getJSONArray(i)
                val p=Geo(xy.getDouble(1),xy.getDouble(0))
                val d=points.lastOrNull()?.distance(p)
                if(d!=null && i==0) require(d<=3)
                if(d==null || d>.2) points.add(p)
                if(i==0) {
                    val turn=when(step.optJSONObject("navigationInstruction")?.optString("maneuver")) {
                        "TURN_LEFT","TURN_SLIGHT_LEFT","TURN_SHARP_LEFT" -> -60
                        "TURN_RIGHT","TURN_SLIGHT_RIGHT","TURN_SHARP_RIGHT" -> 60
                        "STRAIGHT" -> 0
                        else -> null
                    }
                    if(turn!=null) maneuvers[points.lastIndex]=turn
                }
            }
        }
        if(points.size<2 || points.zipWithNext().sumOf { (a,b)->a.distance(b) }<15) {
            require(start.distance(end)<=25)
            return null
        }
        // A station marker may be on the platform while the WALK shape ends at an
        // entrance. Keep that shape verbatim. No straight-line links through a station.
        val gap=end.distance(points.last())
        if(!transfer) require(start.distance(points.first())<=25 && gap<=(if(finalWalk) 60 else 25))
        return FootRoute(points,if(gap>25) null else end,partial=gap>25,google=true,maneuvers=maneuvers,
            refreshTarget=end.takeIf { gap<=25 || finalWalk && !transfer })
    }

    fun walking(json:JSONObject,start:Geo,end:Geo,finalWalk:Boolean=true):FootRoute {
        val route=json.getJSONArray("routes").getJSONObject(0)
        return requireNotNull(walk(waypoints(route),start,end,finalWalk))
    }

    private fun parse(route:JSONObject,start:Geo,end:Geo):TransitRoute {
        val rides=mutableListOf<VehicleLeg>()
        val foot=mutableListOf<JSONObject>()
        var origin=start
        for(step in waypoints(route)) {
            when(step.getString("travelMode")) {
                "WALK" -> foot.add(step)
                "TRANSIT" -> {
                    val detail=step.getJSONObject("transitDetails")
                    val stops=detail.getJSONObject("stopDetails")
                    val from=station(stops.getJSONObject("departureStop"))
                    val to=station(stops.getJSONObject("arrivalStop"))
                    val line=detail.getJSONObject("transitLine")
                    val agencies=line.optJSONArray("agencies")
                    val operators=List(agencies?.length() ?: 0) {
                        val operator=agencies!!.getJSONObject(it)
                        listOf(operator.text("name"),operator.text("uri")).filter(String::isNotBlank).joinToString(" ")
                    }
                    val approach=walk(foot,origin,from.point,transfer=rides.isNotEmpty())
                    val name=line.text("nameShort").ifBlank { line.text("name") }
                    val vehicle=line.optJSONObject("vehicle")?.optJSONObject("name")?.text("text").orEmpty()
                    rides.add(VehicleLeg(name,vehicle,detail.text("headsign"),from,to,
                        Instant.parse(stops.getString("departureTime")).epochSecond,
                        Instant.parse(stops.getString("arrivalTime")).epochSecond,
                        detail.optInt("stopCount").takeIf { it>0 },approach,operators))
                    foot.clear()
                    origin=to.point
                }
                else -> error("mode")
            }
        }
        val notices=route.optJSONArray("warnings")
        return TransitRoute(rides,walk(foot,origin,end,finalWalk=true),List(notices?.length() ?: 0) { notices!!.getString(it) })
    }

    fun transit(json:JSONObject,start:Geo,end:Geo):List<TransitRoute> {
        val routes=json.optJSONArray("routes") ?: return emptyList()
        // Do not drop an unparseable leg and join the two sides of a broken trip.
        return (0 until minOf(6,routes.length())).mapNotNull {
            try { parse(routes.getJSONObject(it),start,end) } catch(_:Exception) { null }
        }
    }
}
