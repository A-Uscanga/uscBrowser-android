package com.uscbrowser.app.feature.browser.presentation

import com.uscbrowser.app.feature.browser.domain.Tab

data class BrowserUiState(
    val tabs: List<Tab> = emptyList(),
    val activeTabId: String? = null,
) {
    val activeTab: Tab? get() = tabs.firstOrNull { it.id == activeTabId }
}
