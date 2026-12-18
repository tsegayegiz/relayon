package com.relayon.app.ui.settings

import com.relayon.app.ui.tr
import com.relayon.app.ui.trf
import com.relayon.app.ui.trp
import com.relayon.app.core.SimInfo
import com.relayon.app.core.Sims
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CellTower
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.automirrored.rounded.ShortText
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.relayon.app.BuildConfig
import com.relayon.app.core.DeviceHealth
import com.relayon.app.core.SystemChecks
import com.relayon.app.data.BankRule
import com.relayon.app.data.Settings
import com.relayon.app.ui.MainViewModel
import com.relayon.app.ui.components.Divider
import com.relayon.app.ui.components.PrimaryButton
import com.relayon.app.ui.components.RCard
import com.relayon.app.ui.components.RTextField
import com.relayon.app.ui.components.RelayonMark
import com.relayon.app.ui.components.RowItem
import com.relayon.app.ui.components.SectionLabel
import com.relayon.app.ui.components.StatusDot
import com.relayon.app.ui.components.ToggleRow
import com.relayon.app.ui.onboarding.BatteryPanel
import com.relayon.app.ui.onboarding.PermissionsPanel
import com.relayon.app.ui.onboarding.StaffNumbersEditor
import com.relayon.app.ui.onboarding.TelegramSetup
import com.relayon.app.ui.theme.Rc
import com.relayon.app.ui.theme.Type
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(settings: Settings, health: DeviceHealth, sims: List<SimInfo>, vm: MainViewModel, open: (String) -> Unit, contentPadding: PaddingValues) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp)
            .padding(horizontal = 20.dp),
    ) {
        Text(tr("Settings"), style = Type.Display, color = Rc.Ink, modifier = Modifier.padding(vertical = 8.dp))
        Spacer(Modifier.height(12.dp))

        SectionLabel(tr("Forwarding"))
        RCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
            // Switch = on/off; the rest of the row opens its setup. A switch that is on but has
            // nowhere to send says so in amber instead of looking like it works.
            ToggleRow(
                Icons.Rounded.Sms, tr("Staff SMS"),
                when {
                    !settings.smsEnabled -> tr("Off")
                    settings.recipients.isEmpty() -> tr("No numbers yet · tap to add")
                    else -> trp("{n} number(s)", settings.recipients.size, "{n} number", "{n} numbers") + " · " + tr("tap to change")
                },
                settings.smsEnabled, vm::setSmsEnabled,
                subtitleColor = if (settings.smsEnabled && settings.recipients.isEmpty()) Rc.Warn else Rc.TextSecondary,
                onClick = { open("staff") },
            )
            Divider()
            ToggleRow(
                Icons.AutoMirrored.Rounded.Send, tr("Telegram"),
                when {
                    !settings.telegramEnabled -> tr("Off")
                    settings.telegramReady -> settings.chatTitle.ifBlank { tr("Connected") } + " · @" + settings.botUsername
                    else -> tr("Not connected · tap to connect")
                },
                settings.telegramEnabled, vm::setTelegramEnabled,
                subtitleColor = if (settings.telegramEnabled && !settings.telegramReady) Rc.Warn else Rc.TextSecondary,
                onClick = { open("telegram") },
            )
            Divider()
            ToggleRow(Icons.AutoMirrored.Rounded.ShortText, tr("Short SMS summary"), tr("1 SMS with amount, payer and reference. Avoids network filtering"), settings.smsSummary, vm::setSmsSummary)
            if (settings.smsSummary) {
                Text(tr("What staff receive").uppercase(), style = Type.Label, color = Rc.TextMuted, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                Text(
                    com.relayon.app.relay.Messages.staffSummary(previewAlert, dayNumber = 5),
                    style = Type.MonoSmall, color = Rc.Ink,
                    modifier = Modifier.fillMaxWidth().background(Rc.Bg, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                        .border(1.dp, Rc.BorderSubtle, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(12.dp),
                )
                Spacer(Modifier.height(12.dp))
            }
            if (!settings.smsSummary) {
                Divider()
                ToggleRow(Icons.AutoMirrored.Rounded.Label, tr("Bank name in SMS"), tr("Adds [CBE] before the forwarded text"), settings.prefixBankName, vm::setPrefixBankName)
            }
            Divider()
            RowItem(
                Icons.Rounded.SimCard, tr("SIM cards"),
                tr("Watch") + ": " + (sims.firstOrNull { it.subscriptionId == settings.watchSimId }?.let { "SIM " + it.slot } ?: tr("All")) +
                    "  ·  " + tr("Send") + ": " + (sims.firstOrNull { it.subscriptionId == settings.sendSimId }?.let { "SIM " + it.slot } ?: tr("Same SIM")),
                onClick = { open("sim") },
            )
        }

        SectionLabel(tr("Business messaging"), Modifier.padding(top = 14.dp))
        RCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
            val gw by vm.gatewayConfig.collectAsStateWithLifecycle()
            val gs by vm.gatewayStatus.collectAsStateWithLifecycle()
            RowItem(
                Icons.Rounded.CellTower, tr("SMS gateway"),
                when {
                    gw?.linked != true -> tr("Send reminders for your business from this SIM")
                    gw?.paused == true -> tr("Paused")
                    gs.link == com.relayon.app.gateway.GatewayLink.ONLINE -> trf("Online · {n} sent today", "n" to gs.sentToday)
                    else -> tr("Offline, will retry")
                },
                onClick = { open("gateway") },
            )
        }

        SectionLabel(tr("Banks & safety"), Modifier.padding(top = 14.dp))
        RCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
            RowItem(Icons.Rounded.AccountBalance, tr("Bank senders"), trf("{n} active", "n" to settings.banks.count { it.enabled }), onClick = { open("banks") })
            Divider()
            ToggleRow(Icons.AutoMirrored.Rounded.CallMade, tr("Incoming money only"), tr("Don't forward money you send or withdraw"), settings.incomingOnly, vm::setIncomingOnly)
            Divider()
            ToggleRow(
                Icons.AutoMirrored.Rounded.HelpOutline, tr("Forward unclear bank messages"),
                tr("Off: only money received goes to staff. Unclear messages wait in Activity"),
                settings.forwardUnclear, vm::setForwardUnclear,
            )
            Divider()
            ToggleRow(Icons.Rounded.Shield, tr("Warn about fake SMS"), tr("Only a warning on this phone. Never forwarded"), settings.warnSuspicious, vm::setWarnSuspicious)
            Divider()
            RowItem(Icons.Rounded.VerifiedUser, tr("One-time codes are never forwarded"), tr("Login and transfer codes stay on this phone")) {}
        }

        SectionLabel(tr("Reliability"), Modifier.padding(top = 14.dp))
        RCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
            RowItem(Icons.Rounded.BatteryChargingFull, tr("Permissions & battery"), if (health.smsPermissions && health.batteryUnrestricted) tr("All good") else tr("Needs attention"), onClick = { open("system") }) {
                StatusDot(if (health.smsPermissions && health.batteryUnrestricted) Rc.Ok else Rc.Warn)
            }
            Divider()
            ToggleRow(
                Icons.Rounded.Summarize, tr("End-of-day summary"),
                tr("Payments and total, by SMS to staff and in Telegram"),
                settings.dailySummary, vm::setDailySummary,
            )
            if (settings.dailySummary) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 54.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(18, 19, 20, 21, 22).forEach { h ->
                        val on = settings.summaryHour == h
                        Text(
                            if (h > 12) "${h - 12} PM" else "$h AM",
                            style = Type.Small, color = if (on) Rc.Bg else Rc.TextSecondary,
                            modifier = Modifier.clip(CircleShape).background(if (on) Rc.Ink else Rc.Card)
                                .clickable { vm.setSummaryHour(h) }.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            Divider()
            ToggleRow(Icons.Rounded.FavoriteBorder, tr("Daily check-in"), tr("A morning “Relayon is running” post in Telegram"), settings.heartbeatEnabled, vm::setHeartbeat)
            Divider()
            RowItem(Icons.Rounded.Science, tr("Send a test payment"), tr("A fake CBE payment, marked TEST everywhere"), onClick = vm::sendTestPayment)
        }

        SectionLabel(tr("Appearance"), Modifier.padding(top = 14.dp))
        RCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
            ToggleRow(Icons.Rounded.LightMode, tr("Day mode"), tr("White background for bright shops"), settings.dayMode, vm::setDayMode)
            Divider()
            RowItem(Icons.Rounded.Translate, tr("Language"), null) {
                LanguageSwitch(settings.language, vm::setLanguage)
            }
        }

        SectionLabel(tr("Security"), Modifier.padding(top = 14.dp))
        RCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
            RowItem(Icons.Rounded.Lock, tr("Settings PIN"), if (settings.hasPin) tr("On. Staff can't change where payments go") else tr("Off"), onClick = { open("pin") })
        }

        SectionLabel(tr("About"), Modifier.padding(top = 14.dp))
        RCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
            RowItem(
                Icons.Rounded.SystemUpdate, tr("Check for updates"),
                "Relayon " + BuildConfig.VERSION_NAME, onClick = { vm.checkForUpdate(manual = true) },
            )
        }

        Spacer(Modifier.height(28.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            RelayonMark(22.dp, color = Rc.TextMuted)
            Spacer(Modifier.height(8.dp))
            Text("Relayon ${BuildConfig.VERSION_NAME}", style = Type.MonoSmall, color = Rc.TextMuted)
        }
    }
}

/** Sample payment used for the staff SMS preview. */
private val previewAlert = com.relayon.app.data.AlertEntity(
    sender = "CBE", bankName = "Commercial Bank of Ethiopia", body = "", kind = com.relayon.app.data.AlertKind.CREDIT,
    amount = "1,350.00", payer = "Abebe K.", reference = "FT26343K7Q2M", receivedAt = System.currentTimeMillis(),
    subscriptionId = -1, fingerprint = "", payerPhone = null, account = "4821",
)

@Composable
fun SubPage(title: String, subtitle: String? = null, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(Rc.Bg).statusBarsPadding().imePadding()) {
        Box(
            Modifier.padding(start = 8.dp, top = 8.dp).size(48.dp).clip(CircleShape).clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back"), tint = Rc.Ink) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 40.dp)) {
            Text(title, style = Type.Headline, color = Rc.Ink, modifier = Modifier.padding(top = 4.dp))
            if (subtitle != null) {
                Spacer(Modifier.height(8.dp))
                Text(subtitle, style = Type.Small, color = Rc.TextSecondary)
            }
            Spacer(Modifier.height(24.dp))
            content()
        }
    }
}

@Composable
fun StaffPage(settings: Settings, vm: MainViewModel, onBack: () -> Unit) =
    SubPage(tr("Staff numbers"), tr("Up to 5 phones get every payment SMS."), onBack) {
        StaffNumbersEditor(settings.recipients, vm::setRecipients)
    }

@Composable
fun TelegramPage(settings: Settings, vm: MainViewModel, onBack: () -> Unit) =
    SubPage(tr("Telegram"), tr("Your bot token is encrypted on this phone and only ever sent to Telegram."), onBack) {
        TelegramSetup(settings, vm)
    }

@Composable
fun SystemPage(health: DeviceHealth, vm: MainViewModel, onBack: () -> Unit) =
    SubPage(tr("Permissions & battery"), tr("Everything Relayon needs to work in the background."), onBack) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PermissionsPanel(health, vm::refreshHealth)
            BatteryPanel(health)
        }
    }

@Composable
fun BanksPage(settings: Settings, vm: MainViewModel, onBack: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var sender by rememberSaveable { mutableStateOf("") }
    SubPage(tr("Bank senders"), tr("Only SMS from these senders are forwarded. If your bank's messages don't show up, add the exact sender name you see in your SMS app."), onBack) {
        RCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
            settings.banks.forEachIndexed { i, b ->
                if (i > 0) Divider()
                ToggleRow(Icons.Rounded.AccountBalance, b.name, b.senders.joinToString(" · "), b.enabled, onChange = { on ->
                    vm.setBanks(settings.banks.toMutableList().also { it[i] = b.copy(enabled = on) })
                })
            }
        }
        Spacer(Modifier.height(20.dp))
        SectionLabel(tr("Add a sender"))
        RCard {
            RTextField(name, { name = it }, tr("Bank name"), placeholder = "e.g. Awash Bank")
            Spacer(Modifier.height(10.dp))
            RTextField(sender, { sender = it }, tr("Sender shown in SMS app"), placeholder = "e.g. AwashBank", mono = true)
            Spacer(Modifier.height(14.dp))
            PrimaryButton(tr("Add sender"), icon = Icons.Rounded.Add, enabled = name.isNotBlank() && sender.isNotBlank(), onClick = {
                val existing = settings.banks.indexOfFirst { it.name.equals(name.trim(), true) }
                val list = settings.banks.toMutableList()
                if (existing >= 0) {
                    val b = list[existing]
                    list[existing] = b.copy(senders = (b.senders + sender.trim()).distinct(), enabled = true)
                } else {
                    list += BankRule(name.trim(), listOf(sender.trim()), true)
                }
                vm.setBanks(list)
                name = ""; sender = ""
            })
        }
    }
}

/** PIN setup / removal page. */
@Composable
fun PinPage(settings: Settings, vm: MainViewModel, onBack: () -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    SubPage(tr("Settings PIN"), tr("Stops staff from changing where payments are forwarded."), onBack) {
        if (settings.hasPin) {
            RCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Key, null, tint = Rc.Ok)
                    Spacer(Modifier.width(12.dp))
                    Text(tr("A PIN is set"), style = Type.BodyStrong, color = Rc.Ink)
                }
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton(tr("Remove PIN"), onClick = { vm.setPin(null); onBack() })
        } else {
            Text(if (first == null) tr("Choose a 4-digit PIN") else tr("Enter it again"), style = Type.Title, color = Rc.Ink, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            message?.let { Spacer(Modifier.height(6.dp)); Text(it, style = Type.Small, color = Rc.Warn, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
            Spacer(Modifier.height(20.dp))
            PinPad { pin ->
                val f = first
                when {
                    f == null -> { first = pin; message = null; true }
                    f == pin -> { vm.setPin(pin); onBack(); true }
                    else -> { first = null; message = tr("PINs didn't match. Try again."); false }
                }
            }
        }
    }
}

/** Lock screen in front of Settings when a PIN is set. */
@Composable
fun PinGate(vm: MainViewModel, onUnlocked: () -> Unit, contentPadding: PaddingValues) {
    val scope = rememberCoroutineScope()
    val activity = LocalContext.current as? FragmentActivity
    val canUseBiometric = remember(activity) {
        activity != null && BiometricManager.from(activity)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
    }
    LaunchedEffect(Unit) { if (canUseBiometric) activity?.let { promptBiometric(it, onUnlocked) } }
    var error by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().padding(contentPadding).padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.Lock, null, tint = Rc.Ink, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(14.dp))
        Text(tr("Enter PIN"), style = Type.Headline, color = Rc.Ink)
        Spacer(Modifier.height(6.dp))
        Text(if (error) tr("Wrong PIN") else tr("Settings are locked by the owner"), style = Type.Small, color = if (error) Rc.Error else Rc.TextSecondary)
        Spacer(Modifier.height(28.dp))
        PinPad { pin ->
            scope.launch {
                if (vm.checkPin(pin)) onUnlocked() else error = true
            }
            true
        }
        if (canUseBiometric) {
            Spacer(Modifier.height(20.dp))
            com.relayon.app.ui.components.SecondaryButton(
                tr("Use fingerprint"), icon = Icons.Rounded.Fingerprint,
                onClick = { activity?.let { promptBiometric(it, onUnlocked) } },
            )
        }
    }
}

/** Fingerprint / face unlock as a faster alternative to the PIN. */
private fun promptBiometric(activity: FragmentActivity, onSuccess: () -> Unit) {
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        },
    )
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle(tr("Unlock Relayon settings"))
            .setNegativeButtonText(tr("Enter PIN"))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build(),
    )
}

@Composable
fun LanguageSwitch(current: String, onChange: (String) -> Unit) {
    Row(
        Modifier.background(Rc.Card, CircleShape).border(1.dp, Rc.BorderSubtle, CircleShape).padding(3.dp),
    ) {
        listOf("en" to "EN", "am" to "አማ").forEach { (code, label) ->
            val on = current == code
            Text(
                label, style = Type.Small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                color = if (on) Rc.Bg else Rc.TextSecondary,
                modifier = Modifier.background(if (on) Rc.Ink else Rc.Card, CircleShape).clickable { onChange(code) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

/** Choose which SIM sends staff SMS, and test each one. */
@Composable
fun SimPage(settings: Settings, sims: List<SimInfo>, vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshHealth() }
    SubPage(tr("SIM cards"), tr("Choose which SIM to watch for bank SMS, and which SIM sends forwards to your staff."), onBack) {
        if (!Sims.canList(context)) {
            RCard {
                Text(tr("Allow Relayon to see your SIM cards to choose one."), style = Type.Small, color = Rc.TextSecondary)
                Spacer(Modifier.height(14.dp))
                com.relayon.app.ui.components.SecondaryButton(tr("Allow"), onClick = { launcher.launch(Manifest.permission.READ_PHONE_STATE) })
            }
            return@SubPage
        }
        SectionLabel(tr("Watch bank SMS on"))
        RCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
            SimOption(tr("All SIM cards"), null, settings.watchSimId < 0) { vm.setWatchSim(-1) }
            sims.forEach { sim ->
                Divider()
                SimOption(sim.label, null, settings.watchSimId == sim.subscriptionId) { vm.setWatchSim(sim.subscriptionId) }
            }
        }
        Spacer(Modifier.height(8.dp))
        InfoNote(tr("Pick the SIM registered with your bank. Bank SMS on other SIMs are ignored."))

        SectionLabel(tr("Send forwards from"), Modifier.padding(top = 18.dp))
        RCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
            SimOption(tr("Same SIM the bank SMS came in on"), null, settings.sendSimId < 0) { vm.setSendSim(-1) }
            sims.forEach { sim ->
                Divider()
                SimOption(sim.label, sim, settings.sendSimId == sim.subscriptionId, onTest = { vm.sendTestSms(sim) }) { vm.setSendSim(sim.subscriptionId) }
            }
        }
        Spacer(Modifier.height(8.dp))
        InfoNote(tr("Use a SIM with an SMS package. Tap Send test SMS to check it works."))
    }
}

@Composable
private fun SimOption(title: String, sim: SimInfo?, selected: Boolean, onTest: (() -> Unit)? = null, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onSelect).padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).border(1.5.dp, if (selected) Rc.Ink else Rc.BorderStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (selected) Box(Modifier.size(11.dp).clip(CircleShape).background(Rc.Ink)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.BodyStrong, color = Rc.Ink)
        }
        if (sim != null && onTest != null) {
            Text(
                tr("Send test SMS"), style = Type.Small, color = Rc.Ink,
                modifier = Modifier.border(1.dp, Rc.BorderStrong, CircleShape).clickable(onClick = onTest)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}

/** Four dots and a calm number pad. [onComplete] returns false to shake and clear. */
@Composable
fun PinPad(onComplete: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    fun press(d: String) {
        if (pin.length >= 4) return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        pin += d
        if (pin.length == 4) {
            val ok = onComplete(pin)
            scope.launch {
                if (!ok) for (x in listOf(14f, -14f, 9f, -9f, 0f)) shake.animateTo(x, tween(50))
                pin = ""
            }
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.graphicsLayer { translationX = shake.value }, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            repeat(4) { i ->
                Box(
                    Modifier.size(14.dp).clip(CircleShape)
                        .background(if (i < pin.length) Rc.Ink else Rc.Bg)
                        .border(1.5.dp, if (i < pin.length) Rc.Ink else Rc.BorderStrong, CircleShape),
                )
            }
        }
        Spacer(Modifier.height(32.dp))
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "<")
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.width(280.dp)) {
            keys.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { k ->
                        Box(
                            Modifier.weight(1f).aspectRatio(1.5f).clip(CircleShape)
                                .then(if (k.isNotEmpty()) Modifier.background(Rc.Elevated).border(1.dp, Rc.BorderSubtle, CircleShape) else Modifier)
                                .clickable(enabled = k.isNotEmpty()) { if (k == "<") pin = pin.dropLast(1) else press(k) },
                            contentAlignment = Alignment.Center,
                        ) {
                            when (k) {
                                "<" -> Icon(Icons.AutoMirrored.Rounded.Backspace, "Delete", tint = Rc.TextSecondary, modifier = Modifier.size(20.dp))
                                "" -> {}
                                else -> Text(k, style = Type.MonoMedium.copy(fontSize = Type.Title.fontSize * 1.2f), color = Rc.Ink)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InfoNote(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.Info, null, tint = Rc.TextMuted, modifier = Modifier.size(16.dp).padding(top = 2.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = Type.Small, color = Rc.TextMuted)
    }
}
