package com.uscbrowser.app.feature.browser.domain

/**
 * Plain, framework-free tab entity — mirrors the desktop TabState/PaneState split, minus split
 * panes (dropped for the phone form factor; can come back for tablet/foldable layouts later since
 * nothing here assumes exactly one WebView per tab). The actual android.webkit.WebView instance
 * is owned by the presentation layer (see WebViewPool) — domain never touches Android view types.
 */
data class Tab(
    val id: String,
    val url: String = DEFAULT_URL,
    val title: String = "",
    val isLoading: Boolean = false,
    val loadProgress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isIncognito: Boolean = false,
    val adBlockEnabled: Boolean = true,
    val userAgentOverride: String? = null,
    /** Set when the last load failed certificate validation (desktop SecurityPopup's "not secure" state). */
    val sslError: Boolean = false,
    /** Requests blocked on the current page so far (shown in the shields popup). */
    val blockedCount: Int = 0,
) {
    val isSecure: Boolean get() = url.startsWith("https://") && !sslError
    val isStartPage: Boolean get() = url == ABOUT_BLANK

    companion object {
        const val ABOUT_BLANK = "about:blank"
        const val DEFAULT_URL = "https://music.youtube.com"
    }
}

enum class UserAgentPreset(val label: String, val value: String?) {
    DEFAULT("Predeterminado", null),
    DESKTOP_CHROME(
        "Chrome Escritorio",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
    ),
    MOBILE_SAFARI(
        "Mobile Safari (iPhone)",
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1",
    ),
    DESKTOP_FIREFOX(
        "Firefox Escritorio",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0",
    ),
    DESKTOP_EDGE(
        "Edge Escritorio",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0",
    ),
    DESKTOP_SAFARI(
        "Safari macOS",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15",
    ),
    DESKTOP_OPERA(
        "Opera Escritorio",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 OPR/115.0.0.0",
    ),
    USCBROWSER(
        "UscBrowser",
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36/uscbrowser/1.0",
    ),
}
