package com.uscbrowser.app.feature.browser.data

import com.uscbrowser.app.feature.browser.domain.Tab
import com.uscbrowser.app.feature.browser.domain.TabRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runtime-only tab state — tabs aren't restored across process death yet (the desktop app doesn't
 * persist tab sessions either, only the last UserAgent/AdBlock/Visualizer settings via
 * SettingsService). Backed by a single MutableStateFlow rather than Room since a tab list is
 * transient UI state, not data that needs querying/relations.
 */
@Singleton
class TabRepositoryImpl @Inject constructor() : TabRepository {

    private val _tabs = MutableStateFlow<List<Tab>>(emptyList())
    override val tabs: StateFlow<List<Tab>> = _tabs

    private val _activeTabId = MutableStateFlow<String?>(null)
    override val activeTabId: StateFlow<String?> = _activeTabId

    override fun createTab(url: String, incognito: Boolean, adBlockEnabled: Boolean): Tab {
        val tab = Tab(
            id = UUID.randomUUID().toString(),
            url = url,
            isIncognito = incognito,
            adBlockEnabled = adBlockEnabled,
        )
        _tabs.value = _tabs.value + tab
        _activeTabId.value = tab.id
        return tab
    }

    override fun closeTab(tabId: String) {
        val remaining = _tabs.value.filterNot { it.id == tabId }
        _tabs.value = remaining
        if (_activeTabId.value == tabId) {
            _activeTabId.value = remaining.lastOrNull()?.id
        }
    }

    override fun setActiveTab(tabId: String) {
        if (_tabs.value.any { it.id == tabId }) _activeTabId.value = tabId
    }

    override fun updateTab(tabId: String, transform: (Tab) -> Tab) {
        _tabs.value = _tabs.value.map { if (it.id == tabId) transform(it) else it }
    }

    override fun activeTab(): Tab? = _tabs.value.firstOrNull { it.id == _activeTabId.value }
}
