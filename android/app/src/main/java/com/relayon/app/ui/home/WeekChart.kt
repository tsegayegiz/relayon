package com.relayon.app.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.relayon.app.core.SmsParser
import com.relayon.app.data.AlertKind
import com.relayon.app.data.AlertWithDeliveries
import com.relayon.app.relay.Messages
import com.relayon.app.ui.components.RCard
import com.relayon.app.ui.theme.Rc
import com.relayon.app.ui.theme.Type
import com.relayon.app.ui.tr
import com.relayon.app.ui.trp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private data class Day(val label: String, val total: Double, val count: Int)

private fun lastSevenDays(alerts: List<AlertWithDeliveries>): List<Day> {
    val fmt = SimpleDateFormat("EEE", Locale.US)
    return (6 downTo 0).map { back ->
        val start = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -back)
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val from = start.timeInMillis
        val to = from + 24 * 60 * 60 * 1000L
        val day = alerts.filter {
            it.alert.kind == AlertKind.CREDIT && !it.alert.isTest && it.alert.receivedAt in from until to
        }
        Day(if (back == 0) tr("Today") else fmt.format(start.time), day.sumOf { SmsParser.amountValue(it.alert.amount) }, day.size)
    }
}

private val Ease = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Seven thin monochrome bars; tap a bar to read its day. Today is drawn in full ink. */
@Composable
fun WeekChart(alerts: List<AlertWithDeliveries>) {
    val days = remember(alerts, tr("Today")) { lastSevenDays(alerts) }
    var selected by remember { mutableIntStateOf(6) }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(900, easing = Ease)) }
    val max = (days.maxOfOrNull { it.total } ?: 0.0).coerceAtLeast(1.0)
    val week = days.sumOf { it.total }
    val pick = days[selected]

    RCard(padding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(tr("Last 7 days").uppercase(), style = Type.Label, color = Rc.TextMuted)
                Spacer(Modifier.height(6.dp))
                Text("ETB " + Messages.money(week).removeSuffix(".00"), style = Type.MonoMedium, color = Rc.Ink)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(pick.label, style = Type.Small, color = Rc.TextSecondary)
                Text(
                    trp("{n} payment(s)", pick.count, "{n} payment", "{n} payments") + " · ETB " + Messages.money(pick.total).removeSuffix(".00"),
                    style = Type.MonoSmall, color = Rc.Ink,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        val ink = Rc.Ink
        val dim = Rc.BorderStrong
        val track = Rc.Card
        Canvas(
            Modifier.fillMaxWidth().height(96.dp).pointerInput(days) {
                detectTapGestures { pos -> selected = (pos.x / (size.width / 7f)).toInt().coerceIn(0, 6) }
            },
        ) {
            val slot = size.width / 7f
            val barW = slot * 0.42f
            val r = CornerRadius(barW / 2f, barW / 2f)
            days.forEachIndexed { i, d ->
                val x = slot * i + (slot - barW) / 2f
                drawRoundRect(track, Offset(x, 0f), Size(barW, size.height), r)
                val h = if (d.total <= 0) barW else (size.height * (d.total / max).toFloat()).coerceAtLeast(barW)
                val hh = h * grow.value
                drawRoundRect(if (i == selected) ink else dim, Offset(x, size.height - hh), Size(barW, hh), r)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            days.forEachIndexed { i, d ->
                Text(
                    d.label, maxLines = 1, style = Type.Label, textAlign = TextAlign.Center,
                    color = if (i == selected) Rc.Ink else Rc.TextMuted, modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
