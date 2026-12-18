package io.github.cng605568art.dgrloader

import android.app.Application
import android.content.Context

class DgrApplication : Application() {
    /** Created on first use, so a failure here is reported on screen instead of a silent start-up crash. */
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        runCatching { Notifications.createChannels(this) }
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as DgrApplication).container
