package com.gormeasistani.transit

import android.content.Context
import com.gormeasistani.core.model.GeoPoint
import org.json.JSONObject

/** Resmî sayfanın tarihli çevrimdışı kopyası. Canlı güncellik iddiası yoktur. */
class Bundled619Route(private val context: Context) {
    fun load(): TransitRoute {
        val json = JSONObject(context.assets.open("transit/619-outbound.json").bufferedReader().use { it.readText().removePrefix("\uFEFF") })
        val stops = json.getJSONArray("stops")
        val shape = json.getJSONArray("shape")
        return TransitRoute(LineId(json.getString("line")), LineDirection.valueOf(json.getString("direction")),
            List(stops.length()) { i -> stops.getJSONObject(i).let {
                Stop(StopId(it.getString("id")), it.getString("name"), GeoPoint(it.getDouble("latitude"), it.getDouble("longitude")))
            } },
            List(shape.length()) { i -> shape.getJSONArray(i).let { GeoPoint(it.getDouble(0), it.getDouble(1)) } },
            json.getString("source_url"), json.getString("retrieved_on"))
    }
}
