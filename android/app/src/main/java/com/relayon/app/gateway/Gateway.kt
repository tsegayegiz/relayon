package com.relayon.app.gateway

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import com.relayon.app.RelayonApp
import com.relayon.app.data.GatewayEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class GatewayLink { NOT_LINKED, CONNECTING, ONLINE, OFFLINE }

data class GatewayStatus(
    val link: GatewayLink = GatewayLink.NOT_LINKED,
    val detail: String? = null,
    val sentToday: Int = 0,
    val pending: Int = 0,
)

/**
 * SMS gateway mode: this phone sends a business's messages (reminders, API sends) from its own SIM.
 * The Relayon server hands it jobs over a live connection; the phone sends them with safe spacing
 * and reports back. The bank-payment forwarder is completely independent of this.
 */
object Gateway {
    private val _status = MutableStateFlow(GatewayStatus())
    val status: StateFlow<GatewayStatus> = _status.asStateFlow()

    internal fun update(f: (GatewayStatus) -> GatewayStatus) {
        _status.value = f(_status.value)
    }

    internal val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .pingInterval(25, TimeUnit.SECONDS) // keeps the live connection alive through mobile networks
            .build()
    }

    fun store(context: Context) = GatewayStore(context.applicationContext)

    fun start(context: Context) {
        val intent = Intent(context, GatewayService::class.java)
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, GatewayService::class.java))
    }

    /** Same rule as the server: Ethiopian numbers become +251…, others keep their + form. */
    fun normalizePhone(input: String): String? {
        val d = input.filter { it.isDigit() || it == '+' }
        return when {
            Regex("^0[79]\\d{8}$").matches(d) -> "+251" + d.drop(1)
            Regex("^[79]\\d{8}$").matches(d) -> "+251$d"
            Regex("^251[79]\\d{8}$").matches(d) -> "+$d"
            Regex("^\\+\\d{8,15}$").matches(d) -> d
            else -> null
        }
    }

    /** Reads a pairing QR (relayon://pair?server=…&code=…). */
    fun parsePairingUri(text: String): Pair<String, String>? {
        val uri = runCatching { android.net.Uri.parse(text.trim()) }.getOrNull() ?: return null
        if (uri.scheme != "relayon" || uri.host != "pair") return null
        val server = uri.getQueryParameter("server") ?: return null
        val code = uri.getQueryParameter("code") ?: return null
        return server to code
    }

    /** Exchanges a pairing code for this phone's own token, then starts the gateway. Returns an error message or null. */
    suspend fun pair(context: Context, server: String, code: String): String? = withContext(Dispatchers.IO) {
        val base = server.trim().trimEnd('/')
        if (!base.startsWith("https://") && !base.startsWith("http://")) return@withContext "The server address must start with https://"
        val body = JSONObject()
            .put("code", code.trim().uppercase())
            .put("name", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".take(60))
            .put("model", Build.MODEL)
            .toString()
            .toRequestBody("application/json".toMediaType())
        try {
            http.newCall(Request.Builder().url("$base/device/v1/pair").post(body).build()).execute().use { res ->
                val json = runCatching { JSONObject(res.body?.string() ?: "{}") }.getOrDefault(JSONObject())
                if (!res.isSuccessful) {
                    return@withContext json.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() } ?: "Linking failed (${res.code})"
                }
                store(context).link(base, json.getString("token"), json.getString("deviceId"), json.optString("account"))
            }
            (context.applicationContext as RelayonApp).db.gateway().apply { clearJobs(); clearOutbox() }
            start(context)
            null
        } catch (e: Exception) {
            "Couldn't reach the server. Check the internet and try again."
        }
    }

    suspend fun unlink(context: Context) {
        stop(context)
        store(context).unlink()
        (context.applicationContext as RelayonApp).db.gateway().apply { clearJobs(); clearOutbox() }
        update { GatewayStatus() }
    }

    /** Queues a report for the server; it stays until the server acknowledges it. */
    internal suspend fun report(context: Context, event: JSONObject) {
        val eid = UUID.randomUUID().toString().take(18)
        event.put("eid", eid)
        (context.applicationContext as RelayonApp).db.gateway().queueEvent(GatewayEvent(eid, event.toString()))
        GatewayService.instance?.flushSoon()
    }

    internal suspend fun reportStatus(context: Context, jobId: String, status: String, error: String? = null) =
        report(
            context,
            JSONObject().put("t", "status").put("id", jobId).put("status", status).put("at", Instant.now().toString())
                .apply { if (error != null) put("error", error.take(300)) },
        )

    /**
     * Payment confirmation: a real bank payment this phone received, sent to the business's dashboard
     * so its website can confirm orders. Only the amount, payer, reference, account digits and time
     * are sent (never the balance or the full SMS), and only when the owner switched it on.
     */
    suspend fun reportPayment(context: Context, alert: com.relayon.app.data.AlertEntity) {
        val cfg = store(context).current()
        if (!cfg.linked || !cfg.sharePayments || alert.amount == null) return
        report(
            context,
            JSONObject()
                .put("t", "payment")
                .put("bank", com.relayon.app.core.BankCatalog.shortName(alert.bankName))
                .put("amount", alert.amount)
                .put("fingerprint", alert.fingerprint.take(64))
                .put("at", Instant.ofEpochMilli(alert.receivedAt).toString())
                .put("test", alert.isTest)
                .apply {
                    alert.payer?.let { put("payerName", it.take(80)) }
                    alert.payerPhone?.let { put("payerPhone", it.take(20)) }
                    // CBE's newer SMS has no FT number; its receipt-link code identifies the payment instead.
                    (alert.reference ?: com.relayon.app.core.SmsParser.parse(alert.body).receiptCode)?.let { put("reference", it.take(40)) }
                    alert.account?.let { put("account", it.take(8)) }
                },
        )
    }

    /**
     * A customer's reply. Only replies from numbers this phone messaged in the last 14 days are passed
     * to the business, so personal SMS stay private.
     */
    suspend fun onIncomingSms(context: Context, sender: String, body: String, at: Long) {
        val cfg = store(context).current()
        if (!cfg.linked) return
        val phone = normalizePhone(sender) ?: return
        val dao = (context.applicationContext as RelayonApp).db.gateway()
        if (dao.messagedSince(phone, System.currentTimeMillis() - 14L * 24 * 60 * 60 * 1000) == 0) return
        report(context, JSONObject().put("t", "inbound").put("from", phone).put("body", body.take(2000)).put("at", Instant.ofEpochMilli(at).toString()))
    }
}
