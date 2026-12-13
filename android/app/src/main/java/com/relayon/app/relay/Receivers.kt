package com.relayon.app.relay

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SubscriptionManager
import com.relayon.app.RelayonApp
import com.relayon.app.core.Sims
import com.relayon.app.data.DeliveryStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Runs [block] off the main thread while keeping the broadcast alive (Android allows ~10 s). */
private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        try {
            withTimeoutOrNull(9_500) { block() }
        } finally {
            pending.finish()
        }
    }
}

/**
 * Android starts the app and calls this for every incoming SMS, even with the screen off and the
 * app closed. It saves the message, then sends it; anything unfinished is picked up by WorkManager.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val subId = intent.getIntExtra(
            SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
            intent.getIntExtra("subscription", SubscriptionManager.INVALID_SUBSCRIPTION_ID),
        )
        // Long messages arrive in several parts in one broadcast: join them per sender.
        val bySender = messages.groupBy { it.displayOriginatingAddress ?: it.originatingAddress ?: "" }
        val receivedAt = messages.minOf { it.timestampMillis }.takeIf { it > 0 } ?: System.currentTimeMillis()

        runAsync {
            val engine = RelayEngine(context)
            for ((sender, parts) in bySender) {
                val body = parts.joinToString("") { it.displayMessageBody ?: it.messageBody ?: "" }
                // Replies to the business's gateway messages go to its dashboard (only from numbers it messaged).
                com.relayon.app.gateway.Gateway.onIncomingSms(context, sender, body, receivedAt)
                val id = engine.ingest(sender, body, subId, receivedAt) ?: continue
                engine.dispatchAlert(id, fast = true)
            }
        }
    }
}

/** Receives the radio's answer for each SMS part we sent. */
class SmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val deliveryId = intent.getLongExtra(SmsDispatcher.EXTRA_DELIVERY, -1)
        if (deliveryId < 0) return
        val part = intent.getIntExtra(SmsDispatcher.EXTRA_PART, 0)
        val parts = intent.getIntExtra(SmsDispatcher.EXTRA_PARTS, 1)
        val code = resultCode
        val modemCode = intent.getIntExtra("errorCode", 0)

        runAsync {
            val app = context.applicationContext as RelayonApp
            val dao = app.db.alerts()
            if (code == Activity.RESULT_OK) {
                val d = dao.getDelivery(deliveryId) ?: return@runAsync
                if (part == parts - 1 && d.status == DeliveryStatus.SENDING) {
                    dao.setStatus(deliveryId, DeliveryStatus.SENT, null)
                }
            } else {
                val (reason, rejected) = Sims.describeSendError(code, modemCode)
                RelayEngine(context).onSmsFailed(deliveryId, reason, rejected)
            }
        }
    }
}

/** After a restart or app update: re-arm retries and tell the group the phone is back. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        runAsync {
            RelayEngine(context).requeueUnfinished()
            SweepWorker.schedule(context)
            if (com.relayon.app.gateway.Gateway.store(context).current().linked) com.relayon.app.gateway.Gateway.start(context)
            if (action == Intent.ACTION_BOOT_COMPLETED) NoticeWorker.send(context, Messages.REBOOTED)
        }
    }
}
