package com.relayon.app.ui.onboarding

import android.content.Intent
import android.provider.ContactsContract
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import com.relayon.app.ui.components.PrimaryButton
import com.relayon.app.ui.tr
import com.relayon.app.ui.trf
import com.relayon.app.core.Sims
import androidx.compose.material.icons.rounded.SimCard
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Outbox
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import com.relayon.app.core.DeviceHealth
import com.relayon.app.core.SystemChecks
import com.relayon.app.data.Settings
import com.relayon.app.relay.TgChat
import com.relayon.app.ui.MainViewModel
import com.relayon.app.ui.components.Divider
import com.relayon.app.ui.components.IconTile
import com.relayon.app.ui.components.RCard
import com.relayon.app.ui.components.RTextField
import com.relayon.app.ui.components.SecondaryButton
import com.relayon.app.ui.components.StatusDot
import com.relayon.app.ui.theme.Rc
import com.relayon.app.ui.theme.Type
import kotlinx.coroutines.launch

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Accepts 09…, 07…, 9…, 2519… or +… and returns +251… (or the international number as typed). */
fun normalizePhone(input: String): String? {
    val d = input.filter { it.isDigit() || it == '+' }
    return when {
        Regex("^0[79]\\d{8}$").matches(d) -> "+251" + d.drop(1)
        Regex("^[79]\\d{8}$").matches(d) -> "+251$d"
        Regex("^251[79]\\d{8}$").matches(d) -> "+$d"
        Regex("^\\+\\d{8,15}$").matches(d) -> d
        else -> null
    }
}

@Composable
private fun CheckBadge(done: Boolean) {
    Box(
        Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(if (done) Rc.Ok.copy(alpha = 0.14f) else Color.Transparent)
            .border(1.dp, if (done) Rc.Ok.copy(alpha = 0.5f) else Rc.BorderStrong, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (done) Icon(Icons.Rounded.Check, null, tint = Rc.Ok, modifier = Modifier.size(16.dp))
    }
}

@Composable
fun CheckRow(icon: ImageVector, title: String, body: String, done: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.BodyStrong, color = Rc.Ink)
            Text(body, style = Type.Small, color = Rc.TextSecondary)
        }
        Spacer(Modifier.width(10.dp))
        CheckBadge(done)
    }
}

/** SMS + notification permissions, including the "restricted settings" rescue for installed APKs. */
@Composable
fun PermissionsPanel(health: DeviceHealth, onChanged: () -> Unit) {
    val context = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        asked = true
        onChanged()
    }
    val activity = context.findActivity()
    val blocked = asked && !health.smsPermissions && activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECEIVE_SMS)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RCard(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
            CheckRow(Icons.Rounded.MarkEmailRead, tr("Read incoming bank SMS"), tr("Only bank senders are used. Personal messages are ignored."), health.canReceiveSms)
            Divider()
            CheckRow(Icons.Rounded.Outbox, tr("Send SMS to your staff"), tr("Forwards go out from this phone's SIM."), health.canSendSms)
            Divider()
            CheckRow(Icons.Rounded.Notifications, tr("Notifications"), tr("Warns you about fake payment SMS and problems."), health.canNotify)
            Divider()
            CheckRow(Icons.Rounded.SimCard, tr("See your SIM cards"), tr("So you can choose which SIM sends the forwards."), Sims.canList(LocalContext.current))
        }
        if (!health.smsPermissions || !health.canNotify || !Sims.canList(context)) {
            SecondaryButton(
                text = tr("Allow permissions"),
                icon = Icons.Rounded.Lock,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val perms = buildList {
                        add(Manifest.permission.RECEIVE_SMS)
                        add(Manifest.permission.SEND_SMS)
                        add(Manifest.permission.READ_PHONE_STATE)
                        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    launcher.launch(perms.toTypedArray())
                },
            )
        }
        AnimatedVisibility(blocked) {
            RCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(Rc.Warn)
                    Spacer(Modifier.width(10.dp))
                    Text(tr("Android blocked the SMS permission"), style = Type.BodyStrong, color = Rc.Ink)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Apps installed from a file need one extra step. Open App info, tap ⋮ in the top-right corner, " +
                        "choose “Allow restricted settings”, then come back and tap Allow again.",
                    style = Type.Small,
                    color = Rc.TextSecondary,
                )
                Spacer(Modifier.height(14.dp))
                SecondaryButton(tr("Open App info"), onClick = { context.startActivity(SystemChecks.appDetailsIntent(context)) })
            }
        }
    }
}

/** Battery exemption and phone-maker auto-start, the two things that most often stop background apps. */
@Composable
fun BatteryPanel(health: DeviceHealth) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RCard(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
            CheckRow(Icons.Rounded.BatteryChargingFull, tr("Unrestricted battery"), tr("Android won't put Relayon to sleep."), health.batteryUnrestricted)
        }
        if (!health.batteryUnrestricted) {
            SecondaryButton(
                tr("Allow background use"),
                icon = Icons.Rounded.BatteryChargingFull,
                modifier = Modifier.fillMaxWidth(),
                onClick = { runCatching { context.startActivity(SystemChecks.batteryExemptionIntent(context)) } },
            )
        }
        RCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Rounded.RocketLaunch)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(trf("Auto-start on {brand}", "brand" to SystemChecks.manufacturer), style = Type.BodyStrong, color = Rc.Ink)
                    Text(tr("Your phone maker has its own switch."), style = Type.Small, color = Rc.TextSecondary)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(SystemChecks.brandTip(), style = Type.Small, color = Rc.TextSecondary)
            Spacer(Modifier.height(14.dp))
            SecondaryButton(tr("Open phone settings"), onClick = { runCatching { context.startActivity(SystemChecks.autoStartIntent(context)) } })
        }
    }
}

@Composable
fun StaffNumbersEditor(numbers: List<String>, onChange: (List<String>) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (numbers.isNotEmpty()) {
            RCard(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
                numbers.forEachIndexed { i, n ->
                    if (i > 0) Divider()
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Rounded.PhoneAndroid, size = 36.dp)
                        Spacer(Modifier.width(14.dp))
                        Text(n, style = Type.MonoMedium.copy(fontSize = Type.Body.fontSize), color = Rc.Ink, modifier = Modifier.weight(1f))
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).clickable { onChange(numbers - n) },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Close, tr("Remove"), tint = Rc.TextMuted, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
        if (numbers.size < 5) {
            fun add(raw: String) {
                val n = normalizePhone(raw)
                when {
                    n == null -> { input = raw; error = tr("Enter a number like 0911223344") }
                    n in numbers -> error = tr("Already added")
                    else -> { onChange(numbers + n); input = ""; error = null }
                }
            }
            // The system contact picker hands back only the chosen number, so no contacts permission is needed.
            val context = LocalContext.current
            val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
                val uri = res.data?.data ?: return@rememberLauncherForActivityResult
                runCatching {
                    context.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }.getOrNull()?.let(::add)
            }
            RTextField(
                value = input,
                onValueChange = { input = it; error = null },
                label = tr("Staff phone number"),
                placeholder = "09 11 22 33 44",
                keyboardType = KeyboardType.Phone,
                mono = true,
                error = error,
                hint = tr("Example: 0911223344 or +251911223344"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    tr("Pick from contacts"), icon = Icons.Rounded.Contacts, modifier = Modifier.weight(1f),
                    onClick = {
                        runCatching {
                            pickContact.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
                        }
                    },
                )
                PrimaryButton(
                    tr("Add"), enabled = input.isNotBlank(), icon = Icons.Rounded.Add,
                    modifier = Modifier.weight(1f).height(52.dp),
                    onClick = { add(input) },
                )
            }
        }
        Text(
            tr("Each payment SMS is forwarded to every number here. Normal SMS charges apply on this phone's SIM."),
            style = Type.Small,
            color = Rc.TextMuted,
        )
    }
}

/** Three-step Telegram connection: bot token → find group → test. */
@Composable
fun TelegramSetup(settings: Settings, vm: MainViewModel) {
    val scope = rememberCoroutineScope()
    var token by rememberSaveable { mutableStateOf("") }
    var tokenError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var groups by remember { mutableStateOf<List<TgChat>?>(null) }
    var groupError by remember { mutableStateOf<String?>(null) }
    val botConnected = settings.botToken.isNotBlank()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Step 1 - bot
        RCard {
            StepHeader(1, tr("Connect your bot"), done = botConnected)
            Spacer(Modifier.height(10.dp))
            if (botConnected) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Rounded.SmartToy, size = 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("@" + settings.botUsername, style = Type.MonoMedium.copy(fontSize = Type.Body.fontSize), color = Rc.Ink, modifier = Modifier.weight(1f))
                    Text(tr("Change"), style = Type.Small, color = Rc.TextSecondary, modifier = Modifier.clickable { vm.disconnectTelegram() }.padding(8.dp))
                }
            } else {
                Text(
                    tr("In Telegram, open @BotFather, send /newbot and follow the steps. Copy the token it gives you and paste it here."),
                    style = Type.Small, color = Rc.TextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                val clipboard = LocalClipboardManager.current
                RTextField(
                    token, { token = it; tokenError = null }, tr("Bot token"), placeholder = "123456789:AA…", mono = true, error = tokenError,
                    trailing = {
                        Text(
                            tr("Paste"), style = Type.Small.copy(fontWeight = FontWeight.SemiBold), color = Rc.Ink,
                            modifier = Modifier.clip(CircleShape)
                                .clickable { clipboard.getText()?.text?.trim()?.let { token = it; tokenError = null } }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                        )
                    },
                )
                Spacer(Modifier.height(12.dp))
                SecondaryButton(tr("Verify token"), loading = busy, enabled = token.isNotBlank(), onClick = {
                    scope.launch {
                        busy = true
                        tokenError = vm.connectBot(token)
                        if (tokenError == null) token = ""
                        busy = false
                    }
                })
            }
        }
        // Step 2 - group (dimmed until the bot is connected)
        RCard(Modifier.alpha(if (botConnected) 1f else 0.55f)) {
            StepHeader(2, tr("Choose the group"), done = settings.chatId.isNotBlank())
            Spacer(Modifier.height(10.dp))
            if (settings.chatId.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Rounded.Groups, size = 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(settings.chatTitle.ifBlank { tr("Telegram group") }, style = Type.BodyStrong, color = Rc.Ink, modifier = Modifier.weight(1f))
                    Text(tr("Change"), style = Type.Small, color = Rc.TextSecondary, modifier = Modifier.clickable { groups = null; vm.clearGroup() }.padding(8.dp))
                }
                Spacer(Modifier.height(12.dp))
                SecondaryButton(tr("Send test message"), loading = busy, onClick = { scope.launch { busy = true; vm.sendTelegramTest(); busy = false } })
            } else {
                Text(
                    if (botConnected) tr("Add your bot to the private staff group, then send /relayon in that group. Come back and tap Find group.")
                    else tr("Finish step 1 first."),
                    style = Type.Small, color = Rc.TextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                SecondaryButton(tr("Find group"), enabled = botConnected, loading = busy, onClick = {
                    scope.launch {
                        busy = true
                        vm.findGroups().fold(
                            onSuccess = { groups = it; groupError = if (it.isEmpty()) tr("No group found yet. Send /relayon in the group, then try again.") else null },
                            onFailure = { groupError = it.message },
                        )
                        busy = false
                    }
                })
                groupError?.let { Spacer(Modifier.height(10.dp)); Text(it, style = Type.Small, color = Rc.Warn) }
                groups?.takeIf { it.isNotEmpty() }?.let { list ->
                    Spacer(Modifier.height(12.dp))
                    list.forEach { chat ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, Rc.BorderStrong, RoundedCornerShape(14.dp))
                                .clickable { vm.selectGroup(chat) }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Groups, null, tint = Rc.Ink, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(chat.title, style = Type.BodyStrong, color = Rc.Ink, modifier = Modifier.weight(1f))
                            Text(tr("Use"), style = Type.Small, color = Rc.TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepHeader(n: Int, title: String, done: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(if (done) Rc.Ok.copy(alpha = 0.14f) else Rc.Card)
                .border(1.dp, if (done) Rc.Ok.copy(alpha = 0.5f) else Rc.BorderStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Rounded.Check, null, tint = Rc.Ok, modifier = Modifier.size(14.dp))
            else Text("$n", style = Type.MonoSmall, color = Rc.Ink)
        }
        Spacer(Modifier.width(12.dp))
        Text(title, style = Type.Title, color = Rc.Ink)
    }
}
