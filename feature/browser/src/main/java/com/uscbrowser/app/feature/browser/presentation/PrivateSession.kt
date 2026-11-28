package com.uscbrowser.app.feature.browser.presentation

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * Isolation for private tabs. They share one WebView profile of their own (cookies and site storage apart from the
 * normal tabs), which is emptied when the last private tab closes and deleted the next time the app starts (a profile
 * cannot be deleted while the process that used it is alive).
 *
 * On WebView versions without multi-profile support private tabs only keep no history and refuse third-party cookies.
 * In no case does a private tab change how cookies work in the normal tabs.
 *
 * Main thread only.
 */
@SuppressLint("RequiresFeature") // every profile call is guarded by [supported]
internal class PrivateSession {

    private val supported = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    private val openTabs = HashSet<String>()
    private var profileName: String? = null

    init {
        if (supported) runCatching {
            val store = ProfileStore.getInstance()
            store.allProfileNames.filter { it.startsWith(PREFIX) }.forEach { runCatching { store.deleteProfile(it) } }
        }
    }

    /** Makes [webView] the view of private tab [tabId]. Must be called before anything else uses the view. */
    fun open(tabId: String, webView: WebView) {
        openTabs += tabId
        attach(webView)
        val cookies = if (supported) WebViewCompat.getProfile(webView).cookieManager else CookieManager.getInstance()
        cookies.setAcceptThirdPartyCookies(webView, false)
    }

    /** Puts another view of a private tab (a popup) in the same profile. Same timing rule as [open]. */
    fun attach(webView: WebView) {
        if (!supported) return
        val name = profileName ?: (PREFIX + System.currentTimeMillis()).also { profileName = it }
        ProfileStore.getInstance().getOrCreateProfile(name)
        WebViewCompat.setProfile(webView, name)
    }

    /** Call after the tab's view was destroyed: closing the last private tab throws its data away. */
    fun close(tabId: String) {
        if (!openTabs.remove(tabId) || openTabs.isNotEmpty()) return
        val name = profileName ?: return
        profileName = null // the next private tab starts from an empty profile
        runCatching {
            val profile = ProfileStore.getInstance().getProfile(name) ?: return
            profile.cookieManager.removeAllCookies(null)
            profile.webStorage.deleteAllData()
        }
    }

    private companion object {
        const val PREFIX = "private-"
    }
}
