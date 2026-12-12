package com.relayon.app.ui.activity

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.relayon.app.core.BankCatalog
import com.relayon.app.data.AlertKind
import com.relayon.app.data.AlertWithDeliveries
import com.relayon.app.ui.components.RelayonMark
import com.relayon.app.ui.components.clock
import com.relayon.app.ui.components.headline
import com.relayon.app.ui.components.kindLabel
import com.relayon.app.ui.theme.Type
import com.relayon.app.ui.tr
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Paper = Color(0xFFFFFFFF)
private val PaperInk = Color(0xFF000000)
private val PaperMuted = Color(0xFF6B6B6B)
private val PaperRule = Color(0xFFD9D9D9)

/** Rounded top corners and a torn, zig-zag bottom edge, like a till receipt. */
private class ReceiptShape(private val corner: Float, private val tooth: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val p = Path().apply {
            moveTo(0f, corner)
            quadraticTo(0f, 0f, corner, 0f)
            lineTo(size.width - corner, 0f)
            quadraticTo(size.width, 0f, size.width, corner)
            lineTo(size.width, size.height - tooth)
            val teeth = (size.width / (tooth * 2)).toInt().coerceAtLeast(1)
            val step = size.width / teeth
            for (i in teeth downTo 1) {
                lineTo(step * i - step / 2f, size.height)
                lineTo(step * (i - 1), size.height - tooth)
            }
            close()
        }
        return Outline.Generic(p)
    }
}

@Composable
private fun DashedRule() {
    Canvas(Modifier.fillMaxWidth().height(1.dp)) {
        drawLine(
            PaperRule, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = size.height,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
        )
    }
}

@Composable
private fun Line(label: String, value: String, mono: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Text(label, style = Type.Small, color = PaperMuted, modifier = Modifier.width(96.dp))
        Text(
            value, style = if (mono) Type.MonoSmall.copy(fontSize = Type.Small.fontSize) else Type.Small.copy(fontWeight = Type.BodyStrong.fontWeight),
            color = PaperInk, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The payment as a paper receipt. Always white paper and black ink, so it shares cleanly anywhere. */
@Composable
fun ReceiptCard(item: AlertWithDeliveries, modifier: Modifier = Modifier) {
    val a = item.alert
    val density = androidx.compose.ui.platform.LocalDensity.current
    val shape = with(density) { ReceiptShape(18.dp.toPx(), 7.dp.toPx()) }
    Column(
        modifier.fillMaxWidth().graphicsLayer { this.shape = shape; clip = true }.background(Paper)
            .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 30.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RelayonMark(20.dp, color = PaperInk)
            Spacer(Modifier.width(8.dp))
            Text("Relayon", style = Type.BodyStrong, color = PaperInk, modifier = Modifier.weight(1f))
            if (a.isTest) {
                Text(
                    "TEST", style = Type.Label, color = PaperInk,
                    modifier = Modifier.border(1.dp, PaperInk, CircleShape).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        Text(kindLabel(a.kind).uppercase(), style = Type.Label, color = PaperMuted)
        Spacer(Modifier.height(6.dp))
        Text(item.headline(), style = Type.MonoLarge, color = PaperInk)
        Spacer(Modifier.height(18.dp))
        DashedRule()
        Spacer(Modifier.height(10.dp))
        if (a.kind == AlertKind.SUSPICIOUS) Line(tr("From"), a.sender, mono = true) else Line(tr("Bank"), a.bankName)
        a.payer?.let { Line(tr("Payer"), it) }
        a.reference?.let { Line(tr("Reference"), it, mono = true) }
        Line(tr("Time"), SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date(a.receivedAt)) + " · " + clock(a.receivedAt), mono = true)
        Spacer(Modifier.height(10.dp))
        DashedRule()
        Spacer(Modifier.height(12.dp))
        Text(
            "From " + BankCatalog.shortName(a.bankName) + " SMS · relayed by Relayon",
            style = Type.Label.copy(letterSpacing = Type.Small.letterSpacing), color = PaperMuted,
        )
    }
}

/** Saves the captured receipt and opens Android's share sheet (Telegram, WhatsApp, …). */
fun shareReceipt(context: Context, bitmap: Bitmap, alertId: Long) {
    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    val file = File(dir, "relayon-receipt-$alertId.png")
    FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, tr("Share receipt")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
