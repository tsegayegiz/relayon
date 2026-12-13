package com.relayon.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.relayon.app.data.AlertKind
import com.relayon.app.data.AlertWithDeliveries
import com.relayon.app.data.DeliveryStatus
import com.relayon.app.ui.components.StatusDot
import com.relayon.app.ui.components.showCard
import com.relayon.app.ui.components.headline
import com.relayon.app.ui.components.kindIcon
import com.relayon.app.ui.components.statusColor
import com.relayon.app.ui.components.subline
import com.relayon.app.ui.settings.SimPage
import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.relayon.app.ui.activity.ActivityScreen
import com.relayon.app.ui.activity.AlertSheet
import com.relayon.app.ui.home.HomeScreen
import com.relayon.app.ui.intro.IntroScreen
import com.relayon.app.ui.onboarding.OnboardingScreen
import com.relayon.app.ui.settings.BanksPage
import com.relayon.app.ui.settings.PinGate
import com.relayon.app.ui.settings.PinPage
import com.relayon.app.ui.settings.SettingsScreen
import com.relayon.app.ui.settings.StaffPage
import com.relayon.app.ui.settings.SystemPage
import com.relayon.app.ui.settings.TelegramPage
import com.relayon.app.ui.theme.Rc
import com.relayon.app.ui.theme.Type

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Rounded.Home),
    ACTIVITY("activity", "Activity", Icons.Rounded.Timeline),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings),
}

@Composable
fun RelayonRoot(vm: MainViewModel, showIntro: Boolean) {
    var introDone by rememberSaveable { mutableStateOf(!showIntro) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val health by vm.health.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize().background(Rc.Bg)) {
        val s = settings
        AnimatedContent(
            targetState = when {
                !introDone -> 0
                s == null -> 0
                !s.onboarded -> 1
                else -> 2
            },
            transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(250)) },
            label = "root",
        ) { screen ->
            when (screen) {
                0 -> IntroScreen(onDone = { introDone = true })
                1 -> if (s != null) OnboardingScreen(vm, s, health)
                else -> if (s != null) MainScaffold(vm)
            }
        }
    }
}

@Composable
private fun MainScaffold(vm: MainViewModel) {
    val nav = rememberNavController()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val health by vm.health.collectAsStateWithLifecycle()
    val alerts by vm.alerts.collectAsStateWithLifecycle()
    val online by vm.online.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val sims by vm.sims.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var openAlert by rememberSaveable { mutableLongStateOf(-1L) }
    var unlocked by rememberSaveable { mutableStateOf(false) }
    val s = settings ?: return

    LaunchedEffect(Unit) { vm.toasts.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { vm.checkForUpdate() }
    val update by vm.update.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    // First launch ever: remember this version quietly. After an update: show "Updated to …" once.
    LaunchedEffect(s.lastSeenVersion) { if (s.lastSeenVersion == 0) vm.markVersionSeen() }
    val justUpdated = s.lastSeenVersion in 1 until com.relayon.app.BuildConfig.VERSION_CODE

    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val isTopLevel = Tab.entries.any { it.route == route } || route == null

    fun go(tab: Tab) = nav.navigate(tab.route) {
        popUpTo(Tab.HOME.route) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    // A pairing QR opened from the camera app: go to the gateway page (behind the PIN when one is set).
    val pendingPairing by vm.pendingPairing.collectAsStateWithLifecycle()
    LaunchedEffect(pendingPairing, unlocked) {
        if (pendingPairing != null) {
            if (s.hasPin && !unlocked) go(Tab.SETTINGS) else nav.navigate("settings/gateway") { launchSingleTop = true }
        }
    }

    // Payment-arrived banner: only for payments that arrive while the app is open.
    val openedAt = remember { System.currentTimeMillis() - 5_000 }
    var bannerId by remember { mutableLongStateOf(-1L) }
    var shownId by rememberSaveable { mutableLongStateOf(-1L) }
    val haptics = LocalHapticFeedback.current
    val newest = alerts.firstOrNull()
    LaunchedEffect(newest?.alert?.id) {
        if (newest != null && newest.alert.id != shownId && newest.alert.receivedAt > openedAt) {
            shownId = newest.alert.id
            bannerId = newest.alert.id
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(6_000)
            if (bannerId == newest.alert.id) bannerId = -1L
        }
    }

    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Content scrolls underneath the floating bar, so leave room for it at the end of lists.
    val pad = PaddingValues(bottom = if (isTopLevel) navInset + 100.dp else 0.dp)

    Box(Modifier.fillMaxSize().background(Rc.Bg)) {
        NavHost(
            nav,
            startDestination = Tab.HOME.route,
            enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 12 } },
            exitTransition = { fadeOut(tween(160)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { it / 12 } },
        ) {
            composable(Tab.HOME.route) {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    if (justUpdated) {
                        com.relayon.app.ui.components.UpdatedNote(
                            com.relayon.app.BuildConfig.VERSION_NAME, onDismiss = { vm.markVersionSeen() },
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                    HomeScreen(
                        settings = s, health = health, online = online, today = today, alerts = alerts,
                        onOpenAlert = { openAlert = it },
                        onSeeAll = { go(Tab.ACTIVITY) },
                        onOpenSettings = { page -> if (page.isEmpty() || (s.hasPin && !unlocked)) go(Tab.SETTINGS) else nav.navigate("settings/$page") },
                        onTestPayment = vm::sendTestPayment,
                        contentPadding = pad,
                    )
                }
            }
            composable(Tab.ACTIVITY.route) {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    ActivityScreen(alerts, onOpenAlert = { openAlert = it }, onTestPayment = vm::sendTestPayment, contentPadding = pad)
                }
            }
            composable(Tab.SETTINGS.route) {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    if (s.hasPin && !unlocked) {
                        PinGate(vm, onUnlocked = { unlocked = true }, contentPadding = pad)
                    } else {
                        SettingsScreen(s, health, sims, vm, open = { nav.navigate("settings/$it") }, contentPadding = pad)
                    }
                }
            }
            composable("settings/staff") { StaffPage(s, vm) { nav.popBackStack() } }
            composable("settings/telegram") { TelegramPage(s, vm) { nav.popBackStack() } }
            composable("settings/banks") { BanksPage(s, vm) { nav.popBackStack() } }
            composable("settings/system") { SystemPage(health, vm) { nav.popBackStack() } }
            composable("settings/pin") { PinPage(s, vm) { nav.popBackStack() } }
            composable("settings/sim") { SimPage(s, sims, vm) { nav.popBackStack() } }
            composable("settings/gateway") { com.relayon.app.ui.settings.GatewayPage(vm, health) { nav.popBackStack() } }
        }

        AnimatedVisibility(
            isTopLevel,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            BottomBar(route ?: Tab.HOME.route) { go(it) }
        }

        val bannerItem = alerts.firstOrNull { it.alert.id == bannerId }
        val lastBanner = remember { mutableStateOf<AlertWithDeliveries?>(null) }
        if (bannerItem != null) lastBanner.value = bannerItem
        AnimatedVisibility(
            bannerItem != null,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = slideInVertically(spring(dampingRatio = 0.8f, stiffness = 400f)) { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
        ) {
            lastBanner.value?.let { item ->
                ArrivalBanner(item) { openAlert = item.alert.id; bannerId = -1L }
            }
        }

        AnimatedVisibility(
            update.showCard(),
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            com.relayon.app.ui.components.UpdateCard(
                update,
                onUpdate = { vm.startUpdate(it) },
                onLater = { vm.dismissUpdate() },
                onAllowInstalls = { runCatching { context.startActivity(com.relayon.app.core.Updater.installPermissionIntent(context)) } },
            )
        }

        SnackbarHost(
            snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = pad.calculateBottomPadding() + 8.dp),
        ) { data ->
            Snackbar(data, containerColor = Rc.Ink, contentColor = Rc.Bg, shape = CircleShape, modifier = Modifier.padding(horizontal = 20.dp))
        }
    }

    alerts.firstOrNull { it.alert.id == openAlert }?.let { item ->
        AlertSheet(item, onRetry = { vm.retry(item.alert.id) }, onDismiss = { openAlert = -1L })
    }
}

/** Slides down from the top when a payment arrives with the app open. Delivery ticks update live. */
@Composable
private fun ArrivalBanner(item: AlertWithDeliveries, onClick: () -> Unit) {
    Row(
        Modifier
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .fillMaxWidth()
            .shadow(24.dp, RoundedCornerShape(22.dp))
            .background(Rc.Ink, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).background(Rc.Bg, CircleShape), contentAlignment = Alignment.Center) {
            Icon(
                kindIcon(item.alert.kind), null,
                tint = if (item.alert.kind == AlertKind.SUSPICIOUS) Rc.Warn else Rc.Ink,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(tr("New payment").uppercase(), style = Type.Label, color = Rc.Bg.copy(alpha = 0.6f))
            Text(item.headline(), style = Type.MonoMedium, color = Rc.Bg, maxLines = 1)
            Text(item.subline(), style = Type.Small, color = Rc.Bg.copy(alpha = 0.7f), maxLines = 1)
        }
        Spacer(Modifier.width(10.dp))
        val overall = item.overall
        Box(
            Modifier.size(28.dp).background(statusColor(overall).copy(alpha = 0.18f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (overall == DeliveryStatus.SENT) {
                Icon(Icons.Rounded.Check, null, tint = statusColor(overall), modifier = Modifier.size(18.dp))
            } else {
                StatusDot(statusColor(overall), pulsing = overall != DeliveryStatus.FAILED)
            }
        }
    }
}

/** Floating pill navigation: black glass with a white selected capsule. */
@Composable
private fun BottomBar(current: String, onSelect: (Tab) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Rc.Bg.copy(alpha = 0f), Rc.Bg.copy(alpha = 0.92f), Rc.Bg)))
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 18.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .shadow(18.dp, CircleShape)
                .background(Rc.Elevated.copy(alpha = 0.96f), CircleShape)
                .border(1.dp, Rc.BorderStrong.copy(alpha = 0.7f), CircleShape)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Every tab keeps its label, so nobody has to guess what an icon means.
            Tab.entries.forEach { tab ->
                val selected = current == tab.route
                Column(
                    Modifier
                        .width(88.dp)
                        .clip(CircleShape)
                        .background(if (selected) Rc.Ink else Rc.Elevated.copy(alpha = 0f), CircleShape)
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(tab) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(tab.icon, null, tint = if (selected) Rc.Bg else Rc.TextSecondary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(
                        tr(tab.label), maxLines = 1,
                        style = Type.Small.copy(fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                        color = if (selected) Rc.Bg else Rc.TextSecondary,
                    )
                }
            }
        }
    }
}
