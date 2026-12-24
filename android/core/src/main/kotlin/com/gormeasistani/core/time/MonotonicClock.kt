package com.gormeasistani.core.time

/**
 * Gecikme ölçümü için monoton saat. Duvar saati (System.currentTimeMillis) değil, çünkü
 * kullanıcı/ağ saati değiştirdiğinde geriye atlayabilir. Testlerde sahte saat verilir.
 */
fun interface MonotonicClock {
    fun nowNanos(): Long
}

object SystemMonotonicClock : MonotonicClock {
    override fun nowNanos(): Long = System.nanoTime()
}
