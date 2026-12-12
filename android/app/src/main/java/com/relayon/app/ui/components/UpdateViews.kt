package com.relayon.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import com.relayon.app.core.UpdateInfo
import com.relayon.app.core.UpdateState
import com.relayon.app.ui.Lang
import com.relayon.app.ui.theme.Rc
import com.relayon.app.ui.theme.Type
import com.relayon.app.ui.tr
import com.relayon.app.ui.trf

private fun UpdateState.info(): UpdateInfo? = when (this) {
    is UpdateState.Available -> info
    is UpdateState.Downloading -> info
    is UpdateState.NeedsPermission -> info
    is UpdateState.Installing -> info
    is UpdateState.Failed -> info
    else -> null
}

/** True when the update card should be on screen. */
fun UpdateState.showCard() = info() != null

/**
 * The update card: what's new, then Update → progress → Android's Install screen.
 * A required update covers the whole app until it is installed.
 */
@Composable
fun UpdateCard(
    state: UpdateState,
    onUpdate: (UpdateInfo) -> Unit,
    onLater: () -> Unit,
    onAllowInstalls: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val info = state.info() ?: return
    val required = info.required
    val notes = (if (Lang.amharic && info.notesAm.isNotEmpty()) info.notesAm else info.notes).take(5)

    Box(
        if (required) Modifier.fillMaxSize().background(Rc.Bg.copy(alpha = 0.85f)).clickable(enabled = false) {} else Modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier
                .navigationBarsPadding()
                .padding(14.dp)
                .fillMaxWidth()
                .shadow(28.dp, RoundedCornerShape(24.dp))
                .clip(RoundedCornerShape(24.dp))
                .background(Rc.Elevated)
                .border(1.dp, Rc.BorderStrong, RoundedCornerShape(24.dp))
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(Rc.Ink, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.SystemUpdate, null, tint = Rc.Bg, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        (if (required) tr("Required update") else tr("Update available")).uppercase(),
                        style = Type.Label, color = if (required) Rc.Warn else Rc.TextMuted,
                    )
                    Text("Relayon " + info.versionName, style = Type.Title, color = Rc.Ink)
                }
                if (!required && state is UpdateState.Available) {
                    Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onLater), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, tr("Later"), tint = Rc.TextMuted, modifier = Modifier.size(20.dp))
                    }
                }
            }
            if (notes.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(tr("What's new").uppercase(), style = Type.Label, color = Rc.TextMuted)
                Spacer(Modifier.height(6.dp))
                notes.forEach { n ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text("•", style = Type.Small, color = Rc.TextSecondary, modifier = Modifier.width(14.dp))
                        Text(n, style = Type.Small, color = Rc.Ink)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            when (state) {
                is UpdateState.Downloading -> {
                    val p by animateFloatAsState(state.progress, label = "dl")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Downloading…"), style = Type.Small, color = Rc.TextSecondary, modifier = Modifier.weight(1f))
                        Text("${(p * 100).toInt()}%", style = Type.MonoSmall, color = Rc.Ink)
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Rc.Card)) {
                        Box(Modifier.fillMaxWidth(p).height(6.dp).clip(CircleShape).background(Rc.Ink))
                    }
                }
                is UpdateState.Installing -> {
                    Text(tr("Tap Install on the next screen. Your settings and history are kept."), style = Type.Small, color = Rc.TextSecondary)
                    Spacer(Modifier.height(12.dp))
                    SecondaryButton(tr("Open installer again"), onClick = { onUpdate(info) }, modifier = Modifier.fillMaxWidth())
                }
                is UpdateState.NeedsPermission -> {
                    Text(
                        tr("Android needs your OK once: switch on “Allow from this source” for Relayon, then come back."),
                        style = Type.Small, color = Rc.TextSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(tr("Open setting"), onClick = onAllowInstalls)
                }
                is UpdateState.Failed -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(Rc.Error)
                        Spacer(Modifier.width(8.dp))
                        Text(state.message, style = Type.Small, color = Rc.Ink)
                    }
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(tr("Try again"), onClick = { onUpdate(info) })
                }
                else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!required) SecondaryButton(tr("Later"), onClick = onLater, modifier = Modifier.weight(1f), height = 56.dp)
                    PrimaryButton(tr("Update now"), onClick = { onUpdate(info) }, modifier = Modifier.weight(1.4f))
                }
            }
            if (info.size > 0 && state is UpdateState.Available) {
                Spacer(Modifier.height(10.dp))
                Text(trf("{mb} MB download", "mb" to "%.1f".format(info.size / 1_048_576f)), style = Type.Small, color = Rc.TextMuted)
            }
        }
    }
}

/** Shown once after an update was installed. */
@Composable
fun UpdatedNote(versionName: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Rc.Ok.copy(alpha = 0.10f))
            .border(1.dp, Rc.Ok.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            .clickable(onClick = onDismiss)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.CheckCircle, null, tint = Rc.Ok, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(trf("Updated to Relayon {v}", "v" to versionName), style = Type.BodyStrong, color = Rc.Ink, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.Close, null, tint = Rc.TextMuted, modifier = Modifier.size(18.dp))
    }
}
