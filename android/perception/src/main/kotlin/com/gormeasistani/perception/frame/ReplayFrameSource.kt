package com.gormeasistani.perception.frame

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow

/**
 * Hazır kareleri sırayla verir. Benchmark tekrar oynatma ve testler için.
 *
 * Kareler verilen sırayla ve zaman damgalarıyla akar; zaman damgalarının hattın saatiyle
 * uyumlu olması çağıranın sorumluluğudur (örn. tekrar oynatmada kare zamanını izleyen
 * benzetimli bir `MonotonicClock`).
 */
class ReplayFrameSource(private val replayed: Iterable<Frame>) : FrameSource {
    override val frames: Flow<Frame> get() = replayed.asFlow()
}
