package com.relayon.app

import android.app.Application
import com.relayon.app.core.Notifier
import com.relayon.app.data.AppDatabase
import com.relayon.app.data.SettingsRepository
import com.relayon.app.gateway.Gateway
import com.relayon.app.gateway.GatewayService
import com.relayon.app.gateway.GatewayWatchdog
import com.relayon.app.relay.SweepWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RelayonApp : Application() {

    val db: AppDatabase by lazy { AppDatabase.get(this) }
    val settings: SettingsRepository by lazy { SettingsRepository(this) }

    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        SweepWorker.schedule(this)
        com.relayon.app.relay.UpdateWorker.schedule(this)
        GatewayWatchdog.schedule(this)
        // SMS gateway: make sure it runs whenever the phone is linked (Android may refuse from the
        // background; the watchdog and boot receiver start it then).
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            if (Gateway.store(this@RelayonApp).current().linked && GatewayService.instance == null) Gateway.start(this@RelayonApp)
        }
    }
}
