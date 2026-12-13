package com.relayon.app.gateway

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.relayon.app.BuildConfig
import com.relayon.app.R
import com.relayon.app.RelayonApp
import com.relayon.app.core.Sims
import com.relayon.app.data.GatewayJob
import com.relayon.app.relay.SmsDispatcher
import com.relayon.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.Calendar
import kotlin.random.Random

/**
 * Keeps the gateway running in the background (shown as a quiet ongoing notification, as Android
 * requires): one live connection to the Relayon server, and one sender that sends due messages
 * one at a time, 8–12 seconds apart, within the phone's daily limit.
 */
class GatewayService : Service() {

    companion object {
        private const val TAG = "Gateway"
        private const val CHANNEL = "gateway"
        private const val NOTIFICATION_ID = 2001
        const val EXTRA_JOB = "job_id"
        const val EXTRA_PART = "part"
        const val EXTRA_PARTS = "parts"

        @Volatile var instance: GatewayService? = null
            private set
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val app get() = applicationContext as RelayonApp
    private val dao get() = app.db.gateway()
    private val store by lazy { GatewayStore(applicationContext) }

    @Volatile private var socket: WebSocket? = null
    @Volatile private var online = false
    private var connectJob: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED) // new jobs or resumed: check the queue now
    private val flush = Channel<Unit>(Channel.CONFLATED)
    private var backoff = 2_000L

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!online) reconnectNow()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        createChannel()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), type)
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(networkCallback)

        scope.launch { recoverInterrupted() }
        scope.launch { senderLoop() }
        scope.launch { flushLoop() }
        scope.launch { pullLoop() }
        reconnectNow()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        instance = null
        runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networkCallback) }
        socket?.close(1000, "stopped")
        scope.cancel()
        Gateway.update { it.copy(link = if (it.link == GatewayLink.NOT_LINKED) it.link else GatewayLink.OFFLINE, detail = null) }
        super.onDestroy()
    }

    fun flushSoon() {
        flush.trySend(Unit)
    }

    /** Re-checks the queue now (after pause/resume). */
    fun nudge() {
        wake.trySend(Unit)
    }

    // --- Connection ------------------------------------------------------------------------------

    private fun reconnectNow() {
        connectJob?.cancel()
        connectJob = scope.launch { connect() }
    }

    private suspend fun connect() {
        val cfg = store.current()
        if (!cfg.linked) {
            Gateway.update { GatewayStatus() }
            stopSelf()
            return
        }
        socket?.cancel()
        Gateway.update { it.copy(link = GatewayLink.CONNECTING, detail = null) }
        val url = cfg.server.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + "/device/v1/ws"
        val request = Request.Builder().url(url).header("Authorization", "Bearer ${cfg.token}").build()
        socket = Gateway.http.newWebSocket(request, listener)
    }

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            online = true
            backoff = 2_000L
            Gateway.update { it.copy(link = GatewayLink.ONLINE, detail = null) }
            webSocket.send(hello().toString())
            flushSoon()
            refreshNotification()
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            scope.launch { runCatching { handle(JSONObject(text)) }.onFailure { Log.w(TAG, "bad message", it) } }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = onDown(code, reason)

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
            onDown(response?.code ?: 0, t.message ?: "")
    }

    private fun onDown(code: Int, reason: String) {
        online = false
        if (code == 4401 || code == 401) {
            // The business unlinked this phone in the dashboard.
            scope.launch {
                Gateway.unlink(applicationContext)
                Gateway.update { GatewayStatus(detail = "This phone was unlinked from the dashboard.") }
            }
            return
        }
        Gateway.update { it.copy(link = GatewayLink.OFFLINE, detail = if (reason.isBlank()) null else "No connection to the server") }
        refreshNotification()
        val wait = backoff
        backoff = (backoff * 2).coerceAtMost(60_000L)
        connectJob?.cancel()
        connectJob = scope.launch {
            delay(wait + Random.nextLong(0, 1_000))
            connect()
        }
    }

    private fun hello(): JSONObject {
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let {
            val level = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) level * 100 / scale else null
        }
        val sims = JSONArray(Sims.list(this).map { JSONObject().put("slot", it.slot).put("carrier", it.carrier) })
        return JSONObject().put("t", "hello").put("appVersion", BuildConfig.VERSION_NAME).put("model", Build.MODEL).put("sims", sims)
            .apply { battery?.let { put("battery", it) } }
    }

    /** Messages from the server. */
    private suspend fun handle(msg: JSONObject) {
        when (msg.optString("t")) {
            "jobs" -> {
                if (msg.has("paused") || msg.has("dailyCap")) {
                    store.setServerConfig(msg.optBoolean("paused"), msg.optInt("dailyCap", 300))
                }
                val arr = msg.optJSONArray("jobs") ?: JSONArray()
                val jobs = List(arr.length()) { i ->
                    val j = arr.getJSONObject(i)
                    GatewayJob(
                        id = j.getString("id"),
                        toPhone = j.getString("to"),
                        body = j.getString("body"),
                        sendAt = runCatching { Instant.parse(j.getString("sendAt")).toEpochMilli() }.getOrDefault(System.currentTimeMillis()),
                    )
                }
                if (jobs.isNotEmpty()) {
                    dao.insertJobs(jobs)
                    // Jobs this phone already finished (the report was lost): tell the server again instead of re-sending.
                    dao.jobs(jobs.map { it.id }).filter { it.status in setOf("sent", "delivered", "failed", "cancelled") }.forEach {
                        Gateway.reportStatus(applicationContext, it.id, if (it.status == "cancelled") "failed" else it.status, it.error)
                    }
                    wake.trySend(Unit)
                }
            }
            "cancel" -> {
                val ids = msg.optJSONArray("ids") ?: JSONArray()
                dao.cancel(List(ids.length()) { ids.getString(it) })
            }
            "config" -> {
                store.setServerConfig(msg.optBoolean("paused"), msg.optInt("dailyCap", 300))
                wake.trySend(Unit)
            }
            "ack" -> dao.ack(msg.optString("eid"))
        }
        refreshCounts()
    }

    /** Sends queued reports (status, replies) whenever connected, until each is acknowledged. */
    private suspend fun flushLoop() {
        while (scope.isActive) {
            withTimeoutOrNull(30_000) { flush.receive() }
            val s = socket
            if (!online || s == null) continue
            for (ev in dao.outbox(100)) s.send(ev.json)
        }
    }

    /** Asks for work every few minutes in case a push was missed. */
    private suspend fun pullLoop() {
        while (scope.isActive) {
            delay(5 * 60_000L)
            if (online) socket?.send(JSONObject().put("t", "pull").toString())
        }
    }

    // --- Sending -----------------------------------------------------------------------------------

    /** Jobs left "sending" by a crash or restart: reported failed rather than risking a double send. */
    private suspend fun recoverInterrupted() {
        for (j in dao.stuckSending(System.currentTimeMillis() - 2 * 60_000L)) {
            dao.setStatus(j.id, "failed", "Interrupted while sending (phone restarted)", null)
            Gateway.reportStatus(applicationContext, j.id, "failed", "Interrupted while sending (phone restarted)")
        }
        dao.deleteOld(System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000)
        refreshCounts()
    }

    private fun startOfToday(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private suspend fun senderLoop() {
        while (scope.isActive) {
            val cfg = store.current()
            if (!cfg.linked) {
                stopSelf()
                return
            }
            if (cfg.paused || dao.sentSince(startOfToday()) >= cfg.dailyCap) {
                withTimeoutOrNull(60_000) { wake.receive() }
                continue
            }
            val job = dao.nextDue(System.currentTimeMillis())
            if (job == null) {
                val next = dao.nextSendAt()
                val wait = if (next == null) 5 * 60_000L else (next - System.currentTimeMillis()).coerceIn(1_000L, 5 * 60_000L)
                withTimeoutOrNull(wait) { wake.receive() }
                continue
            }
            if (dao.claim(job.id) != 1) continue
            val error = sendSms(job)
            if (error != null) {
                dao.setStatus(job.id, "failed", error, null)
                Gateway.reportStatus(applicationContext, job.id, "failed", error)
            }
            refreshCounts()
            // Human-like spacing protects the SIM from being flagged for bulk sending.
            delay(8_000L + Random.nextLong(0, 4_000L))
        }
    }

    /** Hands one message to the radio; the result arrives in GatewaySmsReceiver. Returns an error, or null. */
    private suspend fun sendSms(job: GatewayJob): String? {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return "Permission to send SMS is off on the phone"
        }
        return try {
            val simChoice = app.settings.current().sendSimId
            val sms = SmsDispatcher.manager(this, SmsDispatcher.pickSim(this, simChoice, -1))
            val parts = sms.divideMessage(job.body)
            fun intent(kind: String, i: Int): PendingIntent = PendingIntent.getBroadcast(
                this, 0,
                Intent(this, GatewaySmsReceiver::class.java)
                    .setData(Uri.parse("relayon://gateway/$kind/${job.id}/$i"))
                    .putExtra(EXTRA_JOB, job.id).putExtra(EXTRA_PART, i).putExtra(EXTRA_PARTS, parts.size).putExtra("kind", kind),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
            )
            val sent = ArrayList(parts.indices.map { intent("sent", it) })
            // Delivery report only on the last part: "delivered" means the whole message arrived.
            val delivered = ArrayList(parts.indices.map { if (it == parts.size - 1) intent("delivered", it) else null })
            if (parts.size == 1) sms.sendTextMessage(job.toPhone, null, parts[0], sent[0], delivered[0])
            else sms.sendMultipartTextMessage(job.toPhone, null, parts, sent, delivered)
            null
        } catch (e: Exception) {
            e.message ?: "Could not send"
        }
    }

    // --- Notification --------------------------------------------------------------------------

    private suspend fun refreshCounts() {
        val sent = dao.sentSince(startOfToday())
        val pending = dao.pendingCount()
        Gateway.update { it.copy(sentToday = sent, pending = pending) }
        refreshNotification()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "SMS gateway", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while Relayon sends your business messages"
                setShowBadge(false)
            },
        )
    }

    private fun notification(): Notification {
        val s = Gateway.status.value
        val state = when (s.link) {
            GatewayLink.ONLINE -> "Online"
            GatewayLink.CONNECTING -> "Connecting…"
            GatewayLink.OFFLINE -> "Offline, will retry"
            GatewayLink.NOT_LINKED -> "Not linked"
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("SMS gateway · $state")
            .setContentText("${s.sentToday} sent today" + if (s.pending > 0) " · ${s.pending} waiting" else "")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    private fun refreshNotification() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT < 33) {
            runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification()) }
        }
    }
}
