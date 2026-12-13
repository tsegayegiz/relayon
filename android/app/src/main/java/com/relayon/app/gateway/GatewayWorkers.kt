package com.relayon.app.gateway

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.relayon.app.RelayonApp
import com.relayon.app.core.Sims
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** The radio's answer for each gateway SMS part (sent) and the network's delivery report. */
class GatewaySmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val jobId = intent.getStringExtra(GatewayService.EXTRA_JOB) ?: return
        val part = intent.getIntExtra(GatewayService.EXTRA_PART, 0)
        val parts = intent.getIntExtra(GatewayService.EXTRA_PARTS, 1)
        val kind = intent.getStringExtra("kind") ?: "sent"
        val code = resultCode
        val modemCode = intent.getIntExtra("errorCode", 0)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val dao = (context.applicationContext as RelayonApp).db.gateway()
                val job = dao.jobs(listOf(jobId)).firstOrNull() ?: return@launch
                when {
                    kind == "delivered" -> {
                        if (job.status == "sent") {
                            dao.setStatus(jobId, "delivered", null, null)
                            Gateway.reportStatus(context, jobId, "delivered")
                        }
                    }
                    code == Activity.RESULT_OK -> {
                        if (part == parts - 1 && job.status == "sending") {
                            dao.setStatus(jobId, "sent", null, System.currentTimeMillis())
                            Gateway.reportStatus(context, jobId, "sent")
                        }
                    }
                    job.status == "sending" -> {
                        val reason = Sims.describeSendError(code, modemCode).first
                        dao.setStatus(jobId, "failed", reason, null)
                        Gateway.reportStatus(context, jobId, "failed", reason)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * Every 15 minutes: restarts the gateway if Android stopped it, and delivers waiting reports over
 * plain HTTPS in case the live connection can't be made on this network.
 */
class GatewayWatchdog(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val cfg = Gateway.store(applicationContext).current()
        if (!cfg.linked) return Result.success()
        if (GatewayService.instance == null) Gateway.start(applicationContext)

        val dao = (applicationContext as RelayonApp).db.gateway()
        val events = dao.outbox(200)
        if (events.isEmpty()) return Result.success()
        val body = JSONObject().put("events", JSONArray(events.map { JSONObject(it.json) })).toString()
        return runCatching {
            val req = Request.Builder()
                .url(cfg.server + "/device/v1/events")
                .header("Authorization", "Bearer ${cfg.token}")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            Gateway.http.newCall(req).execute().use { res ->
                if (res.code == 401) {
                    Gateway.unlink(applicationContext)
                    return Result.success()
                }
                if (!res.isSuccessful) return Result.retry()
                val replies = JSONObject(res.body?.string() ?: "{}").optJSONArray("replies") ?: JSONArray()
                for (i in 0 until replies.length()) {
                    val r = replies.getJSONObject(i)
                    if (r.optString("t") == "ack") dao.ack(r.optString("eid"))
                }
            }
            Result.success()
        }.getOrElse { Result.retry() }
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<GatewayWatchdog>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("gateway-watchdog", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
