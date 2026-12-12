package com.relayon.app.core

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.relayon.app.R
import com.relayon.app.ui.MainActivity

/** Notifications shown on the shop phone itself. Kept quiet: only problems and suspicious messages. */
object Notifier {
    private const val CH_SUSPICIOUS = "suspicious"
    private const val CH_DELIVERY = "delivery"
    private const val CH_HEALTH = "health"
    private const val CH_UPDATES = "updates"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_SUSPICIOUS, "Suspicious messages", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Payment-looking SMS that did not come from a bank"
                },
                NotificationChannel(CH_DELIVERY, "Delivery problems", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "When a forward could not be delivered"
                },
                NotificationChannel(CH_HEALTH, "System health", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Setup problems that can stop forwarding"
                },
                NotificationChannel(CH_UPDATES, "App updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "When a new version of Relayon is available"
                },
            ),
        )
    }

    private fun post(context: Context, channel: String, id: Int, title: String, text: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFFFFFFF.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            // Bank details never show on the lock screen.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, channel)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("Relayon")
                    .setContentText("Open Relayon for details")
                    .build(),
            )
            .build()
        NotificationManagerCompat.from(context).notify(id, n)
    }

    fun suspicious(context: Context, sender: String) = post(
        context, CH_SUSPICIOUS, 1001,
        "Possible fake payment SMS",
        "A payment-looking message came from $sender, not from a bank. Check the bank app before handing over goods.",
    )

    fun deliveryProblem(context: Context, text: String) =
        post(context, CH_DELIVERY, 1002, "A forward could not be delivered", text)

    fun update(context: Context, versionName: String) = post(
        context, CH_UPDATES, 1004,
        "Relayon $versionName is available",
        "Open Relayon and tap Update to install the new version.",
    )

    fun health(context: Context, text: String) = post(context, CH_HEALTH, 1003, "Relayon needs attention", text)
}
