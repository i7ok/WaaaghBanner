package com.waaagh.battery

import android.app.Application
import android.os.UserManager

class BannerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Every process start (widget update, listener bind, boot, call broadcast,
        // activity) restores the current battery value and re-registers sources.
        // Before the first unlock only the alarms run: the banner's settings are still encrypted.
        // BootReceiver starts the banner after the unlock.
        if (getSystemService(UserManager::class.java).isUserUnlocked) BannerController.init(this)
    }
}
