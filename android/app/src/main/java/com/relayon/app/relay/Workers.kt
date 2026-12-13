package com.relayon.app.relay

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.relayon.app.RelayonApp
import com.relayon.app.core.SmsParser
import com.relayon.app.data.Channel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Delivers (or retries) one forward. Telegram jobs wait for internet automatically; WorkManager
 * keeps these jobs across reboots and app restarts, so a failed send is never forgotten.
 */
class DeliveryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val id = inputData.getLong(KEY_ID, -1)
        if (id < 0) return Result.success()
        val done = RelayEngine(applicationContext).dispatch(id)
        return if (done) Result.success() else Result.retry()
    }

    companion object {
        private const val KEY_ID = "delivery_id"

        fun schedule(context: Context, deliveryId: Long, channel: Channel, delaySeconds: Long, replace: Boolean) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (channel == Channel.TELEGRAM) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED)
                .build()
            val request = OneTimeWorkRequestBuilder<DeliveryWorker>()
                .setInputData(workDataOf(KEY_ID to deliveryId))
                .setConstraints(constraints)
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .addTag("delivery")
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "delivery-$deliveryId",
                if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
}

/**
 * Runs every 15 minutes: re-arms anything unfinished, sends the daily "I'm running" message,
 * and deletes history older than 90 days.
 */
class SweepWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as RelayonApp
        val engine = RelayEngine(applicationContext)
        engine.requeueUnfinished()
        app.db.alerts().deleteOlderThan(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(90))

        val s = app.settings.current()
        val now = Calendar.getInstance()
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now.time)
        if (s.heartbeatEnabled && s.telegramReady && s.lastHeartbeatDay != today && now.get(Calendar.HOUR_OF_DAY) >= 8) {
            val (count, total) = todaysTotals(app)
            val text = Messages.heartbeat(count, total, app.db.alerts().pendingCount(), batteryPercent())
            if (TelegramApi.send(s.botToken, s.chatId, text) == TgResult.Ok) app.settings.setLastHeartbeatDay(today)
        }
        if (s.dailySummary && s.lastSummaryDay != today && now.get(Calendar.HOUR_OF_DAY) >= s.summaryHour) {
            sendDailySummary(app, s, today)
        }
        return Result.success()
    }

    /** End-of-day summary: one SMS to each staff number and a Telegram post. Sent once per day. */
    private suspend fun sendDailySummary(app: RelayonApp, s: com.relayon.app.data.Settings, today: String) {
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val payments = app.db.alerts().creditsSince(start)
        val now = System.currentTimeMillis()
        if (s.smsEnabled && s.recipients.isNotEmpty()) {
            val text = Messages.dailySummarySms(now, payments)
            val sim = SmsDispatcher.pickSim(applicationContext, s.sendSimId, -1)
            s.recipients.forEach { to ->
                runCatching { SmsDispatcher.manager(applicationContext, sim).sendTextMessage(to, null, text, null, null) }
            }
        }
        if (s.telegramReady) TelegramApi.send(s.botToken, s.chatId, Messages.dailySummaryTelegram(now, payments))
        app.settings.setLastSummaryDay(today)
    }

    private fun batteryPercent(): Int? {
        val i = applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        return if (level >= 0 && scale > 0) level * 100 / scale else null
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SweepWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("sweep", ExistingPeriodicWorkPolicy.KEEP, request)
        }

        suspend fun todaysTotals(app: RelayonApp): Pair<Int, Double> {
            val start = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val amounts = app.db.alerts().creditAmountsSince(start)
            return amounts.size to amounts.sumOf { SmsParser.amountValue(it) }
        }
    }
}

/** Once a day: looks for a new Relayon version on GitHub and posts a notification. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val info = runCatching { com.relayon.app.core.Updater.fetchLatest() }.getOrElse { return Result.retry() }
        if (info != null) com.relayon.app.core.Notifier.update(applicationContext, info.versionName)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("update-check", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

/** Sends a one-off status message to the Telegram group once internet is available. */
class NoticeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val s = (applicationContext as RelayonApp).settings.current()
        if (!s.telegramReady) return Result.success()
        return when (TelegramApi.send(s.botToken, s.chatId, inputData.getString(KEY_TEXT) ?: return Result.success())) {
            TgResult.Ok, is TgResult.Fatal, is TgResult.Migrated -> Result.success()
            is TgResult.Retry -> if (runAttemptCount < 5) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val KEY_TEXT = "text"

        fun send(context: Context, text: String) {
            val request = OneTimeWorkRequestBuilder<NoticeWorker>()
                .setInputData(workDataOf(KEY_TEXT to text))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("notice-" + Date().time / 60_000, ExistingWorkPolicy.KEEP, request)
        }
    }
}
