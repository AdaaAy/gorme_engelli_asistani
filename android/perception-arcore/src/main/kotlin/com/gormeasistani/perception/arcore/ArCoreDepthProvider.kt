package com.gormeasistani.perception.arcore

import android.content.Context
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.gormeasistani.perception.depth.Availability
import com.gormeasistani.perception.depth.DepthKind
import com.gormeasistani.perception.depth.DepthMap
import com.gormeasistani.perception.depth.DepthProvider
import com.gormeasistani.perception.frame.Frame
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * ARCore Depth API ile metrik derinlik. Yalnızca kalibrasyon/referans amaçlı
 * (bkz. ADR 0001). Not: ARCore oturumu kamerayı kendisi açar; CameraX ile aynı anda
 * kamerayı paylaşamaz. Bu yüzden ayrı bir "kalibrasyon modu"nda kullanılacak.
 */
class ArCoreDepthProvider(context: Context) : DepthProvider {
    private val appContext = context.applicationContext

    override val id: String = "arcore-depth"
    override val kind: DepthKind = DepthKind.METRIC

    override suspend fun availability(): Availability {
        val apk = awaitArCoreAvailability()
        if (!apk.isSupported) return Availability.Unsupported("ARCore bu cihazda yok: $apk")

        // Depth desteği cihaza özgü; bunu öğrenmenin yolu bir Session açıp sormak.
        // ARCore kurulu değil/güncel değilse Session kurucusu exception fırlatır.
        return try {
            val session = Session(appContext)
            try {
                if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) {
                    Availability.Supported
                } else {
                    Availability.Unsupported("ARCore var ama Depth API desteklenmiyor")
                }
            } finally {
                session.close()
            }
        } catch (e: SecurityException) {
            // Oturum açmak kamera izni ister; bu cihaz desteği hakkında bir bilgi değildir.
            Availability.Unsupported("Kamera izni verilmemiş, destek bilinmiyor")
        } catch (e: Exception) {
            Availability.Unsupported("ARCore oturumu açılamadı: ${e.javaClass.simpleName}")
        }
    }

    // TODO(kalibrasyon modu): Session + Frame.acquireDepthImage16Bits ile metrik derinlik.
    override suspend fun estimate(frame: Frame): DepthMap? = null

    override fun close() = Unit

    private suspend fun awaitArCoreAvailability(): ArCoreApk.Availability =
        suspendCancellableCoroutine { cont ->
            ArCoreApk.getInstance().checkAvailabilityAsync(appContext) { availability ->
                if (cont.isActive) cont.resume(availability)
            }
        }
}
