package com.gormeasistani

import android.content.Context
import com.gormeasistani.audio.AndroidTtsSpeaker
import com.gormeasistani.audio.SpeechOutput
import com.gormeasistani.perception.arcore.ArCoreDepthProvider
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.core.time.SystemMonotonicClock
import com.gormeasistani.perception.depth.DepthProvider

/**
 * Elle bağımlılık enjeksiyonu (DI). Hangi arayüze hangi uygulamanın verileceğine
 * yalnızca burada karar verilir; örneğin benchmark sonrası `Detector` için YOLO yerine
 * MobileNet seçilirse değişen tek satır burasıdır.
 *
 * Neden Hilt değil: başlangıçta annotation processing ve kod üretimi karmaşıklığı
 * eklemeden aynı faydayı sağlıyor. Proje büyürse Hilt'e geçilebilir.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /**
     * Toplu taşıma (ESHOT) modu bu sürümde açık mı? Flavor ile belirlenir (`bitirme` kapalı,
     * `tubitak` açık). Kapalıyken transit nesneleri hiç oluşturulmamalı ve UI girişi
     * gösterilmemeli. Engel uyarısı yolu bu bayraktan etkilenmez.
     */
    val transitEnabled: Boolean = BuildConfig.TRANSIT_ENABLED

    /** Gecikme ölçümü ve kare zaman damgaları için tek ortak saat. */
    val clock: MonotonicClock = SystemMonotonicClock

    val speech: SpeechOutput by lazy { AndroidTtsSpeaker(appContext) }

    /** Yalnızca destekleyen cihazda kullanılır; önce `availability()` sorulmalı. */
    val arCoreDepth: DepthProvider by lazy { ArCoreDepthProvider(appContext) }
}
