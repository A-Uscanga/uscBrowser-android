package com.uscbrowser.app.feature.browser.domain

/** Bookmark / history row — counterpart of the desktop BrowsingEntry. */
data class BrowsingEntry(val id: Long, val title: String, val url: String, val whenMillis: Long)

/** Quick-access tile on the start page (desktop ShortcutEntry). */
data class ShortcutEntry(val id: Long, val name: String, val url: String)

/** A site pinned to the sidebar (desktop SidebarApp). */
data class SidebarApp(val id: Long, val name: String, val url: String)

/** Autocomplete item: local (bookmark/history, value = URL) or remote (Google, value = query). */
data class SuggestionItem(val text: String, val value: String, val isLocal: Boolean, val isBookmark: Boolean = false)
