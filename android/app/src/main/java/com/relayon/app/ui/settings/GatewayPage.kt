package com.relayon.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.relayon.app.core.DeviceHealth
import com.relayon.app.gateway.Gateway
import com.relayon.app.gateway.GatewayLink
import com.relayon.app.ui.MainViewModel
import com.relayon.app.ui.components.Divider
import com.relayon.app.ui.components.PrimaryButton
import com.relayon.app.ui.components.RCard
import com.relayon.app.ui.components.RTextField
import com.relayon.app.ui.components.RowItem
import com.relayon.app.ui.components.SecondaryButton
import com.relayon.app.ui.components.SectionLabel
import com.relayon.app.ui.components.StatusPill
import com.relayon.app.ui.components.ToggleRow
import com.relayon.app.ui.theme.Rc
import com.relayon.app.ui.theme.Type
import com.relayon.app.ui.tr
import com.relayon.app.ui.trf
import kotlinx.coroutines.launch

const val DEFAULT_GATEWAY_SERVER = "https://relayon.et"

/**
 * SMS gateway: link this phone to a Relayon dashboard account so it sends that business's
 * reminders and API messages from its SIM. Independent of the bank-payment forwarder.
 */
@Composable
fun GatewayPage(vm: MainViewModel, health: DeviceHealth, onBack: () -> Unit) {
    val cfg by vm.gatewayConfig.collectAsStateWithLifecycle()
    val status by vm.gatewayStatus.collectAsStateWithLifecycle()
    val pending by vm.pendingPairing.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var server by rememberSaveable { mutableStateOf(DEFAULT_GATEWAY_SERVER) }
    var code by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmUnlink by remember { mutableStateOf(false) }

    fun link(s: String, c: String) = scope.launch {
        busy = true
        error = vm.pairGateway(s, c)
        busy = false
    }

    val scanner = androidx.activity.compose.rememberLauncherForActivityResult(ScanContract()) { result ->
        val parsed = result.contents?.let(Gateway::parsePairingUri)
        if (parsed != null) link(parsed.first, parsed.second)
        else if (result.contents != null) error = tr("That QR code isn't a Relayon pairing code.")
    }

    // Opened from a QR link: fill in and wait for the owner's tap.
    LaunchedEffect(pending) {
        pending?.let { (s, c) -> server = s; code = c }
    }

    SubPage(tr("SMS gateway"), tr("Send your business's reminders and API messages from this phone's SIM, managed from the Relayon dashboard."), onBack) {
        val c = cfg
        if (c == null) return@SubPage
        if (!c.linked) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RCard {
                    Text(tr("How it works"), style = Type.Title, color = Rc.Ink)
                    Spacer(Modifier.height(10.dp))
                    listOf(
                        tr("Sign up on the Relayon website and open Phones → Link a phone."),
                        tr("Scan the QR code shown there, or type the code."),
                        tr("This phone then sends your messages, a few seconds apart, and reports back."),
                    ).forEachIndexed { i, t ->
                        Row(Modifier.padding4()) {
                            Text("${i + 1}", style = Type.MonoSmall, color = Rc.TextMuted, modifier = Modifier.width(22.dp))
                            Text(t, style = Type.Small, color = Rc.TextSecondary)
                        }
                    }
                }
                if (pending != null) {
                    RCard {
                        Text(trf("Link this phone to {server}?", "server" to server.removePrefix("https://")), style = Type.BodyStrong, color = Rc.Ink)
                        Spacer(Modifier.height(12.dp))
                        PrimaryButton(tr("Link phone"), loading = busy, onClick = { link(server, code) })
                    }
                } else {
                    PrimaryButton(tr("Scan QR code"), icon = Icons.Rounded.QrCodeScanner, loading = busy, onClick = {
                        scanner.launch(ScanOptions().setPrompt(tr("Scan the code from Phones → Link a phone")).setBeepEnabled(false).setOrientationLocked(false).setDesiredBarcodeFormats(ScanOptions.QR_CODE))
                    })
                    SectionLabel(tr("Or type the code"), Modifier.padding(top = 6.dp))
                    RCard {
                        RTextField(code, { code = it.uppercase(); error = null }, tr("Pairing code"), placeholder = "K7Q2-M4XP", mono = true)
                        Spacer(Modifier.height(10.dp))
                        RTextField(server, { server = it.trim(); error = null }, tr("Server"), keyboardType = KeyboardType.Uri, mono = true)
                        Spacer(Modifier.height(12.dp))
                        SecondaryButton(tr("Link phone"), loading = busy, enabled = code.length >= 8, onClick = { link(server, code) })
                    }
                }
                error?.let { Text(it, style = Type.Small, color = Rc.Error) }
            }
            return@SubPage
        }

        // Linked
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.accountName.ifBlank { tr("Linked") }, style = Type.Title, color = Rc.Ink)
                        Text(c.server.removePrefix("https://"), style = Type.MonoSmall, color = Rc.TextMuted)
                    }
                    when {
                        c.paused -> StatusPill(tr("Paused"), Rc.TextSecondary)
                        status.link == GatewayLink.ONLINE -> StatusPill(tr("Online"), Rc.Ok, pulsing = true)
                        status.link == GatewayLink.CONNECTING -> StatusPill(tr("Connecting"), Rc.Warn, pulsing = true)
                        else -> StatusPill(tr("Offline"), Rc.Warn)
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth()) {
                    Stat(tr("Sent today"), "${status.sentToday}", Modifier.weight(1f))
                    Stat(tr("Waiting"), "${status.pending}", Modifier.weight(1f))
                    Stat(tr("Daily limit"), "${c.dailyCap}", Modifier.weight(1f))
                }
                if (c.pausedByServer) {
                    Spacer(Modifier.height(12.dp))
                    Text(tr("Paused from the dashboard. Resume it there."), style = Type.Small, color = Rc.Warn)
                }
            }

            RCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
                ToggleRow(
                    Icons.Rounded.Payments, tr("Payment confirmation"),
                    tr("Send each bank payment (amount, payer, reference; never the balance) to your dashboard so your website can confirm orders"),
                    c.sharePayments, vm::setSharePayments,
                )
                Divider()
                ToggleRow(Icons.Rounded.Pause, tr("Pause sending"), tr("Messages wait on the server until you resume"), c.pausedLocally, vm::setGatewayPaused)
                Divider()
                RowItem(Icons.AutoMirrored.Rounded.Send, tr("Sends from"), tr("The SIM chosen in Settings → SIM cards"))
                Divider()
                RowItem(Icons.Rounded.Schedule, tr("Spacing"), tr("One message every 8–12 seconds, never at night"))
            }

            if (!health.canSendSms || !health.batteryUnrestricted) {
                RCard {
                    Text(tr("Needs attention"), style = Type.BodyStrong, color = Rc.Warn)
                    Spacer(Modifier.height(6.dp))
                    if (!health.canSendSms) Text(tr("Allow Relayon to send SMS (Settings → Permissions & battery)."), style = Type.Small, color = Rc.TextSecondary)
                    if (!health.batteryUnrestricted) Text(tr("Set battery to Unrestricted so the gateway isn't stopped."), style = Type.Small, color = Rc.TextSecondary)
                }
            }

            RCard {
                Text(tr("Android may ask once"), style = Type.BodyStrong, color = Rc.Ink)
                Spacer(Modifier.height(6.dp))
                Text(
                    tr("After about 30 messages Android asks “Relayon is sending a large number of SMS”. Tick “Remember my choice” and tap Allow, so sending isn't interrupted."),
                    style = Type.Small, color = Rc.TextSecondary,
                )
            }

            SecondaryButton(tr("Unlink this phone"), icon = Icons.Rounded.LinkOff, modifier = Modifier.fillMaxWidth(), onClick = { confirmUnlink = true })
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Icon(Icons.Rounded.Business, null, tint = Rc.TextMuted, modifier = Modifier.width(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Bank payment forwarding keeps working on its own."), style = Type.Small, color = Rc.TextMuted)
            }
        }

        if (confirmUnlink) {
            AlertDialog(
                onDismissRequest = { confirmUnlink = false },
                containerColor = Rc.Elevated,
                title = { Text(tr("Unlink this phone?"), color = Rc.Ink) },
                text = { Text(tr("It stops sending your business messages. Messages not sent yet go back to the dashboard."), color = Rc.TextSecondary) },
                confirmButton = { TextButton(onClick = { confirmUnlink = false; vm.unlinkGateway() }) { Text(tr("Unlink"), color = Rc.Error) } },
                dismissButton = { TextButton(onClick = { confirmUnlink = false }) { Text(tr("Cancel"), color = Rc.Ink) } },
            )
        }
    }
}

private fun Modifier.padding4() = this.then(Modifier.padding(vertical = 4.dp))

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = Type.MonoMedium.copy(fontSize = Type.MonoLarge.fontSize * 0.75f), color = Rc.Ink)
        Text(label, style = Type.Small, color = Rc.TextMuted)
    }
}
