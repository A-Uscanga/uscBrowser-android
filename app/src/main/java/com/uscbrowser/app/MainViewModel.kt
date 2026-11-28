package com.uscbrowser.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uscbrowser.app.core.ui.theme.ThemeMode
import com.uscbrowser.app.feature.settings.domain.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
) : ViewModel() {
    val accent: StateFlow<com.uscbrowser.app.core.ui.theme.AppThemePreset> = settingsRepository.settings
        .map { it.accent }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.uscbrowser.app.core.ui.theme.AppThemePreset.SISTEMA)

    val themeMode: StateFlow<ThemeMode> = settingsRepository.settings
        .map { it.themeMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.SYSTEM)
}
