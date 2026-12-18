package com.relayon.app.relay

import android.content.Context
import android.util.Log
import com.relayon.app.RelayonApp
import com.relayon.app.core.BankCatalog
import com.relayon.app.core.Notifier
import com.relayon.app.core.SmsParser
import com.relayon.app.data.AlertEntity
import com.relayon.app.data.AlertKind
import com.relayon.app.data.Channel
import com.relayon.app.data.DeliveryEntity
import com.relayon.app.data.DeliveryStatus

/**
 * The heart of Relayon: decides what to do with an incoming SMS, saves it first (so nothing is
 * lost if the phone dies), then sends it on. Every send goes through [dispatch], which claims the
 * delivery in the database so retries can never double-send.
 */
class RelayEngine(private val context: Context) {

    private val app get() = context.applicationContext as RelayonApp
    private val dao get() = app.db.alerts()
    private val settingsRepo get() = app.settings

    companion object {
        private const val TAG = "RelayEngine"
        const val MAX_SMS_ATTEMPTS = 3
        const val MAX_TELEGRAM_ATTEMPTS = 10
        /** A delivery stuck in SENDING longer than this was interrupted and may be retried. */
        const val STALE_MS = 2 * 60_000L

        fun maxAttempts(channel: Channel) = if (channel == Channel.SMS) MAX_SMS_ATTEMPTS else MAX_TELEGRAM_ATTEMPTS
    }

    /** Returns the new alert id, or null when the message is ignored or a duplicate. */
    suspend fun ingest(sender: String, body: String, subscriptionId: Int, receivedAt: Long, isTest: Boolean = false): Long? {
        val s = settingsRepo.current()

        // Only watch the SIM the owner chose. Some phones don't say which SIM a message came in on;
        // then it is processed anyway, because losing a payment is worse than an extra check.
        if (!isTest && s.watchSimId >= 0 && subscriptionId >= 0 && subscriptionId != s.watchSimId) return null

        val bank = BankCatalog.match(sender, s.banks)

        if (bank == null) {
            // Messages from anyone but a bank are never forwarded. A payment-looking SMS from a normal
            // phone number (the classic fake-payment scam) only raises a warning on this phone.
            if (!(s.warnSuspicious && BankCatalog.looksLikePhoneNumber(sender) && SmsParser.looksLikeTransaction(body))) return null
            val parsed = SmsParser.parse(body)
            val alert = AlertEntity(
                sender = sender, bankName = "Unknown sender", body = body, kind = AlertKind.SUSPICIOUS,
                amount = parsed.amount, payer = null, reference = null, receivedAt = receivedAt,
                subscriptionId = subscriptionId, fingerprint = SmsParser.fingerprint(sender, body, null), isTest = isTest,
            )
            return save(alert, emptyList())?.also { Notifier.suspicious(context, sender) }
        }

        val parsed = SmsParser.parse(body)
        // Airtime, bonuses, cancellations, balance checks, promotions and one-time codes are not payments.
        if (parsed.ignore) return null
        if (s.incomingOnly && parsed.kind == AlertKind.DEBIT) return null

        val alert = AlertEntity(
            sender = sender, bankName = bank.name, body = body, kind = parsed.kind,
            amount = parsed.amount, payer = parsed.payer, reference = parsed.reference, receivedAt = receivedAt,
            subscriptionId = subscriptionId, fingerprint = SmsParser.fingerprint(sender, body, parsed.receiptCode), isTest = isTest,
            payerPhone = parsed.payerPhone, account = parsed.account,
        )
        // Only money received goes to staff. A bank message whose direction can't be read is kept in
        // Activity ("Not forwarded") unless the owner chose to forward unclear messages too.
        val forward = when (parsed.kind) {
            AlertKind.CREDIT -> true
            AlertKind.DEBIT -> !s.incomingOnly
            else -> s.forwardUnclear
        }
        val deliveries = if (!forward) emptyList() else buildList {
            if (s.smsEnabled) s.recipients.forEach { add(Channel.SMS to it) }
            if (s.telegramReady) add(Channel.TELEGRAM to s.chatId)
        }
        val id = save(alert, deliveries)
        // Payment confirmation for the business's website (only when switched on in SMS gateway).
        if (id != null && alert.kind == AlertKind.CREDIT) com.relayon.app.gateway.Gateway.reportPayment(context, alert)
        return id
    }

    private suspend fun save(alert: AlertEntity, targets: List<Pair<Channel, String>>): Long? {
        val id = dao.insertAlert(alert)
        if (id == -1L) {
            Log.i(TAG, "Duplicate message ignored")
            return null
        }
        if (targets.isNotEmpty()) {
            dao.insertDeliveries(targets.map { (ch, target) -> DeliveryEntity(alertId = id, channel = ch, target = target) })
        }
        return id
    }

    /** Sends every delivery of an alert now, and arms a background retry as a safety net. */
    suspend fun dispatchAlert(alertId: Long, fast: Boolean = false) {
        for (d in dao.deliveriesFor(alertId)) {
            // Safety net first: if the process is killed mid-send, WorkManager still finishes the job.
            DeliveryWorker.schedule(context, d.id, d.channel, delaySeconds = 45, replace = false)
            dispatch(d.id, fast)
        }
    }

    /** Attempts one delivery. Returns true when nothing more is needed for it right now. */
    suspend fun dispatch(deliveryId: Long, fast: Boolean = false): Boolean {
        val now = System.currentTimeMillis()
        val d = dao.getDelivery(deliveryId) ?: return true
        if (d.status == DeliveryStatus.SENT) return true
        if (d.status == DeliveryStatus.FAILED && d.attempts >= maxAttempts(d.channel)) return true
        if (dao.claim(deliveryId, now, now - STALE_MS) != 1) return true // someone else is sending it
        val alert = dao.getAlert(d.alertId) ?: return true
        val s = settingsRepo.current()

        return when (d.channel) {
            Channel.SMS -> {
                // Final status arrives in SmsSentReceiver once the network confirms each part.
                val text = Messages.staffText(alert, summary = s.smsSummary || d.useSummary, prefixBankName = s.prefixBankName, dayNumber = dayNumber(alert))
                val error = SmsDispatcher.send(context, d, alert, text, s.sendSimId)
                if (error != null) {
                    dao.setStatus(d.id, DeliveryStatus.FAILED, error)
                    DeliveryWorker.schedule(context, d.id, d.channel, delaySeconds = 60, replace = true)
                    false
                } else {
                    true
                }
            }
            Channel.TELEGRAM -> sendTelegram(d, alert, s.botToken, fast)
        }
    }

    private suspend fun sendTelegram(d: DeliveryEntity, alert: AlertEntity, token: String, fast: Boolean): Boolean {
        if (token.isBlank()) {
            dao.giveUp(d.id, "Telegram is not set up", MAX_TELEGRAM_ATTEMPTS)
            return true
        }
        return when (val r = TelegramApi.send(token, d.target, Messages.telegram(alert, dayNumber(alert)), fast)) {
            TgResult.Ok -> {
                dao.setStatus(d.id, DeliveryStatus.SENT, null)
                true
            }
            is TgResult.Migrated -> {
                // The group became a supergroup: remember the new id and resend straight away.
                val title = settingsRepo.current().chatTitle
                settingsRepo.setChat(r.newChatId, title)
                dao.migrateTelegramTarget(d.target, r.newChatId)
                dao.setStatus(d.id, DeliveryStatus.PENDING, null)
                dispatch(d.id, fast)
            }
            is TgResult.Retry -> {
                dao.setStatus(d.id, DeliveryStatus.FAILED, r.reason)
                val fresh = dao.getDelivery(d.id)
                if (fresh != null && fresh.attempts >= MAX_TELEGRAM_ATTEMPTS) {
                    Notifier.deliveryProblem(context, "Telegram: ${r.reason}. Open Relayon to retry.")
                }
                false
            }
            is TgResult.Fatal -> {
                dao.giveUp(d.id, r.reason, MAX_TELEGRAM_ATTEMPTS)
                Notifier.deliveryProblem(context, "Telegram: ${r.reason}. Check Telegram settings in Relayon.")
                true
            }
        }
    }

    /** This payment's number today ("#5 today"), counting only payments up to and including it. */
    private suspend fun dayNumber(alert: AlertEntity): Int? {
        if (alert.kind != AlertKind.CREDIT) return null
        val start = java.util.Calendar.getInstance().apply {
            timeInMillis = alert.receivedAt
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        return dao.creditCountBetween(start, alert.receivedAt, alert.isTest).takeIf { it > 0 }
    }

    /**
     * Called when an SMS part could not be sent. [rejectedByNetwork] means the SIM had signal but the
     * network refused the message - typically the full bank text being filtered - so the next attempt
     * switches to the short summary straight away.
     */
    suspend fun onSmsFailed(deliveryId: Long, reason: String, rejectedByNetwork: Boolean) {
        val d = dao.getDelivery(deliveryId) ?: return
        dao.setStatus(deliveryId, DeliveryStatus.FAILED, reason)
        if (rejectedByNetwork && !d.useSummary && !settingsRepo.current().smsSummary) {
            dao.switchToSummary(deliveryId)
            DeliveryWorker.schedule(context, deliveryId, Channel.SMS, delaySeconds = 3, replace = true)
            return
        }
        if (d.attempts < MAX_SMS_ATTEMPTS) {
            DeliveryWorker.schedule(context, deliveryId, Channel.SMS, delaySeconds = 60L * d.attempts, replace = true)
        } else {
            Notifier.deliveryProblem(context, "SMS to ${d.target}: $reason")
        }
    }

    /** Re-arms background work for everything not yet delivered (after reboot, update or app start). */
    suspend fun requeueUnfinished() {
        val now = System.currentTimeMillis()
        dao.unfinished(now - STALE_MS, MAX_SMS_ATTEMPTS).forEach { d ->
            if (d.status != DeliveryStatus.FAILED || d.attempts < maxAttempts(d.channel)) {
                DeliveryWorker.schedule(context, d.id, d.channel, delaySeconds = 5, replace = false)
            }
        }
        // Telegram allows more attempts than SMS, so ask again with its own limit.
        dao.unfinished(now - STALE_MS, MAX_TELEGRAM_ATTEMPTS)
            .filter { it.channel == Channel.TELEGRAM }
            .forEach { DeliveryWorker.schedule(context, it.id, it.channel, delaySeconds = 5, replace = false) }
    }

    /** Owner tapped "Retry" on a failed alert. */
    suspend fun retryAlert(alertId: Long) {
        dao.resetFailed(alertId)
        dispatchAlert(alertId)
    }
}
