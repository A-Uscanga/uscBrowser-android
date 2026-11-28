package com.uscbrowser.app.feature.settings.data

import com.uscbrowser.app.core.database.SettingsDataStore
import com.uscbrowser.app.core.ui.theme.ThemeMode
import com.uscbrowser.app.feature.settings.domain.BrowserSettings
import com.uscbrowser.app.feature.settings.domain.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val dataStore: SettingsDataStore,
) : SettingsRepository {

    private val baseSettings: Flow<BrowserSettings> = combine(
        dataStore.stringFlow(SettingsDataStore.USER_AGENT, ""),
        dataStore.booleanFlow(SettingsDataStore.AD_BLOCK_ENABLED, true),
        dataStore.booleanFlow(SettingsDataStore.VISUALIZER_ENABLED, false),
        dataStore.booleanFlow(SettingsDataStore.NOW_PLAYING_BAR_ENABLED, true),
        dataStore.stringFlow(SettingsDataStore.THEME_MODE, ThemeMode.SYSTEM.name),
    ) { userAgent, adBlock, visualizer, nowPlayingBar, theme ->
        BrowserSettings(
            defaultUserAgent = userAgent.ifBlank { null },
            adBlockEnabledByDefault = adBlock,
            visualizerEnabled = visualizer,
            nowPlayingBarEnabled = nowPlayingBar,
            themeMode = runCatching { ThemeMode.valueOf(theme) }.getOrDefault(ThemeMode.SYSTEM),
        )
    }

    override val settings: Flow<BrowserSettings> = combine(
        baseSettings,
        dataStore.stringFlow(SettingsDataStore.ACCENT, "SISTEMA"),
        dataStore.booleanFlow(SettingsDataStore.TOP_BAR_HIDDEN, false),
        dataStore.booleanFlow(SettingsDataStore.VISUALIZER_SHOWN, false),
    ) { base, accent, topBarHidden, visualizerShown ->
        base.copy(topBarHidden = topBarHidden, visualizerShown = visualizerShown, accent = runCatching { com.uscbrowser.app.core.ui.theme.AppThemePreset.valueOf(accent) }.getOrDefault(com.uscbrowser.app.core.ui.theme.AppThemePreset.SISTEMA))
    }

    override suspend fun setDefaultUserAgent(userAgent: String?) {
        dataStore.setString(SettingsDataStore.USER_AGENT, userAgent.orEmpty())
    }

    override suspend fun setAdBlockEnabledByDefault(enabled: Boolean) {
        dataStore.setBoolean(SettingsDataStore.AD_BLOCK_ENABLED, enabled)
    }

    override suspend fun setVisualizerEnabled(enabled: Boolean) {
        dataStore.setBoolean(SettingsDataStore.VISUALIZER_ENABLED, enabled)
    }

    override suspend fun setVisualizerShown(shown: Boolean) {
        dataStore.setBoolean(SettingsDataStore.VISUALIZER_SHOWN, shown)
    }

    override suspend fun getSession(): String = dataStore.stringFlow(SettingsDataStore.SESSION, "").first()

    override suspend fun setSession(json: String) {
        dataStore.setString(SettingsDataStore.SESSION, json)
    }

    override suspend fun setTopBarHidden(hidden: Boolean) {
        dataStore.setBoolean(SettingsDataStore.TOP_BAR_HIDDEN, hidden)
    }

    override suspend fun setNowPlayingBarEnabled(enabled: Boolean) {
        dataStore.setBoolean(SettingsDataStore.NOW_PLAYING_BAR_ENABLED, enabled)
    }

    override suspend fun setAccent(accent: com.uscbrowser.app.core.ui.theme.AppThemePreset) {
        dataStore.setString(SettingsDataStore.ACCENT, accent.name)
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.setString(SettingsDataStore.THEME_MODE, mode.name)
    }
}
