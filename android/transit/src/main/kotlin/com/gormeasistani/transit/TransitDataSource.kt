package com.gormeasistani.transit

import com.gormeasistani.core.model.GeoPoint
import com.gormeasistani.core.model.Meters
import kotlinx.coroutines.flow.Flow

/**
 * ESHOT verisinin kaynağı (açık veri API'si, GTFS dosyası veya önbellek). Uygulama
 * hangisinin kullanıldığını bilmez; ağ yoksa önbellekten (Room) çalışan bir uygulama
 * ile sarmalanabilir.
 */
interface TransitDataSource {
    suspend fun stopsNear(point: GeoPoint, radius: Meters): List<Stop>

    suspend fun stopsOfLine(line: LineId, direction: LineDirection): List<Stop>

    /** Yaklaşan otobüsler. Kaynak canlı veri vermiyorsa tarifeden türetilir. */
    fun arrivals(stop: StopId): Flow<List<Arrival>>
}

@JvmInline
value class StopId(val value: String)

/** ESHOT hat numarası ("35", "302"...); kameradan OCR ile okunan değerle karşılaştırılır. */
@JvmInline
value class LineId(val value: String)

enum class LineDirection { OUTBOUND, INBOUND }

data class Stop(val id: StopId, val name: String, val location: GeoPoint)

data class Arrival(
    val line: LineId,
    val direction: LineDirection,
    val minutesAway: Int,
    /** Tarifeye dayalıysa false; kullanıcıya "yaklaşık" denir. */
    val isRealtime: Boolean,
)
