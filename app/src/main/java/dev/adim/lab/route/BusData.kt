package dev.adim.lab.route

import android.content.Context
import dev.adim.core.*
import java.net.URL
import java.time.*
import javax.net.ssl.HttpsURLConnection
import kotlin.math.roundToInt
import org.json.JSONObject

object BusData {
    @Volatile private var cache:Timetable?=null
    /** The timetable is not in Git. Without it nothing about ESHOT is shown. */
    fun available(ctx:Context)=ctx.assets.list("")?.contains("eshot.gtfs")==true
    @Synchronized fun load(ctx:Context):Timetable =
        cache ?: Timetable.read(ctx.assets.open("eshot.gtfs")).also { cache=it }

    fun places(ctx:Context,query:String,here:Geo?):List<Destination> {
        val turkey=java.util.Locale.forLanguageTag("tr")
        fun key(s:String)=s.trim().lowercase(turkey).replace('ı','i')
        val text=key(query)
        if(text.length<2) return emptyList()
        return load(ctx).stops.values.asSequence()
            .filter { it.code.toString()==text || key(it.name).contains(text) }
            .sortedWith(compareBy<BusStop> { if(it.code.toString()==text || key(it.name)==text) 0 else 1 }
                .thenBy { here?.distance(it.point) ?: 0.0 })
            .take(8).map { Destination(it.point,ctx.getString(dev.adim.lab.R.string.bus_bus_stop_result,it.name,it.code)) }
            .toList()
    }

    fun approaching(ride:Ride):Int? {
        val url=URL("https://acikveriwapi.izmir.bel.tr/AcikVeriEshot/Araclar/DuragaYaklasanOtobusler?durakKodu="+ride.start.code)
        val conn=url.openConnection() as HttpsURLConnection
        return try {
            conn.connectTimeout=4500
            conn.readTimeout=5500
            conn.useCaches=false
            conn.instanceFollowRedirects=false
            check(conn.responseCode==200)
            val raw=conn.inputStream.bufferedReader().use { input ->
                val data=StringBuilder()
                val buf=CharArray(4096)
                while(true) {
                    val n=input.read(buf)
                    if(n<0) break
                    require(data.length+n<=1500000)
                    data.append(buf,0,n)
                }
                data.toString()
            }
            parse(raw,ride,Instant.now())
        } finally { conn.disconnect() }
    }

    fun parse(raw:String,ride:Ride,now:Instant):Int? {
        val root=JSONObject(raw)
        check(root.getInt("Kod")==0)
        val rows=root.getJSONObject("Data").getJSONArray("data")
        return (0 until rows.length()).mapNotNull { i ->
            val item=rows.getJSONObject(i)
            if(item.optString("lineCode")!=ride.line || item.optInt("targetStationId",-1)!=ride.start.code ||
                item.optInt("direction",-1)!=ride.pattern.direction) return@mapNotNull null
            val gps=runCatching { OffsetDateTime.parse(item.getString("gpsTime")).toInstant() }.getOrNull()
                ?: return@mapNotNull null
            if(Duration.between(gps,now).seconds !in -15..90) return@mapNotNull null
            item.optDouble("distanceToTarget").takeIf { it in 0.0..100000.0 }?.roundToInt()
        }.minOrNull()
    }
}

enum class Leg { TO_STOP, WAIT, RIDE, LAST_WALK, GPS_WALK }

data class Trip(val target:Destination,val plan:BusPlan?,val leg:Leg,val index:Int=0,
                val path:FootRoute?=null,val demo:Boolean=false,val network:TransitRoute?=null,
                val stationConfirmed:Boolean=false) {
    init { require(network==null || plan==null && !demo && index in network.vehicles.indices) }
    val vehicle get()=network?.vehicles?.get(index)
    val checkExit get()=leg==Leg.TO_STOP && path===vehicle?.approach && network?.exitGap(index)==true
    val checkBoard get()=network!=null && index>0 && leg==Leg.TO_STOP && path?.partial==true
    fun replanWith(selected:Routing)=if(network!=null) Routing.GOOGLE else selected
    // A fix near either end of a station gap still requires explicit confirmation.
    fun nearTransfer(position:Geo?):Boolean {
        val v=vehicle ?: return false
        val end=v.approach?.takeIf { it.partial }?.line?.last() ?: return false
        return position==null || position.distance(v.board.point)<=85 || position.distance(end)<=85
    }
    fun atStop(confirmed:Boolean=false):Trip {
        check(leg==Leg.TO_STOP && (!checkBoard || confirmed))
        return copy(leg=Leg.WAIT,path=null,stationConfirmed=checkBoard && confirmed)
    }
    // The user's station confirmation never starts a ride. Vehicle boarding is a separate action.
    fun canConfirmBoard(position:Geo?,manual:Boolean):Boolean {
        if(leg!=Leg.WAIT) return false
        val v=vehicle ?: return false
        if(stationConfirmed) return nearTransfer(position)
        return if(position==null) manual else position.distance(v.board.point)<=85
    }
    val ride get()=plan?.rides?.get(index)
    val destination get()=if(leg==Leg.TO_STOP) vehicle?.board?.point ?: requireNotNull(ride).start.point else target.point
    fun alighted():Trip {
        check(leg==Leg.RIDE)
        if(network!=null) {
            val next=network.vehicles.getOrNull(index+1)
            return if(next==null) copy(leg=Leg.LAST_WALK,path=network.lastWalk,stationConfirmed=false)
            else copy(index=index+1,leg=Leg.TO_STOP,path=next.approach,stationConfirmed=false)
        }
        return if(index+1<requireNotNull(plan).rides.size) copy(index=index+1,leg=Leg.WAIT,path=null)
        else copy(leg=Leg.LAST_WALK,path=null)
    }
    companion object {
        fun start(target:Destination,route:TransitRoute)=
            Trip(target,null,Leg.TO_STOP,path=route.vehicles.first().approach,network=route)
    }
}
