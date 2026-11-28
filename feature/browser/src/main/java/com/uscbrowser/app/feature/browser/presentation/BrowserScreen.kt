package com.uscbrowser.app.feature.browser.presentation

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.runtime.DisposableEffect
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.uscbrowser.app.core.ui.theme.LocalUscBrowserExtraColors
import com.uscbrowser.app.feature.browser.data.BrowsingDataRepository
import com.uscbrowser.app.feature.visualizer.presentation.VisualizerOverlay
import com.uscbrowser.app.feature.visualizer.presentation.VisualizerViewModel

/**
 * Desktop-style window: tab strip on top, the toolbar (back/forward/reload, pill omnibox, shields, ☰ menu) directly
 * under it, then the page — or the speed-dial start screen for a blank tab. No bottom toolbar and no full-screen
 * mode: everything lives in the top chrome, exactly like the desktop's panelTop.
 */
@Composable
fun BrowserScreen(
    onOpenSettings: () -> Unit,
    onOpenLibrary: () -> Unit = {},
    // A URL that arrived from outside the app (external link, "Open with", home-screen shortcut)
    // paired with a nonce — see MainActivity.consumeExternalUrl — so that tapping the very same
    // URL twice in a row still re-triggers navigation below (a plain String wouldn't: Compose
    // skips the effect when the key compares equal to its previous value).
    externalUrlEvent: Pair<String, Long>? = null,
    // The event must be dropped once handled: this screen re-enters composition on every return from Settings or the
    // library, which would otherwise reload that old link over whatever the active tab is showing (or playing).
    onExternalUrlConsumed: () -> Unit = {},
    viewModel: BrowserViewModel = hiltViewModel(),
    visualizerViewModel: VisualizerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val activeTab = uiState.activeTab
    val visualizerEnabledInSettings by visualizerViewModel.isEnabledInSettings.collectAsState()
    val visualizerCapturing by visualizerViewModel.isCapturing.collectAsState()
    val bookmarks by viewModel.bookmarks.collectAsState()
    val shortcuts by viewModel.shortcuts.collectAsState()
    val sidebarApps by viewModel.sidebarApps.collectAsState()
    val shieldsOff by viewModel.shieldsOff.collectAsState()
    val suggestions by viewModel.suggestions.collectAsState()
    var showSidebar by remember { mutableStateOf(false) }
    var showSecurity by remember { mutableStateOf(false) }
    val colors = LocalUscBrowserExtraColors.current

    // Scrolling the page down tucks away the tab strip + toolbar; scrolling up (or reaching the top) brings them back.
    var chromeVisible by remember { mutableStateOf(true) }
    // User-chosen "hide top bar" (menu): stays hidden regardless of scrolling until the floating handle is tapped.
    val chromeLocked by viewModel.topBarHidden.collectAsState()
    val showChrome = chromeVisible && !chromeLocked
    val chromeScroll = remember { object { var acc = 0; var ignoreUntil = 0L } }
    val scrollThresholdPx = with(LocalDensity.current) { 32.dp.toPx() }
    LaunchedEffect(uiState.activeTabId, activeTab?.isStartPage) { chromeVisible = true; chromeScroll.acc = 0 }
    val onPageScroll: (Int, Int) -> Unit = scroll@{ scrollY, dy ->
        if (chromeLocked) return@scroll
        val now = android.os.SystemClock.uptimeMillis()
        // Resizing the page when the chrome toggles can itself nudge scrollY: ignore that echo.
        if (now < chromeScroll.ignoreUntil) return@scroll
        fun set(v: Boolean) { chromeVisible = v; chromeScroll.acc = 0; chromeScroll.ignoreUntil = now + 450 }
        if (scrollY <= 0) { if (!chromeVisible) set(true); return@scroll }
        chromeScroll.acc = if (chromeScroll.acc * dy < 0) dy else chromeScroll.acc + dy
        if (chromeScroll.acc > scrollThresholdPx && chromeVisible) set(false)
        else if (chromeScroll.acc < -scrollThresholdPx && !chromeVisible) set(true)
    }

    LaunchedEffect(externalUrlEvent) {
        externalUrlEvent?.let { (url, _) ->
            viewModel.onExternalUrl(url)
            onExternalUrlConsumed()
        }
    }

    BackHandler(enabled = activeTab?.canGoBack == true) {
        activeTab?.let { viewModel.onBack(it.id) }
    }

    // System bar icons follow the theme (a dark theme on a light-mode phone would otherwise get invisible icons).
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !colors.dark
        controller.isAppearanceLightNavigationBars = !colors.dark
    }

    val fullscreenView by viewModel.fullscreenView.collectAsState()
    BackHandler(enabled = fullscreenView != null) { viewModel.exitFullscreen() }
    // While a page is fullscreen: hide the system bars and go landscape; undo it when it ends.
    DisposableEffect(fullscreenView != null) {
        val activity = view.context as? Activity
        if (fullscreenView != null && activity != null) {
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        onDispose {
            if (activity != null) {
                WindowCompat.getInsetsController(activity.window, view).show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).navigationBarsPadding()) {
            // The strip also paints behind the status bar so the top of the screen is one continuous surface.
            Column(Modifier.fillMaxWidth().background(colors.tabStrip).statusBarsPadding()) {
                AnimatedVisibility(visible = showChrome) { TabStrip(
                    tabs = uiState.tabs,
                    activeTabId = uiState.activeTabId,
                    onSelectTab = viewModel::onSelectTab,
                    onCloseTab = viewModel::onCloseTab,
                    onNewTab = { viewModel.onNewTab() },
                ) }
            }

            if (activeTab != null) {
                AnimatedVisibility(visible = showChrome) { BrowserToolbar(
                    tab = activeTab,
                    isBookmarked = bookmarks.any { it.url.equals(activeTab.url, ignoreCase = true) },
                    siteShieldsEnabled = BrowsingDataRepository.hostOf(activeTab.url) !in shieldsOff,
                    suggestions = suggestions,
                    visualizerAvailable = visualizerEnabledInSettings,
                    visualizerVisible = visualizerCapturing,
                    onBack = { viewModel.onBack(activeTab.id) },
                    onForward = { viewModel.onForward(activeTab.id) },
                    onReload = { viewModel.onReload(activeTab.id) },
                    onTextChanged = viewModel::onAddressTextChanged,
                    onSubmit = { viewModel.onSubmitAddress(activeTab.id, it) },
                    onToggleAdBlock = { viewModel.onToggleAdBlock(activeTab.id) },
                    onToggleBookmark = { viewModel.onToggleBookmark(activeTab) },
                    onToggleSiteShields = { viewModel.onToggleSiteShields(activeTab) },
                    onToggleVisualizer = {
                        if (visualizerCapturing) visualizerViewModel.stop() else visualizerViewModel.start()
                    },
                    onOpenSecurity = { showSecurity = true },
                    onSelectUserAgent = { viewModel.onSelectUserAgent(activeTab.id, it) },
                    onOpenLibrary = onOpenLibrary,
                    onOpenSidebar = { showSidebar = true },
                    onNewIncognitoTab = { viewModel.onNewTab(incognito = true) },
                    onDuplicateTab = { viewModel.onDuplicateTab(activeTab.id) },
                    onPinToSidebar = { viewModel.onPinToSidebar(activeTab) },
                    onOpenSettings = onOpenSettings,
                    onHideChrome = { viewModel.setTopBarHidden(true) },
                ) }

                val density = LocalDensity.current
                var bottomBarHeight by remember { mutableStateOf(Dp.Hairline) }
                Box(modifier = Modifier.weight(1f)) {
                    // Bottom padding equal to the overlay's measured height reserves that space for
                    // the WebView's own layout pass, so the page reflows away from the player/visualizer
                    // instead of being painted over — a weight()-based sibling Column can't do this reliably
                    // for an AndroidView (see VisualizerOverlay's doc comment), but resizing via an
                    // explicit measured padding, re-applied through onGloballyPositioned, does.
                    WebViewContainer(
                        tabId = activeTab.id,
                        viewModel = viewModel,
                        onScroll = onPageScroll,
                        modifier = Modifier.padding(bottom = bottomBarHeight),
                    )
                    if (activeTab.isStartPage) {
                        StartPage(
                            shortcuts = shortcuts,
                            onOpen = { viewModel.onSubmitAddress(activeTab.id, it) },
                            onSearch = { viewModel.onSubmitAddress(activeTab.id, it) },
                            onAdd = viewModel::onAddShortcut,
                            onRemove = viewModel::onRemoveShortcut,
                        )
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .onGloballyPositioned { coordinates ->
                                bottomBarHeight = with(density) { coordinates.size.height.toDp() }
                            },
                    ) {
                        NowPlayingBar(onJumpToSource = viewModel::onSelectTab)
                        VisualizerOverlay()
                    }
                }

                if (showSidebar) SidebarSheet(
                    apps = sidebarApps,
                    onOpen = { viewModel.onSubmitAddress(activeTab.id, it) },
                    onRemove = viewModel::onRemoveSidebarApp,
                    onDismiss = { showSidebar = false },
                )
                if (showSecurity) SecurityDialog(
                    tab = activeTab,
                    siteShieldsEnabled = BrowsingDataRepository.hostOf(activeTab.url) !in shieldsOff,
                    onDismiss = { showSecurity = false },
                )
            }
        }
    }
    if (chromeLocked && fullscreenView == null) {
        // The only thing left of the top bar while it is hidden on purpose: a small floating tab with the open tabs
        // (tap one to switch) and an arrow that brings the bar back. Remembered across launches.
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 40.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
                .background(colors.tabStrip.copy(alpha = 0.94f))
                .padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f, fill = false).horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                uiState.tabs.forEach { t ->
                    val active = t.id == uiState.activeTabId
                    androidx.compose.material3.Text(
                        text = t.title.ifBlank { if (t.isStartPage) "Nueva pestaña" else BrowsingDataRepository.hostOf(t.url) },
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                        color = if (active) androidx.compose.material3.MaterialTheme.colorScheme.primary else androidx.compose.material3.MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        modifier = Modifier
                            .widthIn(max = 110.dp)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                            .clickable { viewModel.onSelectTab(t.id) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
            Box(
                modifier = Modifier.clickable { viewModel.setTopBarHidden(false); chromeVisible = true }.padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(
                    androidx.compose.material.icons.Icons.Default.KeyboardArrowDown,
                    contentDescription = "Mostrar barra superior",
                    tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
    fullscreenView?.let { fs ->
        androidx.compose.ui.viewinterop.AndroidView(
            modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black),
            factory = { _ ->
                android.widget.FrameLayout(view.context).also { (fs.parent as? android.view.ViewGroup)?.removeView(fs); it.addView(fs) }
            },
            update = { c ->
                if (fs.parent !== c) { (fs.parent as? android.view.ViewGroup)?.removeView(fs); c.removeAllViews(); c.addView(fs) }
            },
        )
    }
    }
}
