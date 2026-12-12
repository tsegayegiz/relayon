package com.relayon.app

import android.app.Application
import com.relayon.app.core.Notifier
import com.relayon.app.data.AppDatabase
import com.relayon.app.data.SettingsRepository
import com.relayon.app.relay.SweepWorker

class RelayonApp : Application() {

    val db: AppDatabase by lazy { AppDatabase.get(this) }
    val settings: SettingsRepository by lazy { SettingsRepository(this) }

    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        SweepWorker.schedule(this)
        com.relayon.app.relay.UpdateWorker.schedule(this)
    }
}
