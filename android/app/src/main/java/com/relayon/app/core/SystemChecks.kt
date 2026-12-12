package com.relayon.app.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

data class DeviceHealth(
    val canReceiveSms: Boolean,
    val canSendSms: Boolean,
    val canNotify: Boolean,
    val batteryUnrestricted: Boolean,
) {
    val smsPermissions get() = canReceiveSms && canSendSms
}

/** Checks for everything Android or the phone maker can switch off behind the app's back. */
object SystemChecks {

    private fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun health(context: Context) = DeviceHealth(
        canReceiveSms = granted(context, Manifest.permission.RECEIVE_SMS),
        canSendSms = granted(context, Manifest.permission.SEND_SMS),
        canNotify = Build.VERSION.SDK_INT < 33 || granted(context, Manifest.permission.POST_NOTIFICATIONS),
        batteryUnrestricted = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
    )

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun onlineFlow(context: Context): Flow<Boolean> = callbackFlow {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { trySend(isOnline(context)) }
            override fun onLost(network: Network) { trySend(isOnline(context)) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { trySend(isOnline(context)) }
        }
        trySend(isOnline(context))
        cm.registerDefaultNetworkCallback(cb)
        awaitClose { cm.unregisterNetworkCallback(cb) }
    }.distinctUntilChanged()

    /** Asks Android to stop putting Relayon to sleep. Allowed for apps installed outside Play. */
    @SuppressLint("BatteryLife")
    fun batteryExemptionIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName))

    fun appDetailsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))

    val manufacturer: String get() = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }

    /**
     * Phone makers such as Tecno, Infinix, Itel, Xiaomi and Oppo have their own "auto-start" or
     * battery screens that can kill background apps. Opens the right one, or app info as a fallback.
     */
    fun autoStartIntent(context: Context): Intent {
        val candidates = listOf(
            ComponentName("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
        )
        val pm = context.packageManager
        for (c in candidates) {
            val intent = Intent().setComponent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (pm.resolveActivity(intent, 0) != null) return intent
        }
        return appDetailsIntent(context)
    }

    /** Tips for the brands most common in Ethiopian shops. */
    fun brandTip(): String = when (Build.MANUFACTURER.lowercase()) {
        "tecno", "infinix", "itel" -> "Open Phone Master → App management → Auto-start, and switch Relayon on. Then lock Relayon in the recent-apps screen."
        "samsung" -> "Settings → Battery → Background usage limits: make sure Relayon is not in “Sleeping apps” or “Deep sleeping apps”."
        "xiaomi", "redmi", "poco" -> "Security app → Autostart: switch Relayon on. Then App info → Battery saver → No restrictions."
        "oppo", "realme", "oneplus" -> "App info → Battery → Allow background activity and Allow auto launch."
        "huawei", "honor" -> "Settings → Battery → App launch: set Relayon to Manage manually and switch everything on."
        else -> "In your phone's battery settings, set Relayon to Unrestricted and allow it to start automatically."
    }
}
