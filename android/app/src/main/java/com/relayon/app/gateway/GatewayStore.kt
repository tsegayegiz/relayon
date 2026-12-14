package com.relayon.app.gateway

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.relayon.app.data.SecretBox
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class GatewayConfig(
    val server: String = "",
    val token: String = "",
    val deviceId: String = "",
    val accountName: String = "",
    /** Paused here on the phone, or by the business in the dashboard. */
    val pausedLocally: Boolean = false,
    val pausedByServer: Boolean = false,
    val dailyCap: Int = 300,
    /** Payment confirmation: send each incoming bank payment (not the balance) to the dashboard. */
    val sharePayments: Boolean = false,
) {
    val linked get() = server.isNotBlank() && token.isNotBlank()
    val paused get() = pausedLocally || pausedByServer
}

private val Context.gatewayStore: DataStore<Preferences> by preferencesDataStore(name = "relayon_gateway")

/** Gateway link details. The device token is encrypted with the Android Keystore like the bot token. */
class GatewayStore(private val context: Context) {
    private object K {
        val server = stringPreferencesKey("server")
        val token = stringPreferencesKey("token_enc")
        val deviceId = stringPreferencesKey("device_id")
        val account = stringPreferencesKey("account")
        val pausedLocal = booleanPreferencesKey("paused_local")
        val pausedServer = booleanPreferencesKey("paused_server")
        val dailyCap = intPreferencesKey("daily_cap")
        val sharePayments = booleanPreferencesKey("share_payments")
    }

    val config: Flow<GatewayConfig> = context.gatewayStore.data.map { p ->
        GatewayConfig(
            server = p[K.server] ?: "",
            token = p[K.token]?.let(SecretBox::decrypt) ?: "",
            deviceId = p[K.deviceId] ?: "",
            accountName = p[K.account] ?: "",
            pausedLocally = p[K.pausedLocal] ?: false,
            pausedByServer = p[K.pausedServer] ?: false,
            dailyCap = p[K.dailyCap] ?: 300,
            sharePayments = p[K.sharePayments] ?: false,
        )
    }

    suspend fun current() = config.first()

    suspend fun link(server: String, token: String, deviceId: String, account: String) = context.gatewayStore.edit {
        it[K.server] = server
        it[K.token] = SecretBox.encrypt(token)
        it[K.deviceId] = deviceId
        it[K.account] = account
        it[K.pausedLocal] = false
        it[K.pausedServer] = false
    }

    suspend fun unlink() = context.gatewayStore.edit { it.clear() }

    suspend fun setSharePayments(v: Boolean) = context.gatewayStore.edit { it[K.sharePayments] = v }

    suspend fun setPausedLocally(v: Boolean) = context.gatewayStore.edit { it[K.pausedLocal] = v }

    suspend fun setServerConfig(paused: Boolean, dailyCap: Int) = context.gatewayStore.edit {
        it[K.pausedServer] = paused
        it[K.dailyCap] = dailyCap
    }
}
