package com.relayon.app.ui

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.relayon.app.core.SimInfo
import com.relayon.app.core.UpdateInfo
import com.relayon.app.core.UpdateState
import com.relayon.app.core.Updater
import com.relayon.app.core.Sims
import com.relayon.app.relay.SmsDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.relayon.app.RelayonApp
import com.relayon.app.core.DeviceHealth
import com.relayon.app.core.SmsParser
import com.relayon.app.core.SystemChecks
import com.relayon.app.data.AlertKind
import com.relayon.app.data.AlertWithDeliveries
import com.relayon.app.data.BankRule
import com.relayon.app.data.Settings
import com.relayon.app.relay.Messages
import com.relayon.app.relay.RelayEngine
import com.relayon.app.relay.TelegramApi
import com.relayon.app.relay.TgChat
import com.relayon.app.relay.TgResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random

data class Today(val payments: Int, val total: Double, val waiting: Int, val failed: Int)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as RelayonApp
    private val repo = app.settings
    private val engine = RelayEngine(application)

    val settings: StateFlow<Settings?> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val alerts: StateFlow<List<AlertWithDeliveries>> =
        app.db.alerts().observeRecent(500).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val today: StateFlow<Today> = alerts.map { list ->
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val credits = list.filter { it.alert.receivedAt >= start && it.alert.kind == AlertKind.CREDIT && !it.alert.isTest }
        Today(
            payments = credits.size,
            total = credits.sumOf { SmsParser.amountValue(it.alert.amount) },
            waiting = list.count { it.overall == com.relayon.app.data.DeliveryStatus.PENDING },
            failed = list.count { it.overall == com.relayon.app.data.DeliveryStatus.FAILED },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Today(0, 0.0, 0, 0))

    val online: StateFlow<Boolean> = SystemChecks.onlineFlow(application)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SystemChecks.isOnline(application))

    private val _health = MutableStateFlow(SystemChecks.health(application))
    val health: StateFlow<DeviceHealth> = _health.asStateFlow()

    private val _toasts = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toasts: SharedFlow<String> = _toasts

    private val _sims = MutableStateFlow(Sims.list(application))
    val sims: StateFlow<List<SimInfo>> = _sims.asStateFlow()

    fun refreshHealth() {
        _health.value = SystemChecks.health(getApplication())
        _sims.value = Sims.list(getApplication())
        // Back from Android's "Install unknown apps" screen: carry on with the update.
        (Updater.state.value as? UpdateState.NeedsPermission)?.let { if (Updater.canInstall(getApplication())) startUpdate(it.info) }
        viewModelScope.launch { engine.requeueUnfinished() }
    }

    private fun toast(msg: String) { _toasts.tryEmit(msg) }

    // --- Settings -----------------------------------------------------------------------------

    // --- In-app updates -----------------------------------------------------------------------

    val update: StateFlow<UpdateState> = Updater.state

    /** Silent check on app open; [manual] also reports "You're up to date" and errors. */
    fun checkForUpdate(manual: Boolean = false) = viewModelScope.launch {
        val current = Updater.state.value
        if (current is UpdateState.Downloading || current is UpdateState.Installing) return@launch
        if (manual) Updater.set(UpdateState.Checking)
        runCatching { Updater.fetchLatest() }
            .onSuccess { info ->
                Updater.set(if (info != null) UpdateState.Available(info) else if (manual) UpdateState.UpToDate else UpdateState.Idle)
                if (info == null && manual) toast(tr("Relayon is up to date"))
            }
            .onFailure {
                Updater.set(UpdateState.Idle)
                if (manual) toast(tr("Couldn't check for updates. Check the internet and try again."))
            }
    }

    fun dismissUpdate() { if (Updater.state.value !is UpdateState.Downloading) Updater.set(UpdateState.Idle) }

    /** Download → verify → hand to Android's installer. Asks for "Install unknown apps" the first time. */
    fun startUpdate(info: UpdateInfo) = viewModelScope.launch {
        val app = getApplication<Application>()
        if (!Updater.canInstall(app)) {
            Updater.set(UpdateState.NeedsPermission(info))
            return@launch
        }
        Updater.set(UpdateState.Downloading(info, 0f))
        runCatching {
            Updater.download(app, info) { p -> Updater.set(UpdateState.Downloading(info, p)) }
        }.onSuccess { file ->
            Updater.set(UpdateState.Installing(info))
            runCatching { Updater.install(app, file) }.onFailure { Updater.set(UpdateState.Failed(info, it.message ?: "Install failed")) }
        }.onFailure {
            Updater.set(UpdateState.Failed(info, it.message ?: tr("Download failed. Check the internet and try again.")))
        }
    }

    fun markVersionSeen() = viewModelScope.launch { repo.setLastSeenVersion(com.relayon.app.BuildConfig.VERSION_CODE) }

    fun setForwardUnclear(v: Boolean) = viewModelScope.launch { repo.setForwardUnclear(v) }
    fun setDailySummary(v: Boolean) = viewModelScope.launch { repo.setDailySummary(v) }
    fun setSummaryHour(v: Int) = viewModelScope.launch {
        repo.setSummaryHour(v)
        // A new time takes effect today, even if today's summary already went out at the old time.
        repo.setLastSummaryDay("")
    }

    // --- SMS gateway --------------------------------------------------------------------------

    val gatewayConfig: StateFlow<com.relayon.app.gateway.GatewayConfig?> =
        com.relayon.app.gateway.Gateway.store(application).config.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val gatewayStatus = com.relayon.app.gateway.Gateway.status

    /** Set when a pairing QR was opened from outside the app; the gateway page offers to link. */
    val pendingPairing = MutableStateFlow<Pair<String, String>?>(null)

    suspend fun pairGateway(server: String, code: String): String? {
        val err = com.relayon.app.gateway.Gateway.pair(getApplication(), server, code)
        if (err == null) {
            pendingPairing.value = null
            toast(tr("Linked. This phone now sends your business messages."))
        }
        return err
    }

    fun unlinkGateway() = viewModelScope.launch {
        com.relayon.app.gateway.Gateway.unlink(getApplication())
        toast(tr("Phone unlinked"))
    }

    fun setSharePayments(v: Boolean) = viewModelScope.launch {
        com.relayon.app.gateway.Gateway.store(getApplication()).setSharePayments(v)
    }

    fun setGatewayPaused(v: Boolean) = viewModelScope.launch {
        com.relayon.app.gateway.Gateway.store(getApplication()).setPausedLocally(v)
        com.relayon.app.gateway.GatewayService.instance?.nudge()
    }

    fun setSmsSummary(v: Boolean) = viewModelScope.launch { repo.setSmsSummary(v) }
    fun setSendSim(id: Int) = viewModelScope.launch { repo.setSendSimId(id) }
    fun setWatchSim(id: Int) = viewModelScope.launch { repo.setWatchSimId(id) }
    fun setLanguage(code: String) = viewModelScope.launch { repo.setLanguage(code) }
    fun setDayMode(v: Boolean) = viewModelScope.launch { repo.setDayMode(v) }

    /**
     * Sends a short test SMS from one SIM to the first staff number and waits for the network's answer,
     * so the owner can see immediately which SIM works.
     */
    fun sendTestSms(sim: SimInfo) = viewModelScope.launch {
        val app = getApplication<Application>()
        val to = repo.current().recipients.firstOrNull()
        if (to == null) { toast(tr("Add a staff number first")); return@launch }
        val action = app.packageName + ".TEST_SMS_SENT." + System.nanoTime()
        val result = withTimeoutOrNull(30_000) {
            suspendCancellableCoroutine { cont ->
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(c: Context, i: Intent) {
                        runCatching { app.unregisterReceiver(this) }
                        if (cont.isActive) cont.resume(resultCode to i.getIntExtra("errorCode", 0))
                    }
                }
                ContextCompat.registerReceiver(app, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
                cont.invokeOnCancellation { runCatching { app.unregisterReceiver(receiver) } }
                val sent = PendingIntent.getBroadcast(
                    app, 0, Intent(action).setPackage(app.packageName),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
                )
                try {
                    SmsDispatcher.manager(app, sim.subscriptionId).sendTextMessage(
                        to, null, "Relayon test from SIM ${sim.slot} (${sim.carrier}). Forwarding from this SIM works.", sent, null,
                    )
                } catch (e: Exception) {
                    runCatching { app.unregisterReceiver(receiver) }
                    if (cont.isActive) cont.resume(-2 to 0)
                }
            }
        }
        toast(
            when {
                result == null -> "SIM ${sim.slot}: no answer from the network yet"
                result.first == Activity.RESULT_OK -> "SIM ${sim.slot}: test SMS sent to $to ✓"
                result.first == -2 -> "SIM ${sim.slot}: could not send"
                else -> "SIM ${sim.slot}: " + Sims.describeSendError(result.first, result.second).first
            },
        )
    }

    fun setRecipients(list: List<String>) = viewModelScope.launch { repo.setRecipients(list) }
    fun setSmsEnabled(v: Boolean) = viewModelScope.launch { repo.setSmsEnabled(v) }
    fun setPrefixBankName(v: Boolean) = viewModelScope.launch { repo.setPrefixBankName(v) }
    fun setTelegramEnabled(v: Boolean) = viewModelScope.launch { repo.setTelegramEnabled(v) }
    fun setIncomingOnly(v: Boolean) = viewModelScope.launch { repo.setIncomingOnly(v) }
    fun setWarnSuspicious(v: Boolean) = viewModelScope.launch { repo.setWarnSuspicious(v) }
    fun setHeartbeat(v: Boolean) = viewModelScope.launch { repo.setHeartbeat(v) }
    fun setBanks(v: List<BankRule>) = viewModelScope.launch { repo.setBanks(v) }
    fun finishOnboarding() = viewModelScope.launch { repo.setOnboarded(true) }

    fun setPin(pin: String?) = viewModelScope.launch {
        repo.setPin(pin)
        toast(if (pin == null) "PIN removed" else "PIN saved")
    }

    suspend fun checkPin(pin: String): Boolean = repo.checkPin(pin)

    // --- Telegram -----------------------------------------------------------------------------

    /** Verifies and saves the bot token. Returns an error message, or null on success. */
    suspend fun connectBot(token: String): String? {
        val clean = token.trim()
        if (!Regex("^\\d{6,}:[A-Za-z0-9_-]{30,}$").matches(clean)) return "That doesn't look like a bot token. Copy it again from @BotFather."
        return TelegramApi.getMe(clean).fold(
            onSuccess = { username -> repo.setBot(clean, username); null },
            onFailure = { it.message ?: "Could not check the token" },
        )
    }

    suspend fun findGroups(): Result<List<TgChat>> {
        val token = repo.current().botToken
        if (token.isBlank()) return Result.failure(IllegalStateException("Connect the bot first."))
        return TelegramApi.findGroups(token)
    }

    fun selectGroup(chat: TgChat) = viewModelScope.launch {
        repo.setChat(chat.id, chat.title)
        sendTelegramTest()
    }

    fun clearGroup() = viewModelScope.launch { repo.setChat("", "") }

    fun disconnectTelegram() = viewModelScope.launch {
        repo.setBot("", "")
        repo.setChat("", "")
    }

    suspend fun sendTelegramTest(): Boolean {
        val s = repo.current()
        if (!s.telegramReady) return false
        return when (val r = TelegramApi.send(s.botToken, s.chatId, Messages.CONNECTED)) {
            TgResult.Ok -> { toast("Test message sent to ${s.chatTitle}"); true }
            is TgResult.Migrated -> { repo.setChat(r.newChatId, s.chatTitle); sendTelegramTest() }
            is TgResult.Retry -> { toast(r.reason); false }
            is TgResult.Fatal -> { toast(r.reason); false }
        }
    }

    // --- Alerts -------------------------------------------------------------------------------

    fun retry(alertId: Long) = viewModelScope.launch {
        engine.retryAlert(alertId)
        toast("Retrying now")
    }

    /** Runs a realistic fake CBE payment through the full pipeline, marked TEST everywhere. */
    fun sendTestPayment() = viewModelScope.launch {
        val now = System.currentTimeMillis()
        val amount = Messages.money(Random.nextInt(2, 60) * 50.0)
        val ref = "FT" + SimpleDateFormat("yyDDD", Locale.US).format(Date(now)) + "TEST" + Random.nextInt(1000, 9999)
        val date = SimpleDateFormat("dd/MM/yyyy 'at' HH:mm:ss", Locale.US).format(Date(now))
        val body = "Dear Customer, your Account 1*********4821 has been Credited with ETB $amount from TEST CUSTOMER, " +
            "on $date with Ref No $ref. Your Current Balance is ETB 25,840.50. Thank you for Banking with CBE!"
        val id = engine.ingest("CBE", body, -1, now, isTest = true)
        if (id == null) {
            toast("Turn on Commercial Bank of Ethiopia in Banks to run the test")
        } else {
            engine.dispatchAlert(id)
            toast("Test payment sent")
        }
    }
}
