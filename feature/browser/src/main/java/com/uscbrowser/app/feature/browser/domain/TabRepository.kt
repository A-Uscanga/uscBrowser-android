package com.uscbrowser.app.feature.browser.domain

import kotlinx.coroutines.flow.StateFlow

interface TabRepository {
    val tabs: StateFlow<List<Tab>>
    val activeTabId: StateFlow<String?>

    fun createTab(url: String = Tab.DEFAULT_URL, incognito: Boolean = false, adBlockEnabled: Boolean = true): Tab
    fun closeTab(tabId: String)
    fun setActiveTab(tabId: String)
    fun updateTab(tabId: String, transform: (Tab) -> Tab)
    fun activeTab(): Tab?
}
