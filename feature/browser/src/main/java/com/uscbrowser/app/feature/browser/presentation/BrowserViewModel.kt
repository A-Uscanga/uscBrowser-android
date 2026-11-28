package com.uscbrowser.app.feature.browser.presentation

import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uscbrowser.app.feature.browser.data.BrowsingDataRepository
import com.uscbrowser.app.feature.browser.data.SuggestionService
import com.uscbrowser.app.feature.browser.domain.BrowsingEntry
import com.uscbrowser.app.feature.browser.domain.ShortcutEntry
import com.uscbrowser.app.feature.browser.domain.SidebarApp
import com.uscbrowser.app.feature.browser.domain.SuggestionItem
import com.uscbrowser.app.feature.browser.domain.Tab
import com.uscbrowser.app.feature.browser.domain.TabRepository
import com.uscbrowser.app.feature.settings.domain.BrowserSettings
import com.uscbrowser.app.feature.settings.domain.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BrowserViewModel @Inject constructor(
    private val tabRepository: TabRepository,
    private val webViewPool: WebViewPool,
    private val settingsRepository: SettingsRepository,
    private val browsingData: BrowsingDataRepository,
    private val suggestionService: SuggestionService,
) : ViewModel() {

    val uiState: StateFlow<BrowserUiState> = combine(
        tabRepository.tabs,
        tabRepository.activeTabId,
    ) { tabs, activeTabId ->
        BrowserUiState(tabs = tabs, activeTabId = activeTabId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BrowserUiState())

    // Menu ▸ "Ocultar barra superior", restored on the next launch.
    val topBarHidden: StateFlow<Boolean> = settingsRepository.settings.map { it.topBarHidden }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setTopBarHidden(hidden: Boolean) {
        viewModelScope.launch { settingsRepository.setTopBarHidden(hidden) }
    }

    private val settingsState: StateFlow<BrowserSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, BrowserSettings())

    // Bookmarks / shortcuts / sidebar / shields — see BrowsingDataRepository.
    val bookmarks: StateFlow<List<BrowsingEntry>> = browsingData.bookmarks
    val shortcuts: StateFlow<List<ShortcutEntry>> = browsingData.shortcuts
    val sidebarApps: StateFlow<List<SidebarApp>> = browsingData.sidebarApps
    val shieldsOff: StateFlow<Set<String>> = browsingData.shieldsOff

    private val _suggestions = MutableStateFlow<List<SuggestionItem>>(emptyList())
    val suggestions: StateFlow<List<SuggestionItem>> = _suggestions
    private var suggestJob: Job? = null

    init {
        viewModelScope.launch { browsingData.load() }
        webViewPool.onOpenInNewTab = { url, incognito ->
            tabRepository.createTab(url = url, incognito = incognito, adBlockEnabled = settingsState.value.adBlockEnabledByDefault)
        }

        // Reads the first real DataStore emission rather than settingsState.value here — at
        // construction time settingsState (SharingStarted.Eagerly) has very likely not collected
        // its first value yet, so .value would silently fall back to the BrowserSettings()
        // default instead of the user's persisted AdBlock preference.
        //
        // The emptiness check is re-done AFTER awaiting settings, not just before: onExternalUrl
        // (an app-open link/shortcut arriving via MainActivity while this coroutine is suspended
        // on settings.first()) can create the first tab in the meantime. Checking only once,
        // before the suspension, would ignore that and unconditionally add a second, default-URL
        // tab that steals activeTabId back from the one the user actually asked to open.
        viewModelScope.launch {
            val defaults = settingsRepository.settings.first()
            if (tabRepository.tabs.value.isEmpty()) {
                // Reopen what was open when the app last ran; with nothing saved, open the start page.
                val saved = runCatching {
                    val o = org.json.JSONObject(settingsRepository.getSession())
                    val arr = o.getJSONArray("urls")
                    List(arr.length()) { arr.getString(it) } to o.optInt("active", 0)
                }.getOrNull()
                if (saved != null && saved.first.isNotEmpty() && tabRepository.tabs.value.isEmpty()) {
                    val ids = saved.first.map { tabRepository.createTab(url = it, adBlockEnabled = defaults.adBlockEnabledByDefault).id }
                    ids.getOrNull(saved.second)?.let(tabRepository::setActiveTab)
                } else if (tabRepository.tabs.value.isEmpty()) {
                    // Like the desktop's startup shortcuts screen: a new tab opens on the start page.
                    tabRepository.createTab(url = Tab.ABOUT_BLANK, adBlockEnabled = defaults.adBlockEnabledByDefault)
                }
            }

            // Only now (after restoring) start remembering the session, so the empty initial state can't overwrite it.
            combine(tabRepository.tabs, tabRepository.activeTabId) { tabs, activeId ->
                val kept = tabs.filter { !it.isIncognito && !it.isStartPage }
                val urls = kept.map { it.url }
                val active = kept.indexOfFirst { it.id == activeId }.coerceAtLeast(0)
                org.json.JSONObject().put("urls", org.json.JSONArray(urls)).put("active", active).toString()
            }.distinctUntilChanged().debounce(600).collect { settingsRepository.setSession(it) }
        }

    }

    fun webViewFor(tabId: String): WebView? {
        val tab = tabRepository.tabs.value.firstOrNull { it.id == tabId } ?: return null
        return webViewPool.getOrCreate(tab) { transform ->
            tabRepository.updateTab(tabId, transform)
        }
    }

    fun onTabShown(tabId: String) = webViewPool.onTabShown(tabId)

    fun onNewTab(incognito: Boolean = false) {
        tabRepository.createTab(url = Tab.ABOUT_BLANK, incognito = incognito, adBlockEnabled = settingsState.value.adBlockEnabledByDefault)
    }

    fun onCloseTab(tabId: String) {
        webViewPool.release(tabId)
        tabRepository.closeTab(tabId)
        if (tabRepository.tabs.value.isEmpty()) onNewTab()
    }

    fun onSelectTab(tabId: String) = tabRepository.setActiveTab(tabId)

    fun onDuplicateTab(tabId: String) {
        val tab = tabRepository.tabs.value.firstOrNull { it.id == tabId } ?: return
        tabRepository.createTab(url = tab.url, incognito = tab.isIncognito, adBlockEnabled = tab.adBlockEnabled)
    }

    fun onSubmitAddress(tabId: String, input: String) {
        val url = normalizeToUrl(input)
        _suggestions.value = emptyList()
        tabRepository.updateTab(tabId) { it.copy(url = url, sslError = false) }
        webViewPool.navigate(tabId, url)
    }

    // MainActivity's counterpart to the desktop's _startupTarget/DefaultBrowserService: routes a
    // URL that arrived from OUTSIDE the app (a link tapped in another app, "Open with UscBrowser
    // Browser", a home-screen shortcut) into the active tab. Needed for both a cold start (no
    // tabs yet — this races with the init block above, which re-checks emptiness for exactly this
    // reason) and singleTask's onNewIntent while already running, where nothing else ever reads
    // the new intent at all.
    fun onExternalUrl(url: String) {
        val active = tabRepository.activeTab()
        if (active == null) {
            tabRepository.createTab(url = url, adBlockEnabled = settingsState.value.adBlockEnabledByDefault)
        } else {
            tabRepository.updateTab(active.id) { it.copy(url = url) }
            webViewPool.navigate(active.id, url)
        }
    }

    /** Opens [url] in a new tab (sidebar apps, long-press actions). */
    fun onOpenInNewTab(url: String) {
        tabRepository.createTab(url = url, adBlockEnabled = settingsState.value.adBlockEnabledByDefault)
    }

    fun onToggleAdBlock(tabId: String) {
        val current = tabRepository.tabs.value.firstOrNull { it.id == tabId }?.adBlockEnabled ?: true
        val next = !current
        tabRepository.updateTab(tabId) { it.copy(adBlockEnabled = next) }
        webViewPool.setAdBlockEnabled(tabId, next)
    }

    /** Per-site Shields (desktop SiteShieldsService): off for this host only, then reload. */
    fun onToggleSiteShields(tab: Tab) {
        val host = BrowsingDataRepository.hostOf(tab.url)
        if (host.isEmpty()) return
        viewModelScope.launch {
            browsingData.setShieldsEnabled(host, !browsingData.isShieldsEnabled(host))
            webViewPool.refreshShieldScripts()
            webViewPool.reload(tab.id)
        }
    }

    fun onSelectUserAgent(tabId: String, userAgent: String?) {
        tabRepository.updateTab(tabId) { it.copy(userAgentOverride = userAgent) }
        webViewPool.applyUserAgent(tabId, userAgent)
    }

    val fullscreenView = webViewPool.fullscreenView
    fun exitFullscreen() = webViewPool.exitFullscreen()

    fun onBack(tabId: String) = webViewPool.goBack(tabId)
    fun onForward(tabId: String) = webViewPool.goForward(tabId)
    fun onReload(tabId: String) = webViewPool.reload(tabId)

    // ---- Bookmarks, shortcuts, sidebar --------------------------------------------------------
    fun onToggleBookmark(tab: Tab) {
        if (!tab.url.startsWith("http")) return
        viewModelScope.launch { browsingData.toggleBookmark(tab.title, tab.url) }
    }

    fun onAddShortcut(name: String, url: String) {
        viewModelScope.launch { browsingData.addShortcut(name.ifBlank { url }, normalizeToUrl(url)) }
    }

    fun onRemoveShortcut(id: Long) {
        viewModelScope.launch { browsingData.removeShortcut(id) }
    }

    fun onPinToSidebar(tab: Tab) {
        if (!tab.url.startsWith("http")) return
        viewModelScope.launch { browsingData.addSidebarApp(tab.title.ifBlank { BrowsingDataRepository.hostOf(tab.url) }, tab.url) }
    }

    fun onRemoveSidebarApp(id: Long) {
        viewModelScope.launch { browsingData.removeSidebarApp(id) }
    }

    // ---- Autocomplete (desktop Form1.Autocomplete): local matches instantly, Google after a debounce ----
    fun onAddressTextChanged(q: String) {
        suggestJob?.cancel()
        if (q.isBlank() || q.startsWith("http")) { _suggestions.value = emptyList(); return }
        suggestJob = viewModelScope.launch {
            _suggestions.value = suggestionService.local(q)
            delay(180)
            val remote = suggestionService.remote(q)
            _suggestions.value = (suggestionService.local(q) + remote).distinctBy { it.value.lowercase() }.take(8)
        }
    }

    fun clearSuggestions() {
        suggestJob?.cancel()
        _suggestions.value = emptyList()
    }

    fun normalizeToUrl(input: String): String {
        val trimmed = input.trim()
        val looksLikeUrl = android.util.Patterns.WEB_URL.matcher(trimmed).matches()
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.startsWith("file://") -> trimmed
            looksLikeUrl -> "https://$trimmed"
            else -> "https://www.google.com/search?q=${java.net.URLEncoder.encode(trimmed, "UTF-8")}"
        }
    }

    override fun onCleared() {
        super.onCleared()
        webViewPool.onOpenInNewTab = null
        tabRepository.tabs.value.forEach { webViewPool.release(it.id) }
    }
}
