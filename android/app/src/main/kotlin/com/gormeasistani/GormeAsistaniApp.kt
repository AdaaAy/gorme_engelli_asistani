package com.gormeasistani

import android.app.Application

/**
 * Uygulama sınıfı: süreç başlarken bir kez oluşur. AppContainer'ı burada tutarız ki
 * TTS gibi pahalı nesneler ekran dönmesinde (Activity yeniden oluşunca) tekrar kurulmasın.
 */
class GormeAsistaniApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
