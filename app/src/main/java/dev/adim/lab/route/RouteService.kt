package dev.adim.lab.route

import android.content.Context
import android.location.Geocoder
import android.util.Xml
import dev.adim.core.*
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

data class Destination(val point:Geo,val title:String)

@Suppress("DEPRECATION")
fun destinations(ctx:Context,text:String):List<Destination> {
    val parts=text.trim().split(Regex("[,;\\s]+"))
    if(parts.size==2 && parts.all { it.toDoubleOrNull()!=null }) {
        return listOf(Destination(Geo(parts[0].toDouble(),parts[1].toDouble()),text.trim()))
    }
    check(Geocoder.isPresent()) { "Adres servisi yok. Enlem, boylam girin." }
    return Geocoder(ctx,Locale.forLanguageTag("tr-TR")).getFromLocationName(text.trim(),4)
        .orEmpty().filter { it.hasLatitude() && it.hasLongitude() }.map {
            Destination(Geo(it.latitude,it.longitude),it.getAddressLine(0) ?: text)
        }.also { check(it.isNotEmpty()) { "Adres bulunamadı. İlçe ve şehir ekleyin." } }
}

object FootService {
    private var last=0L
    @Synchronized fun fetch(start:Geo,end:Geo,nearbyEndpoint:Boolean=false):FootRoute {
        val now=android.os.SystemClock.elapsedRealtime()
        check(last==0L || now-last>=1500) { "Tekrar denemeden önce iki saniye bekleyin." }
        require(start.distance(end) in 15.0..30000.0) { "15 m ile 30 km arasında bir hedef seçin." }
        last=now
        val url=URL("https://routing.openstreetmap.de/routed-foot/route/v1/foot/"+
            "${start.lon},${start.lat};${end.lon},${end.lat}?overview=full&geometries=geojson&steps=true&alternatives=true")
        val conn=url.openConnection() as HttpsURLConnection
        return try {
            conn.instanceFollowRedirects=false
            conn.connectTimeout=6500
            conn.readTimeout=10000
            conn.useCaches=false
            conn.setRequestProperty("User-Agent","AdimLab/0.5 (dev.adim.lab student research)")
            check(conn.responseCode==200) { "Rota servisi yanıt vermedi veya yaya rotası yok." }
            val body=conn.inputStream.bufferedReader().use { reader ->
                val result=StringBuilder()
                val buf=CharArray(4096)
                while(true) {
                    val n=reader.read(buf)
                    if(n<0) break
                    require(result.length+n<=1_500_000) { "Rota çok uzun" }
                    result.append(buf,0,n)
                }
                result.toString()
            }
            parse(body,start,end,nearbyEndpoint)
        } finally { conn.disconnect() }
    }

    fun parse(body:String,start:Geo,end:Geo,nearbyEndpoint:Boolean=false):FootRoute {
        val json=JSONObject(body)
        require(json.optString("code")=="Ok") { "Yaya rotası bulunamadı." }
        val routes=json.getJSONArray("routes")
        val valid=(0 until minOf(routes.length(),5)).mapNotNull { i ->
            try { parseCandidate(routes.getJSONObject(i),start,end,nearbyEndpoint) } catch(_:Exception) { null }
        }
        if(valid.isEmpty()) return parseCandidate(routes.getJSONObject(0),start,end,nearbyEndpoint)
        // Çizgiyi düzleştirme. Yalnız servisin döndürdüğü benzer uzunlukta tam yolları karşılaştır.
        val candidates=valid.filterNot { it.partial }.ifEmpty { valid }
        val shortest=candidates.minBy { it.length }
        val maxLength=shortest.length+minOf(20.0,shortest.length*.05)
        return candidates.filter { it.length<=maxLength &&
            it.line.first().distance(start)<=shortest.line.first().distance(start)+2 &&
            it.line.last().distance(end)<=shortest.line.last().distance(end)+2 }
            .minWith(compareBy<FootRoute> { it.maneuverCount }.thenBy { it.length })
    }

    private fun parseCandidate(route:JSONObject,start:Geo,end:Geo,nearbyEndpoint:Boolean):FootRoute {
        val shape=route.getJSONObject("geometry")
        require(shape.getString("type")=="LineString")
        val array=shape.getJSONArray("coordinates")
        require(array.length() in 2..10000)
        val line=List(array.length()) {
            val pair=array.getJSONArray(it)
            Geo(pair.getDouble(1),pair.getDouble(0))
        }
        // Yalnız son yürüyüşte kullanıcıya eksik tarif açıkça önerilebilir.
        val gap=end.distance(line.last())
        require(start.distance(line.first())<=25 && gap<=(if(nearbyEndpoint) 60 else 25)) {
            "Başlangıç veya hedef yaya ağına uzak. Yakın bir nokta seçin."
        }
        val steps=route.optJSONArray("legs")?.optJSONObject(0)?.optJSONArray("steps")
        val turns=buildList {
            if(steps!=null) for(i in 0 until steps.length()) {
                val m=steps.getJSONObject(i).getJSONObject("maneuver")
                if(m.optString("type") in listOf("arrive","depart")) continue
                val xy=m.getJSONArray("location")
                add(Geo(xy.getDouble(1),xy.getDouble(0)))
            }
        }
        return FootRoute(line,if(gap>25) null else end,turns,partial=gap>25,refreshTarget=end)
    }
}

/** Accept a single continuous track or route. Never connect separate GPX segments. */
fun readGpx(input:InputStream):FootRoute {
    val parser=Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false)
    parser.setInput(input,null)
    val line=mutableListOf<Geo>()
    var segment:String?=null
    var count=0
    var tokens=0
    while(parser.nextToken()!=XmlPullParser.END_DOCUMENT) {
        require(++tokens<200000 && parser.depth<=32 && parser.eventType!=XmlPullParser.DOCDECL)
        if(parser.eventType==XmlPullParser.END_TAG && parser.name==segment) segment=null
        if(parser.eventType!=XmlPullParser.START_TAG) continue
        when(parser.name) {
            "rte","trkseg" -> {
                require(++count==1) { "Tek parça GPX rotası seçin." }
                segment=parser.name
            }
            "rtept","trkpt" -> {
                require(segment==(if(parser.name=="rtept") "rte" else "trkseg") && line.size<10000)
                line.add(Geo(parser.getAttributeValue(null,"lat").toDouble(),parser.getAttributeValue(null,"lon").toDouble()))
            }
        }
    }
    return FootRoute(line)
}
