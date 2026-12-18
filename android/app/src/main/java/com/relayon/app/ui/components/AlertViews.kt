package com.relayon.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.relayon.app.core.BankCatalog
import com.relayon.app.data.AlertKind
import com.relayon.app.data.AlertWithDeliveries
import com.relayon.app.data.Channel
import com.relayon.app.data.DeliveryStatus
import com.relayon.app.ui.theme.Rc
import com.relayon.app.ui.tr
import com.relayon.app.ui.theme.Type
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun statusColor(s: DeliveryStatus?): Color = when (s) {
    DeliveryStatus.SENT -> Rc.Ok
    DeliveryStatus.FAILED -> Rc.Error
    DeliveryStatus.PENDING, DeliveryStatus.SENDING -> Rc.Warn
    null -> Rc.BorderStrong
}

fun statusText(s: DeliveryStatus): String = when (s) {
    DeliveryStatus.SENT -> tr("Delivered")
    DeliveryStatus.FAILED -> tr("Failed")
    DeliveryStatus.SENDING -> tr("Sending")
    DeliveryStatus.PENDING -> tr("Waiting")
}

fun kindIcon(kind: AlertKind): ImageVector = when (kind) {
    AlertKind.CREDIT -> Icons.AutoMirrored.Rounded.CallReceived
    AlertKind.DEBIT -> Icons.AutoMirrored.Rounded.CallMade
    AlertKind.SUSPICIOUS -> Icons.Rounded.WarningAmber
    AlertKind.OTHER -> Icons.Rounded.AccountBalance
}

fun kindLabel(kind: AlertKind): String = when (kind) {
    AlertKind.CREDIT -> tr("Payment received")
    AlertKind.DEBIT -> tr("Money sent")
    AlertKind.SUSPICIOUS -> tr("Possible fake SMS")
    AlertKind.OTHER -> tr("Bank message")
}

fun clock(ms: Long): String = SimpleDateFormat("HH:mm", Locale.US).format(Date(ms))

fun dayLabel(ms: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    val now = Calendar.getInstance()
    val sameYear = c.get(Calendar.YEAR) == now.get(Calendar.YEAR)
    val dayDiff = now.get(Calendar.DAY_OF_YEAR) - c.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && dayDiff == 0 -> tr("Today")
        sameYear && dayDiff == 1 -> tr("Yesterday")
        else -> SimpleDateFormat("EEE, d MMM", Locale.US).format(Date(ms))
    }
}

fun AlertWithDeliveries.headline(): String =
    alert.amount?.let { "ETB $it" } ?: kindLabel(alert.kind)

fun AlertWithDeliveries.subline(): String = buildString {
    append(if (alert.kind == AlertKind.SUSPICIOUS) alert.sender else BankCatalog.shortName(alert.bankName))
    alert.payer?.let { append(" · ").append(it) }
    if (alert.isTest) append(" · ").append(tr("Test"))
    if (deliveries.isEmpty() && alert.kind != AlertKind.SUSPICIOUS) append(" · ").append(tr("Not forwarded"))
}

@Composable
fun ChannelMarks(item: AlertWithDeliveries) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        item.channelStatus(Channel.SMS)?.let { Icon(Icons.Rounded.Sms, "SMS", tint = statusColor(it), modifier = Modifier.size(14.dp)) }
        item.channelStatus(Channel.TELEGRAM)?.let { Icon(Icons.AutoMirrored.Rounded.Send, tr("Telegram"), tint = statusColor(it), modifier = Modifier.size(13.dp)) }
    }
}

@Composable
fun AlertRow(item: AlertWithDeliveries, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val suspicious = item.alert.kind == AlertKind.SUSPICIOUS
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(kindIcon(item.alert.kind), tint = if (suspicious) Rc.Warn else Rc.Ink)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.headline(),
                style = if (item.alert.amount != null) Type.MonoMedium else Type.BodyStrong,
                color = Rc.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(item.subline(), style = Type.Small, color = Rc.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(clock(item.alert.receivedAt), style = Type.MonoSmall, color = Rc.TextMuted)
            Spacer(Modifier.height(6.dp))
            ChannelMarks(item)
        }
    }
}
