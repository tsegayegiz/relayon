package com.relayon.app.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.relayon.app.ui.theme.RelayonTheme

/** FragmentActivity (not plain ComponentActivity) so the fingerprint prompt can attach to it. */
class MainActivity : FragmentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        // Hold the system splash only until settings are loaded, so the right first screen shows.
        splash.setKeepOnScreenCondition { vm.settings.value == null }
        enableEdgeToEdge(SystemBarStyle.dark(Color.BLACK), SystemBarStyle.dark(Color.BLACK))
        super.onCreate(savedInstanceState)
        val showIntro = savedInstanceState == null
        handlePairingLink(intent)
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val day = settings?.dayMode == true
            Lang.amharic = settings?.language == "am"
            LaunchedEffect(day) {
                if (day) {
                    enableEdgeToEdge(SystemBarStyle.light(Color.WHITE, Color.BLACK), SystemBarStyle.light(Color.WHITE, Color.BLACK))
                } else {
                    enableEdgeToEdge(SystemBarStyle.dark(Color.BLACK), SystemBarStyle.dark(Color.BLACK))
                }
            }
            RelayonTheme(day) { RelayonRoot(vm, showIntro) }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handlePairingLink(intent)
    }

    /** A pairing QR opened from the phone's camera app: relayon://pair?server=…&code=… */
    private fun handlePairingLink(intent: android.content.Intent?) {
        val data = intent?.dataString ?: return
        com.relayon.app.gateway.Gateway.parsePairingUri(data)?.let { vm.pendingPairing.value = it }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshHealth()
    }
}
