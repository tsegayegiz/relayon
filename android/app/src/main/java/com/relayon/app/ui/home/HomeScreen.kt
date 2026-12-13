package com.relayon.app.ui.home

import com.relayon.app.ui.tr
import com.relayon.app.ui.trp
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.relayon.app.core.DeviceHealth
import com.relayon.app.core.SystemChecks
import com.relayon.app.data.AlertWithDeliveries
import com.relayon.app.data.Settings
import com.relayon.app.relay.Messages
import com.relayon.app.ui.Today
import com.relayon.app.ui.components.AlertRow
import com.relayon.app.ui.components.Divider
import com.relayon.app.ui.components.EmptyState
import com.relayon.app.ui.components.PulsingMark
import com.relayon.app.ui.components.RCard
import com.relayon.app.ui.components.RelayonMark
import com.relayon.app.ui.components.RowItem
import com.relayon.app.ui.components.SectionLabel
import com.relayon.app.ui.components.SmallButton
import com.relayon.app.ui.components.StatusDot
import com.relayon.app.ui.components.StatusPill
import com.relayon.app.ui.theme.Rc
import com.relayon.app.ui.theme.Type

private enum class Level { OK, WARN, DOWN }

private data class Issue(val text: String, val action: String, val level: Level, val onFix: () -> Unit)

@Composable
fun HomeScreen(
    settings: Settings,
    health: DeviceHealth,
    online: Boolean,
    today: Today,
    alerts: List<AlertWithDeliveries>,
    onOpenAlert: (Long) -> Unit,
    onSeeAll: () -> Unit,
    onOpenSettings: (String) -> Unit,
    onTestPayment: () -> Unit,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    val issues = buildList {
        if (!health.smsPermissions) add(Issue(tr("SMS permission is off. Nothing can be forwarded."), tr("Fix"), Level.DOWN) {
            context.startActivity(SystemChecks.appDetailsIntent(context))
        })
        // One line per missing destination. Missing ones are "down" only when nothing at all can receive payments.
        val nowhere = !settings.smsReady && !settings.telegramReady
        val missing = if (nowhere) Level.DOWN else Level.WARN
        if (!settings.smsEnabled && !settings.telegramEnabled) {
            add(Issue(tr("Staff SMS and Telegram are both turned off."), tr("Open"), Level.DOWN) { onOpenSettings("") })
        }
        if (settings.smsEnabled && settings.recipients.isEmpty()) add(Issue(tr("Add a staff phone number"), tr("Add"), missing) { onOpenSettings("staff") })
        if (settings.telegramEnabled && !settings.telegramReady) add(Issue(tr("Connect Telegram"), tr("Connect"), missing) { onOpenSettings("telegram") })
        if (!health.batteryUnrestricted) add(Issue(tr("Android may pause Relayon to save battery."), tr("Fix"), Level.WARN) {
            runCatching { context.startActivity(SystemChecks.batteryExemptionIntent(context)) }
        })
        if (today.failed > 0) add(Issue(trp("{n} forward(s) failed. Open Activity to retry.", today.failed, "{n} forward failed. Open Activity to retry.", "{n} forwards failed. Open Activity to retry."), tr("View"), Level.WARN, onSeeAll))
    }
    val level = when {
        issues.any { it.level == Level.DOWN } -> Level.DOWN
        issues.isNotEmpty() -> Level.WARN
        else -> Level.OK
    }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { TopBar(online, level) }
        item { Hero(level, issues.size) }
        // Problems sit right under the status that points at them.
        if (issues.isNotEmpty()) item { IssuesCard(issues) }
        item { TodayCard(today) }
        // An empty chart is just noise; it appears with the first payment.
        if (alerts.isNotEmpty()) item { WeekChart(alerts) }
        item { RoutesCard(settings, onOpenSettings) }
        item {
            SectionLabel(tr("Recent")) {
                if (alerts.isNotEmpty()) Text(tr("See all"), style = Type.Small, color = Rc.TextSecondary, modifier = Modifier.clickable(onClick = onSeeAll).padding(4.dp))
            }
            if (alerts.isEmpty()) {
                RCard {
                    EmptyState(
                        tr("Waiting for the first payment"), tr("Bank payment SMS will show up here. You can try it now with a fake payment."),
                        action = tr("Send a test payment"), onAction = onTestPayment,
                    )
                }
            } else {
                RCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
                    alerts.take(5).forEachIndexed { i, a ->
                        if (i > 0) Divider()
                        AlertRow(a, onClick = { onOpenAlert(a.alert.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBar(online: Boolean, level: Level) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RelayonMark(26.dp)
        Spacer(Modifier.width(10.dp))
        Text("Relayon", style = Type.Title.copy(fontSize = Type.Title.fontSize * 1.1f), color = Rc.Ink, modifier = Modifier.weight(1f))
        // The badge must agree with the big status below it: green only while payments really go out.
        when {
            level == Level.DOWN -> StatusPill(tr("Off"), Rc.Error)
            !online -> StatusPill(tr("Offline · SMS only"), Rc.Warn)
            else -> StatusPill(tr("Online"), Rc.Ok, pulsing = true)
        }
    }
}

@Composable
private fun Hero(level: Level, issueCount: Int) {
    RCard(padding = PaddingValues(vertical = 28.dp, horizontal = 20.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val ring = when (level) { Level.OK -> Rc.Ink; Level.WARN -> Rc.Warn; Level.DOWN -> Rc.Error }
            PulsingMark(64.dp, active = level != Level.DOWN, ringColor = ring)
            Spacer(Modifier.height(4.dp))
            AnimatedContent(level, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "hero") { l ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        when (l) { Level.OK -> tr("Relaying"); Level.WARN -> tr("Relaying, with warnings"); Level.DOWN -> tr("Not relaying") },
                        style = Type.Headline, color = Rc.Ink, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        when (l) {
                            Level.OK -> tr("Watching for bank payment SMS. You can close the app.")
                            Level.WARN -> trp("{n} thing(s) to check below.", issueCount, "{n} thing to check below.", "{n} things to check below.")
                            Level.DOWN -> tr("Fix the problem below to start forwarding.")
                        },
                        style = Type.Small, color = Rc.TextSecondary, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun TodayCard(today: Today) {
    RCard(padding = PaddingValues(vertical = 18.dp, horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            val payments by animateIntAsState(today.payments, tween(600), label = "p")
            val waiting by animateIntAsState(today.waiting, tween(600), label = "w")
            Stat(tr("Payments today"), payments.toString(), Modifier.weight(1f))
            VLine()
            Stat(tr("Received (ETB)"), Messages.money(today.total).removeSuffix(".00"), Modifier.weight(1.3f))
            VLine()
            Stat(tr("Waiting"), waiting.toString(), Modifier.weight(1f), accent = if (today.waiting > 0) Rc.Warn else null)
        }
    }
}

@Composable
private fun VLine() = Box(Modifier.width(1.dp).fillMaxHeight().background(Rc.BorderSubtle))

@Composable
private fun Stat(label: String, value: String, modifier: Modifier, accent: Color? = null) {
    Column(modifier.padding(horizontal = 14.dp)) {
        Text(value, style = Type.MonoLarge.copy(fontSize = Type.MonoLarge.fontSize * 0.8f), color = accent ?: Rc.Ink, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(label, style = Type.Small.copy(fontSize = Type.Label.fontSize * 1.05f), color = Rc.TextMuted, maxLines = 1)
    }
}

@Composable
private fun IssuesCard(issues: List<Issue>) {
    RCard(Modifier.animateContentSize(), padding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
        issues.forEachIndexed { i, issue ->
            if (i > 0) Divider()
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusDot(if (issue.level == Level.DOWN) Rc.Error else Rc.Warn)
                Spacer(Modifier.width(12.dp))
                Text(issue.text, style = Type.Small, color = Rc.Ink, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                SmallButton(issue.action, onClick = issue.onFix)
            }
        }
    }
}

@Composable
private fun RoutesCard(settings: Settings, onOpenSettings: (String) -> Unit) {
    SectionLabel(tr("Forwarding to"))
    RCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
        RowItem(
            Icons.Rounded.Sms,
            tr("Staff SMS"),
            when {
                !settings.smsEnabled -> tr("Turned off")
                settings.recipients.isEmpty() -> tr("No numbers yet")
                settings.recipients.size == 1 -> settings.recipients.first()
                else -> "${settings.recipients.first()} +${settings.recipients.size - 1}"
            },
            onClick = { onOpenSettings("staff") },
        ) { StatusDot(if (settings.smsReady) Rc.Ok else Rc.BorderStrong) }
        Divider()
        RowItem(
            Icons.AutoMirrored.Rounded.Send,
            tr("Telegram"),
            when {
                !settings.telegramEnabled -> tr("Turned off")
                settings.telegramReady -> settings.chatTitle.ifBlank { tr("Connected") }
                else -> tr("Not connected")
            },
            onClick = { onOpenSettings("telegram") },
        ) { StatusDot(if (settings.telegramReady) Rc.Ok else Rc.BorderStrong) }
    }
}
