package com.gormeasistani

import android.content.Context
import com.gormeasistani.audio.AndroidTtsSpeaker
import com.gormeasistani.audio.SpeechOutput
import com.gormeasistani.perception.arcore.ArCoreDepthProvider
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

    val speech: SpeechOutput by lazy { AndroidTtsSpeaker(appContext) }

    /** Yalnızca destekleyen cihazda kullanılır; önce `availability()` sorulmalı. */
    val arCoreDepth: DepthProvider by lazy { ArCoreDepthProvider(appContext) }
}
