package com.uscbrowser.app.feature.settings.domain

import com.uscbrowser.app.core.ui.theme.ThemeMode

/** Equivalent of the desktop BrowserSettings record persisted by SettingsService. */
data class BrowserSettings(
    val defaultUserAgent: String? = null,
    val adBlockEnabledByDefault: Boolean = true,
    val visualizerEnabled: Boolean = false,
    val nowPlayingBarEnabled: Boolean = true,
    /** Menu ▸ "Ocultar barra superior": remembered across launches. */
    val topBarHidden: Boolean = false,
    /** Whether the spectrum panel was switched ON from the menu when the app last ran (restored on launch). */
    val visualizerShown: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: com.uscbrowser.app.core.ui.theme.AppThemePreset = com.uscbrowser.app.core.ui.theme.AppThemePreset.SISTEMA,
)

interface SettingsRepository {
    val settings: kotlinx.coroutines.flow.Flow<BrowserSettings>
    suspend fun setDefaultUserAgent(userAgent: String?)
    suspend fun setAdBlockEnabledByDefault(enabled: Boolean)
    suspend fun setVisualizerEnabled(enabled: Boolean)
    suspend fun setNowPlayingBarEnabled(enabled: Boolean)
    suspend fun setTopBarHidden(hidden: Boolean)
    suspend fun setVisualizerShown(shown: Boolean)

    /** JSON of the tabs open when the app last ran ({"urls":[...],"active":n}); "" if none. */
    suspend fun getSession(): String
    suspend fun setSession(json: String)
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setAccent(accent: com.uscbrowser.app.core.ui.theme.AppThemePreset)
}
