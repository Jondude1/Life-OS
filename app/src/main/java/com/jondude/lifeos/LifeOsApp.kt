package com.jondude.lifeos

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.jondude.lifeos.core.Prefs
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.work.Proactive

class LifeOsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Store.init(this)
        if (com.jondude.lifeos.core.Seed.run(this)) com.jondude.lifeos.brain.VaultSync.all()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ATLAS, "Atlas", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Morning brief, evening check-in and career nudges from Atlas"
            }
        )
        Proactive.schedule(this)
    }

    companion object {
        const val CHANNEL_ATLAS = "atlas"
    }
}
