package com.gormeasistani.perception.frame

import kotlinx.coroutines.flow.Flow

/**
 * Algılama hattına kare veren her şey: canlı kamera, kayıtlı video/görüntü dizisi (benchmark
 * tekrar oynatma), ileride ARCore. Hat yalnızca bu arayüzü bilir, bu yüzden kare kaynağı
 * değişince hat değişmez.
 *
 * Kare zaman damgaları ([Frame.timestampNs]) hattın kullandığı `MonotonicClock` ile aynı
 * zaman tabanında olmalıdır; gecikme ve bayat kare kontrolü buna dayanır.
 */
interface FrameSource {
    val frames: Flow<Frame>
}
