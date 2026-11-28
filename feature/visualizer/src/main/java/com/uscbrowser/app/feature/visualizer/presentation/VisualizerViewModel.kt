package com.uscbrowser.app.feature.visualizer.presentation

import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uscbrowser.app.feature.settings.domain.SettingsRepository
import com.uscbrowser.app.feature.visualizer.domain.AudioCaptureController
import com.uscbrowser.app.feature.visualizer.domain.VisualizerFrame
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class VisualizerViewModel @Inject constructor(
    private val captureController: AudioCaptureController,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    val isEnabledInSettings: StateFlow<Boolean> = settingsRepository.settings
        .map { it.visualizerEnabled }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val isCapturing: StateFlow<Boolean> = captureController.isCapturing
    val frame: StateFlow<VisualizerFrame?> = captureController.frame
    val captureError: StateFlow<String?> = captureController.captureError

    init {
        // Come back the way the app was left: if the panel was on (and the feature is still enabled), switch it on again.
        viewModelScope.launch {
            val s = settingsRepository.settings.first()
            if (s.visualizerEnabled && s.visualizerShown) captureController.start()
        }
    }

    // User actions: remembered for the next launch.
    fun start() {
        captureController.start()
        viewModelScope.launch { settingsRepository.setVisualizerShown(true) }
    }

    fun stop() {
        captureController.stop()
        viewModelScope.launch { settingsRepository.setVisualizerShown(false) }
    }

    /** WebViewContainer calls this whenever the on-screen WebView changes (tab switch, first mount). */
    fun onActiveWebViewChanged(webView: WebView?) {
        captureController.setActiveWebView(webView)
    }

    override fun onCleared() {
        super.onCleared()
        // Not stop(): tearing the screen down must not erase the remembered "on" state.
        captureController.stop()
    }
}
