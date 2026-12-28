package dev.adim.lab.route

import dev.adim.core.*
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

/** Roads and marked crossings beside the route, from OpenStreetMap. Asked once for each route. */
internal object CrossingService {
    fun query(line:List<Geo>):String {
        val every=maxOf(1,line.size/150)
        val path=(line.filterIndexed { i,_ -> i%every==0 }+line.last())
            .joinToString(",") { String.format(Locale.ROOT,"%.6f,%.6f",it.lat,it.lon) }
        return "[out:json][timeout:8];(way[\"highway\"~\"^(trunk|primary|secondary|tertiary|unclassified|residential)(_link)?$\"]"+
            "[!\"bridge\"][!\"tunnel\"](around:15,$path);node[\"highway\"=\"crossing\"](around:10,$path););out geom 800;"
    }

    fun parse(body:String,line:List<Geo>):List<Double> {
        val items=JSONObject(body).getJSONArray("elements")
        val roads=ArrayList<List<Geo>>()
        val marked=ArrayList<Geo>()
        for(i in 0 until items.length()) {
            val o=items.getJSONObject(i)
            if(o.getString("type")=="node") marked.add(Geo(o.getDouble("lat"),o.getDouble("lon")))
            else o.optJSONArray("geometry")?.let { g ->
                roads.add(List(g.length()) { g.getJSONObject(it).let { p -> Geo(p.getDouble("lat"),p.getDouble("lon")) } })
            }
        }
        return crossings(line,roads,marked)
    }

    fun fetch(line:List<Geo>):List<Double> {
        val conn=URL("https://overpass-api.de/api/interpreter").openConnection() as HttpsURLConnection
        return try {
            conn.requestMethod="POST"
            conn.doOutput=true
            conn.connectTimeout=6500
            conn.readTimeout=10000
            conn.setRequestProperty("User-Agent","AdimLab/0.18 (student research)")
            conn.outputStream.use { it.write(("data="+URLEncoder.encode(query(line),"UTF-8")).toByteArray()) }
            check(conn.responseCode==200)
            val body=conn.inputStream.bufferedReader().use { it.readText() }
            require(body.length<3_000_000)
            parse(body,line)
        } finally { conn.disconnect() }
    }
}
