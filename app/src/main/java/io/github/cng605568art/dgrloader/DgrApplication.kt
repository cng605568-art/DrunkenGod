package io.github.cng605568art.dgrloader

import android.app.Application
import android.content.Context

class DgrApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        container = AppContainer(this)
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as DgrApplication).container
