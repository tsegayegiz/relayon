package com.relayon.app.relay

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.relayon.app.core.Sims
import com.relayon.app.data.AlertEntity
import com.relayon.app.data.DeliveryEntity

/**
 * Sends forwards from the SIM the owner chose, or by default from the same SIM the bank message
 * arrived on (important on dual-SIM phones where one SIM may be data-only).
 */
object SmsDispatcher {

    const val EXTRA_DELIVERY = "delivery_id"
    const val EXTRA_PART = "part"
    const val EXTRA_PARTS = "parts"

    fun manager(context: Context, subscriptionId: Int): SmsManager {
        val valid = subscriptionId != SubscriptionManager.INVALID_SUBSCRIPTION_ID && subscriptionId >= 0
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val base = context.getSystemService(SmsManager::class.java)
            if (valid) base.createForSubscriptionId(subscriptionId) else base
        } else {
            @Suppress("DEPRECATION")
            if (valid) SmsManager.getSmsManagerForSubscriptionId(subscriptionId) else SmsManager.getDefault()
        }
    }

    /** The SIM to send from: the owner's choice when it is still in the phone, else the receiving SIM. */
    fun pickSim(context: Context, preferredSim: Int, receivedOn: Int): Int =
        if (preferredSim >= 0 && Sims.isActive(context, preferredSim)) preferredSim else receivedOn

    /** Hands the message to the phone's radio. Returns an error message, or null when it was queued. */
    fun send(context: Context, delivery: DeliveryEntity, alert: AlertEntity, text: String, preferredSim: Int): String? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return "Permission to send SMS is off"
        }
        return try {
            val subId = pickSim(context, preferredSim, alert.subscriptionId)
            val sms = runCatching { manager(context, subId) }.getOrElse { manager(context, -1) }
            val parts = sms.divideMessage(text)
            val intents = ArrayList<PendingIntent>(parts.size)
            for (i in parts.indices) {
                val intent = Intent(context, SmsSentReceiver::class.java)
                    // A unique URI per part and attempt keeps Android from merging the callbacks.
                    .setData(Uri.parse("relayon://sms/${delivery.id}/$i/${delivery.attempts}"))
                    .putExtra(EXTRA_DELIVERY, delivery.id)
                    .putExtra(EXTRA_PART, i)
                    .putExtra(EXTRA_PARTS, parts.size)
                intents += PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
            }
            if (parts.size == 1) {
                sms.sendTextMessage(delivery.target, null, parts[0], intents[0], null)
            } else {
                sms.sendMultipartTextMessage(delivery.target, null, parts, intents, null)
            }
            null
        } catch (e: Exception) {
            e.message ?: "Could not send SMS"
        }
    }
}
