package com.relayon.app.ui.onboarding

import com.relayon.app.ui.tr
import com.relayon.app.ui.trp
import com.relayon.app.ui.settings.LanguageSwitch
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.relayon.app.core.DeviceHealth
import com.relayon.app.data.Settings
import com.relayon.app.ui.MainViewModel
import com.relayon.app.ui.components.IconTile
import com.relayon.app.ui.components.PrimaryButton
import com.relayon.app.ui.components.PulsingMark
import com.relayon.app.ui.components.RCard
import com.relayon.app.ui.components.StepBar
import com.relayon.app.ui.theme.Rc
import com.relayon.app.ui.theme.Type

private const val STEPS = 6

@Composable
fun OnboardingScreen(vm: MainViewModel, settings: Settings, health: DeviceHealth) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = step > 0) { step-- }

    Column(
        Modifier.fillMaxSize().background(Rc.Bg).statusBarsPadding().navigationBarsPadding().imePadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            StepBar(STEPS, step, Modifier.weight(1f))
            if (step in 2..4) {
                Spacer(Modifier.width(16.dp))
                Text(tr("Skip"), style = Type.Small, color = Rc.TextSecondary, modifier = Modifier.clickable { step++ }.padding(6.dp))
            }
        }

        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally { it / 5 * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it / 5 * dir } + fadeOut())
            },
            modifier = Modifier.weight(1f),
            label = "onboarding",
        ) { s ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
                when (s) {
                    0 -> Welcome(settings.language, vm::setLanguage)
                    1 -> StepPage(tr("Allow access"), tr("Relayon needs these to see bank SMS and forward them.")) {
                        PermissionsPanel(health, vm::refreshHealth)
                    }
                    2 -> StepPage(tr("Keep it running"), tr("So forwarding works with the screen off and the app closed.")) {
                        BatteryPanel(health)
                    }
                    3 -> StepPage(tr("Staff phones"), tr("Who should get an SMS when a payment arrives?")) {
                        StaffNumbersEditor(settings.recipients, vm::setRecipients)
                    }
                    4 -> StepPage(tr("Telegram group"), tr("Payments are also posted to your private staff group.")) {
                        TelegramSetup(settings, vm)
                    }
                    else -> Done(settings, health)
                }
                Spacer(Modifier.height(24.dp))
            }
        }

        val canContinue = when (step) {
            1 -> health.smsPermissions
            else -> true
        }
        PrimaryButton(
            text = when (step) {
                0 -> tr("Get started")
                STEPS - 1 -> tr("Open dashboard")
                else -> tr("Continue")
            },
            icon = Icons.AutoMirrored.Rounded.ArrowForward,
            enabled = canContinue,
            onClick = { if (step < STEPS - 1) step++ else vm.finishOnboarding() },
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
        )
    }
}

@Composable
private fun StepPage(title: String, subtitle: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(20.dp))
    Text(title, style = Type.Display, color = Rc.Ink)
    Spacer(Modifier.height(10.dp))
    Text(subtitle, style = Type.Body, color = Rc.TextSecondary)
    Spacer(Modifier.height(28.dp))
    content()
}

@Composable
private fun Welcome(language: String, onLanguage: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { LanguageSwitch(language, onLanguage) }
    Spacer(Modifier.height(4.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { PulsingMark(80.dp, active = true) }
    Spacer(Modifier.height(12.dp))
    Text(tr("Payments,\nrelayed."), style = Type.Display.copy(fontSize = Type.Display.fontSize * 1.2f), color = Rc.Ink)
    Spacer(Modifier.height(14.dp))
    Text(
        tr("When a customer pays, your bank sends an SMS to this phone. Relayon forwards it to your staff in seconds, automatically."),
        style = Type.Body, color = Rc.TextSecondary,
    )
    Spacer(Modifier.height(28.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Feature(Icons.Rounded.Sms, tr("SMS to staff"), tr("Straight from this phone's SIM. Works without internet."))
        Feature(Icons.AutoMirrored.Rounded.Send, tr("Telegram group"), tr("Posted with amount, payer and reference."))
        Feature(Icons.Rounded.WifiOff, tr("Never lost"), tr("Saved first, then retried until it's delivered."))
        Feature(Icons.Rounded.Shield, tr("Fake-SMS warning"), tr("Flags payment messages that don't come from a bank."))
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, body: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = Type.BodyStrong, color = Rc.Ink)
            Text(body, style = Type.Small, color = Rc.TextSecondary)
        }
    }
}

@Composable
private fun Done(settings: Settings, health: DeviceHealth) {
    Spacer(Modifier.height(20.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { PulsingMark(72.dp, active = true, ringColor = Rc.Ok) }
    Spacer(Modifier.height(8.dp))
    Text(tr("You're live."), style = Type.Display, color = Rc.Ink)
    Spacer(Modifier.height(10.dp))
    Text(
        tr("You can close the app now. Relayon wakes up on its own whenever a bank SMS arrives."),
        style = Type.Body, color = Rc.TextSecondary,
    )
    Spacer(Modifier.height(24.dp))
    RCard(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
        CheckRow(Icons.Rounded.Sms, tr("SMS access"), if (health.smsPermissions) tr("Ready") else tr("Not allowed"), health.smsPermissions)
        CheckRow(Icons.Rounded.Shield, tr("Background"), if (health.batteryUnrestricted) tr("Unrestricted") else tr("May be paused by Android"), health.batteryUnrestricted)
        CheckRow(
            Icons.Rounded.Sms, tr("Staff SMS"),
            if (settings.recipients.isEmpty()) tr("No numbers yet") else trp("{n} number(s)", settings.recipients.size, "{n} number", "{n} numbers"),
            settings.recipients.isNotEmpty(),
        )
        CheckRow(Icons.AutoMirrored.Rounded.Send, tr("Telegram"), if (settings.telegramReady) settings.chatTitle else tr("Not connected"), settings.telegramReady)
    }
}
