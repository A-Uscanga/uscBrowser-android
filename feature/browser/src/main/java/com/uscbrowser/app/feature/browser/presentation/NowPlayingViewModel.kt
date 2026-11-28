package com.uscbrowser.app.feature.browser.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uscbrowser.app.feature.browser.data.NowPlayingController
import com.uscbrowser.app.feature.browser.domain.NowPlayingInfo
import com.uscbrowser.app.feature.settings.domain.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class NowPlayingViewModel @Inject constructor(
    private val nowPlayingController: NowPlayingController,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    val isEnabledInSettings: StateFlow<Boolean> = settingsRepository.settings
        .map { it.nowPlayingBarEnabled }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val current: StateFlow<NowPlayingInfo?> = nowPlayingController.current

    fun togglePlayPause() = nowPlayingController.togglePlayPause()
    fun next() = nowPlayingController.next()
    fun previous() = nowPlayingController.previous()
    fun seek(fraction: Double) = nowPlayingController.seekToFraction(fraction)
    fun dismiss() = nowPlayingController.dismiss()
}
