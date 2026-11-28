package com.uscbrowser.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.uscbrowser.app.core.ui.theme.UscBrowserTheme
import com.uscbrowser.app.feature.browser.data.NowPlayingController
import com.uscbrowser.app.feature.browser.presentation.BrowserScreen
import com.uscbrowser.app.feature.browser.presentation.LibraryScreen
import com.uscbrowser.app.feature.settings.presentation.SettingsScreen
import com.uscbrowser.app.feature.visualizer.domain.AudioCaptureController
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var nowPlayingController: NowPlayingController
    @Inject lateinit var audioCapture: AudioCaptureController

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* no-op either way — see comment below */ }

    // Paired with a nonce (see BrowserScreen's externalUrlEvent doc) so re-tapping the exact same
    // link twice in a row — e.g. the same shared YouTube video — still re-triggers navigation;
    // Compose's mutableStateOf skips recomposition when the new value equals the old one.
    private var externalUrlEvent by mutableStateOf<Pair<String, Long>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Needed on API 33+ for NowPlayingService's notification to actually show; the
        // foreground service (and therefore its media session/controls) still works even if this
        // is denied, Android just won't display the notification for it in that case.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        consumeExternalUrl(intent)

        setContent {
            val mainViewModel: MainViewModel = hiltViewModel()
            val themeMode by mainViewModel.themeMode.collectAsState()

            val accent by mainViewModel.accent.collectAsState()

            UscBrowserTheme(themeMode = themeMode, preset = accent) {
                val navController = rememberNavController()
                NavHost(navController = navController, startDestination = "browser") {
                    composable("browser") {
                        BrowserScreen(
                            onOpenSettings = { navController.navigate("settings") },
                            onOpenLibrary = { navController.navigate("library") },
                            externalUrlEvent = externalUrlEvent,
                            onExternalUrlConsumed = { externalUrlEvent = null },
                        )
                    }
                    composable("library") {
                        LibraryScreen(
                            onBack = { navController.popBackStack() },
                            onOpenUrl = { url ->
                                externalUrlEvent = url to System.nanoTime()
                                navController.popBackStack()
                            },
                        )
                    }
                    composable("settings") {
                        SettingsScreen(onBack = { navController.popBackStack() })
                    }
                }
            }
        }
    }

    // Battery saver: onStop covers both leaving the app and the screen turning off.
    override fun onStart() {
        super.onStart()
        nowPlayingController.setAppForeground(true)
        audioCapture.setAppForeground(true)
    }

    override fun onStop() {
        audioCapture.setAppForeground(false)
        nowPlayingController.setAppForeground(false)
        super.onStop()
    }

    // android:launchMode="singleTask" (see the manifest — needed so the app doesn't pile up a new
    // task every time it's reopened as the default browser) means a link tapped in another app,
    // "Open with UscBrowser", or a shortcut while this Activity is already running does NOT
    // go through onCreate again — Android delivers it here instead. Left unhandled before this
    // fix, so the app simply came to the foreground on whatever page it already had open: exactly
    // the "no navega a ninguna pagina nueva / no abre los accesos directos de YouTube" symptom
    // (confirmed live via `adb shell am start -a android.intent.action.VIEW -d <url> <package>`
    // while the app was already open — it logged "delivered to currently running top-most
    // instance" and the WebView never moved off its current page).
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeExternalUrl(intent)
    }

    // Only ACTION_VIEW carries a URL worth navigating to — a plain MAIN/LAUNCHER relaunch (tapping
    // the home-screen app icon while already running) must NOT be treated as "go somewhere new",
    // or every such relaunch would yank the active tab back to a stale/default URL.
    private fun consumeExternalUrl(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val url = intent.dataString ?: return
        externalUrlEvent = url to System.nanoTime()
    }
}
