package com.relayon.app.ui.activity

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.draw.clip
import com.relayon.app.ui.tr
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.relayon.app.ui.trf
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.relayon.app.core.BankCatalog
import com.relayon.app.data.AlertKind
import com.relayon.app.data.AlertWithDeliveries
import com.relayon.app.data.Channel
import com.relayon.app.data.DeliveryStatus
import com.relayon.app.ui.components.AlertRow
import com.relayon.app.ui.components.Divider
import com.relayon.app.ui.components.EmptyState
import com.relayon.app.ui.components.IconTile
import com.relayon.app.ui.components.PrimaryButton
import com.relayon.app.ui.components.SecondaryButton
import com.relayon.app.ui.components.StatusPill
import com.relayon.app.ui.components.clock
import com.relayon.app.ui.components.dayLabel
import com.relayon.app.ui.components.headline
import com.relayon.app.ui.components.kindLabel
import com.relayon.app.ui.components.statusColor
import com.relayon.app.ui.components.statusText
import com.relayon.app.ui.theme.Rc
import com.relayon.app.ui.theme.Type

private enum class Filter(val label: String) { ALL("All"), DELIVERED("Delivered"), WAITING("Waiting"), FAILED("Failed"), NOT_FORWARDED("Not forwarded"), FLAGGED("Flagged") }

private enum class Range(val label: String, val days: Int) { ALL("All time", 0), TODAY("Today", 1), WEEK("7 days", 7), MONTH("30 days", 30) }

private fun AlertWithDeliveries.matches(query: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim().lowercase()
    val digits = q.filter { it.isDigit() }
    return listOfNotNull(alert.payer, alert.reference, alert.bankName, alert.sender, alert.body).any { it.lowercase().contains(q) } ||
        (digits.isNotEmpty() && alert.amount?.filter { it.isDigit() }?.contains(digits) == true)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ActivityScreen(alerts: List<AlertWithDeliveries>, onOpenAlert: (Long) -> Unit, onTestPayment: () -> Unit, contentPadding: PaddingValues) {
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var range by rememberSaveable { mutableStateOf(Range.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    val since = if (range.days == 0) 0L else java.util.Calendar.getInstance().apply {
        add(java.util.Calendar.DAY_OF_YEAR, -(range.days - 1))
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0)
    }.timeInMillis
    val shown = alerts.filter {
        it.alert.receivedAt >= since && it.matches(query) && when (filter) {
            Filter.ALL -> true
            Filter.DELIVERED -> it.deliveries.isNotEmpty() && it.overall == DeliveryStatus.SENT
            Filter.WAITING -> it.overall == DeliveryStatus.PENDING || it.overall == DeliveryStatus.SENDING
            Filter.FAILED -> it.overall == DeliveryStatus.FAILED
            Filter.FLAGGED -> it.alert.kind == AlertKind.SUSPICIOUS
            Filter.NOT_FORWARDED -> it.deliveries.isEmpty() && it.alert.kind != AlertKind.SUSPICIOUS
        }
    }
    val grouped = shown.groupBy { dayLabel(it.alert.receivedAt) }

    LazyColumn(
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
    ) {
        item {
            Text(tr("Activity"), style = Type.Display, color = Rc.Ink, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            SearchField(query, { query = it }, Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            // One row: the date range is a dropdown, the status chips share a single "selected" style.
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RangeMenu(range) { range = it }
                Filter.entries.forEach { f ->
                    val count = when (f) {
                        Filter.FAILED -> alerts.count { it.overall == DeliveryStatus.FAILED }
                        Filter.FLAGGED -> alerts.count { it.alert.kind == AlertKind.SUSPICIOUS }
                        else -> 0
                    }
                    Chip(tr(f.label) + if (count > 0) " · $count" else "", selected = filter == f) { filter = f }
                }
            }
        }
        if (shown.isEmpty()) {
            item {
                when {
                    alerts.isEmpty() -> EmptyState(
                        tr("Nothing yet"), tr("Forwarded payments will be listed here, newest first."),
                        action = tr("Send a test payment"), onAction = onTestPayment,
                    )
                    else -> EmptyState(
                        tr("Nothing here"), tr("No payments match these filters."),
                        action = tr("Show everything"), onAction = { filter = Filter.ALL; range = Range.ALL; query = "" },
                    )
                }
            }
        }
        grouped.forEach { (day, items) ->
            stickyHeader(key = "h-$day") {
                Text(
                    day.uppercase(), style = Type.Label, color = Rc.TextMuted,
                    modifier = Modifier.fillMaxWidth().background(Rc.Bg).padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            items(items, key = { it.alert.id }) { a ->
                Column(Modifier.animateItem().padding(horizontal = 20.dp)) {
                    AlertRow(a, onClick = { onOpenAlert(a.alert.id) })
                    Divider()
                }
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().background(Rc.Elevated, CircleShape).border(1.dp, Rc.BorderSubtle, CircleShape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = Rc.TextMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(tr("Search amount, name or reference"), style = Type.Body, color = Rc.TextMuted, maxLines = 1)
            BasicTextField(
                value, onChange, singleLine = true,
                textStyle = Type.Body.copy(color = Rc.Ink),
                cursorBrush = SolidColor(Rc.Ink),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Icon(Icons.Rounded.Close, null, tint = Rc.TextMuted, modifier = Modifier.size(20.dp).clickable { onChange("") })
        }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Rc.Ink else Rc.Bg, label = "chip")
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, if (selected) Rc.Ink else Rc.BorderSubtle, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.Small, color = if (selected) Rc.Bg else Rc.TextSecondary)
    }
}

@Composable
private fun RangeMenu(range: Range, onPick: (Range) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = 40.dp)
                .clip(CircleShape)
                .border(1.dp, Rc.BorderStrong, CircleShape)
                .clickable { open = true }
                .padding(start = 16.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(tr(range.label), style = Type.Small, color = Rc.Ink)
            Icon(Icons.Rounded.ArrowDropDown, null, tint = Rc.Ink, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = Rc.Elevated) {
            Range.entries.forEach { r ->
                DropdownMenuItem(
                    text = { Text(tr(r.label), style = Type.Body, color = Rc.Ink) },
                    trailingIcon = if (r == range) ({ Icon(Icons.Rounded.Check, null, tint = Rc.Ink) }) else null,
                    onClick = { onPick(r); open = false },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertSheet(item: AlertWithDeliveries, onRetry: () -> Unit, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val receiptLayer = rememberGraphicsLayer()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Rc.Elevated,
        scrimColor = Rc.Bg.copy(alpha = 0.7f),
        dragHandle = {
            Spacer(Modifier.padding(top = 10.dp).width(36.dp).height(4.dp).background(Rc.BorderStrong, CircleShape))
        },
    ) {
        val a = item.alert
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 22.dp).padding(bottom = 20.dp)) {
            Spacer(Modifier.height(18.dp))
            // The receipt is drawn into a layer so it can also be exported as an image.
            ReceiptCard(
                item,
                Modifier.drawWithContent {
                    receiptLayer.record { this@drawWithContent.drawContent() }
                    drawLayer(receiptLayer)
                },
            )
            Spacer(Modifier.height(22.dp))
            Text(tr("Original message").uppercase(), style = Type.Label, color = Rc.TextMuted)
            Spacer(Modifier.height(8.dp))
            SelectionContainer {
                Text(
                    a.body, style = Type.MonoSmall, color = Rc.Ink,
                    modifier = Modifier.fillMaxWidth().background(Rc.Bg, RoundedCornerShape(14.dp))
                        .border(1.dp, Rc.BorderSubtle, RoundedCornerShape(14.dp)).padding(14.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            if (item.deliveries.isNotEmpty()) {
                Text(tr("Deliveries").uppercase(), style = Type.Label, color = Rc.TextMuted)
                Spacer(Modifier.height(4.dp))
                item.deliveries.forEach { d ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconTile(if (d.channel == Channel.SMS) Icons.Rounded.Sms else Icons.AutoMirrored.Rounded.Send, size = 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (d.channel == Channel.SMS) d.target else tr("Telegram group"),
                                style = if (d.channel == Channel.SMS) Type.MonoSmall.copy(fontSize = Type.Body.fontSize) else Type.BodyStrong,
                                color = Rc.Ink,
                            )
                            val detail = listOfNotNull(
                                d.error?.takeIf { d.status != DeliveryStatus.SENT },
                                if (d.attempts > 1) trf("{n} attempts", "n" to d.attempts) else null,
                            ).joinToString(" · ")
                            if (detail.isNotEmpty()) Text(detail, style = Type.Small, color = Rc.TextSecondary)
                        }
                        StatusPill(statusText(d.status), statusColor(d.status), pulsing = d.status == DeliveryStatus.SENDING)
                    }
                }
                Spacer(Modifier.height(14.dp))
            } else if (a.kind != AlertKind.SUSPICIOUS) {
                Text(tr("No destinations were set up when this arrived."), style = Type.Small, color = Rc.TextMuted)
                Spacer(Modifier.height(14.dp))
            }
            if (item.deliveries.any { it.status == DeliveryStatus.FAILED }) {
                PrimaryButton(tr("Retry failed"), onClick = onRetry, icon = Icons.Rounded.Refresh)
                Spacer(Modifier.height(10.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    tr("Share receipt"), icon = Icons.Rounded.IosShare, modifier = Modifier.weight(1f),
                    onClick = {
                        scope.launch { shareReceipt(context, receiptLayer.toImageBitmap().asAndroidBitmap(), a.id) }
                    },
                )
                SecondaryButton(
                    tr("Copy message"), icon = Icons.Rounded.ContentCopy, modifier = Modifier.weight(1f),
                    onClick = { clipboard.setText(AnnotatedString(BankCatalog.shortName(a.bankName) + ": " + a.body)) },
                )
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier, mono: Boolean = false) {
    Column(modifier) {
        Text(label.uppercase(), style = Type.Label, color = Rc.TextMuted)
        Spacer(Modifier.height(4.dp))
        Text(value, style = if (mono) Type.MonoSmall.copy(fontSize = Type.Body.fontSize) else Type.BodyStrong, color = Rc.Ink)
    }
}
