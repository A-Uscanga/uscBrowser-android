package com.uscbrowser.app.feature.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uscbrowser.app.core.ui.theme.ThemeMode
import com.uscbrowser.app.feature.settings.domain.BrowserSettings
import com.uscbrowser.app.feature.settings.domain.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: SettingsRepository,
) : ViewModel() {

    val settings: StateFlow<BrowserSettings> = repository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BrowserSettings(),
    )

    fun setAdBlockEnabledByDefault(enabled: Boolean) {
        viewModelScope.launch { repository.setAdBlockEnabledByDefault(enabled) }
    }

    fun setDefaultUserAgent(userAgent: String?) {
        viewModelScope.launch { repository.setDefaultUserAgent(userAgent) }
    }

    fun setVisualizerEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setVisualizerEnabled(enabled) }
    }

    fun setNowPlayingBarEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setNowPlayingBarEnabled(enabled) }
    }

    fun setAccent(accent: com.uscbrowser.app.core.ui.theme.AppThemePreset) {
        viewModelScope.launch { repository.setAccent(accent) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }
}
