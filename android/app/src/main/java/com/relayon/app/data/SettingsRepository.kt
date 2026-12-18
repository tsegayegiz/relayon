package com.relayon.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.relayon.app.core.BankCatalog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

data class BankRule(val name: String, val senders: List<String>, val enabled: Boolean)

data class Settings(
    val onboarded: Boolean = false,
    val smsEnabled: Boolean = true,
    val recipients: List<String> = emptyList(),
    val prefixBankName: Boolean = true,
    val telegramEnabled: Boolean = true,
    val botToken: String = "",
    val botUsername: String = "",
    val chatId: String = "",
    val chatTitle: String = "",
    val banks: List<BankRule> = BankCatalog.defaults,
    val incomingOnly: Boolean = true,
    val warnSuspicious: Boolean = true,
    val heartbeatEnabled: Boolean = true,
    val pinHash: String = "",
    val lastHeartbeatDay: String = "",
    /** Staff SMS as a short one-part summary (default) instead of the full bank text. */
    val smsSummary: Boolean = true,
    /** Subscription id of the SIM that sends forwards; -1 = same SIM the bank SMS arrived on. */
    val sendSimId: Int = -1,
    val language: String = "en",
    val dayMode: Boolean = false,
    /** Subscription id of the SIM whose bank SMS are forwarded; -1 = every SIM. */
    val watchSimId: Int = -1,
    /** Version the owner last opened, to show "Updated to …" once after an update. */
    val lastSeenVersion: Int = 0,
    /** End-of-day summary to staff (SMS) and Telegram at [summaryHour]:00. */
    val dailySummary: Boolean = true,
    val summaryHour: Int = 21,
    val lastSummaryDay: String = "",
    /** Also forward bank messages whose direction can't be read (off: only money received). */
    val forwardUnclear: Boolean = false,
) {
    val telegramReady get() = telegramEnabled && botToken.isNotBlank() && chatId.isNotBlank()
    val smsReady get() = smsEnabled && recipients.isNotEmpty()
    val hasPin get() = pinHash.isNotBlank()
}

private val Context.store: DataStore<Preferences> by preferencesDataStore(name = "relayon_settings")

class SettingsRepository(private val context: Context) {

    private object K {
        val onboarded = booleanPreferencesKey("onboarded")
        val smsEnabled = booleanPreferencesKey("sms_enabled")
        val recipients = stringPreferencesKey("recipients")
        val prefixBank = booleanPreferencesKey("prefix_bank")
        val tgEnabled = booleanPreferencesKey("tg_enabled")
        val botToken = stringPreferencesKey("bot_token_enc")
        val botUsername = stringPreferencesKey("bot_username")
        val chatId = stringPreferencesKey("chat_id")
        val chatTitle = stringPreferencesKey("chat_title")
        val banks = stringPreferencesKey("banks")
        val incomingOnly = booleanPreferencesKey("incoming_only")
        val warnSuspicious = booleanPreferencesKey("warn_suspicious")
        val heartbeat = booleanPreferencesKey("heartbeat")
        val pinHash = stringPreferencesKey("pin_hash")
        val lastHeartbeatDay = stringPreferencesKey("last_heartbeat_day")
        val smsSummary = booleanPreferencesKey("sms_summary")
        val sendSimId = intPreferencesKey("send_sim_id")
        val language = stringPreferencesKey("language")
        val dayMode = booleanPreferencesKey("day_mode")
        val watchSimId = intPreferencesKey("watch_sim_id")
        val lastSeenVersion = intPreferencesKey("last_seen_version")
        val dailySummary = booleanPreferencesKey("daily_summary")
        val summaryHour = intPreferencesKey("summary_hour")
        val lastSummaryDay = stringPreferencesKey("last_summary_day")
        val forwardUnclear = booleanPreferencesKey("forward_unclear")
    }

    val settings: Flow<Settings> = context.store.data.map { p ->
        Settings(
            onboarded = p[K.onboarded] ?: false,
            smsEnabled = p[K.smsEnabled] ?: true,
            recipients = p[K.recipients]?.let(::decodeList) ?: emptyList(),
            prefixBankName = p[K.prefixBank] ?: true,
            telegramEnabled = p[K.tgEnabled] ?: true,
            botToken = p[K.botToken]?.let(SecretBox::decrypt) ?: "",
            botUsername = p[K.botUsername] ?: "",
            chatId = p[K.chatId] ?: "",
            chatTitle = p[K.chatTitle] ?: "",
            banks = p[K.banks]?.let(::decodeBanks)?.let(BankCatalog::mergeWithDefaults) ?: BankCatalog.defaults,
            incomingOnly = p[K.incomingOnly] ?: true,
            warnSuspicious = p[K.warnSuspicious] ?: true,
            heartbeatEnabled = p[K.heartbeat] ?: true,
            pinHash = p[K.pinHash] ?: "",
            lastHeartbeatDay = p[K.lastHeartbeatDay] ?: "",
            smsSummary = p[K.smsSummary] ?: true,
            sendSimId = p[K.sendSimId] ?: -1,
            language = p[K.language] ?: "en",
            dayMode = p[K.dayMode] ?: false,
            watchSimId = p[K.watchSimId] ?: -1,
            lastSeenVersion = p[K.lastSeenVersion] ?: 0,
            dailySummary = p[K.dailySummary] ?: true,
            summaryHour = p[K.summaryHour] ?: 21,
            lastSummaryDay = p[K.lastSummaryDay] ?: "",
            forwardUnclear = p[K.forwardUnclear] ?: false,
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setOnboarded(v: Boolean) = context.store.edit { it[K.onboarded] = v }
    suspend fun setSmsEnabled(v: Boolean) = context.store.edit { it[K.smsEnabled] = v }
    suspend fun setRecipients(v: List<String>) = context.store.edit { it[K.recipients] = JSONArray(v).toString() }
    suspend fun setPrefixBankName(v: Boolean) = context.store.edit { it[K.prefixBank] = v }
    suspend fun setTelegramEnabled(v: Boolean) = context.store.edit { it[K.tgEnabled] = v }
    suspend fun setIncomingOnly(v: Boolean) = context.store.edit { it[K.incomingOnly] = v }
    suspend fun setWarnSuspicious(v: Boolean) = context.store.edit { it[K.warnSuspicious] = v }
    suspend fun setHeartbeat(v: Boolean) = context.store.edit { it[K.heartbeat] = v }
    suspend fun setLastHeartbeatDay(v: String) = context.store.edit { it[K.lastHeartbeatDay] = v }
    suspend fun setSmsSummary(v: Boolean) = context.store.edit { it[K.smsSummary] = v }
    suspend fun setSendSimId(v: Int) = context.store.edit { it[K.sendSimId] = v }
    suspend fun setLanguage(v: String) = context.store.edit { it[K.language] = v }
    suspend fun setForwardUnclear(v: Boolean) = context.store.edit { it[K.forwardUnclear] = v }
    suspend fun setDailySummary(v: Boolean) = context.store.edit { it[K.dailySummary] = v }
    suspend fun setSummaryHour(v: Int) = context.store.edit { it[K.summaryHour] = v }
    suspend fun setLastSummaryDay(v: String) = context.store.edit { it[K.lastSummaryDay] = v }
    suspend fun setLastSeenVersion(v: Int) = context.store.edit { it[K.lastSeenVersion] = v }
    suspend fun setWatchSimId(v: Int) = context.store.edit { it[K.watchSimId] = v }
    suspend fun setDayMode(v: Boolean) = context.store.edit { it[K.dayMode] = v }
    suspend fun setBanks(v: List<BankRule>) = context.store.edit { it[K.banks] = encodeBanks(v) }

    suspend fun setBot(token: String, username: String) = context.store.edit {
        it[K.botToken] = SecretBox.encrypt(token.trim())
        it[K.botUsername] = username
    }

    suspend fun setChat(id: String, title: String) = context.store.edit {
        it[K.chatId] = id
        it[K.chatTitle] = title
    }

    suspend fun setPin(pin: String?) = context.store.edit {
        if (pin.isNullOrEmpty()) it.remove(K.pinHash) else it[K.pinHash] = hashPin(pin)
    }

    suspend fun checkPin(pin: String): Boolean {
        val stored = current().pinHash
        if (stored.isBlank()) return true
        val salt = stored.substringBefore(':')
        return hashPin(pin, salt) == stored
    }

    private fun hashPin(pin: String, salt: String = newSalt()): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray())
        return salt + ":" + digest.joinToString("") { "%02x".format(it) }
    }

    private fun newSalt(): String {
        val b = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return b.joinToString("") { "%02x".format(it) }
    }

    private fun decodeList(s: String): List<String> = runCatching {
        val a = JSONArray(s)
        List(a.length()) { a.getString(it) }
    }.getOrDefault(emptyList())

    private fun encodeBanks(list: List<BankRule>): String = JSONArray(
        list.map { JSONObject().put("name", it.name).put("senders", JSONArray(it.senders)).put("enabled", it.enabled) },
    ).toString()

    private fun decodeBanks(s: String): List<BankRule> = runCatching {
        val a = JSONArray(s)
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            val senders = o.getJSONArray("senders")
            BankRule(o.getString("name"), List(senders.length()) { senders.getString(it) }, o.optBoolean("enabled", true))
        }
    }.getOrDefault(BankCatalog.defaults)
}
