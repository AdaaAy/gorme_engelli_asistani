package com.gormeasistani.core.model

/** WGS84 koordinatı. */
data class GeoPoint(val latitude: Double, val longitude: Double)

/**
 * Metre cinsinden mesafe. `value class` çalışma zamanında düz bir Double'dır (ek maliyet yok)
 * ama derleyici metre ile saniyeyi karıştırmamızı engeller.
 */
@JvmInline
value class Meters(val value: Double) : Comparable<Meters> {
    override fun compareTo(other: Meters): Int = value.compareTo(other.value)
    override fun toString(): String = "${value}m"
}

/** Kullanıcıya göre kaba yön. Saat yönü ifadesi ("saat 2 yönünde") sesli komutta türetilir. */
enum class Direction { LEFT, SLIGHT_LEFT, AHEAD, SLIGHT_RIGHT, RIGHT }
