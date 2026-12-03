package org.openband.companion

import android.app.Application

class OpenBandApp : Application() {
    /** Manual dependency wiring (no DI framework, to keep the dependency list small). */
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        container.startDevices()
    }
}
