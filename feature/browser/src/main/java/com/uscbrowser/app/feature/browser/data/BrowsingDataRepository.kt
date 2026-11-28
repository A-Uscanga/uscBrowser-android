package com.uscbrowser.app.feature.browser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.webkit.CookieManager
import android.webkit.WebStorage
import com.uscbrowser.app.feature.browser.domain.BrowsingEntry
import com.uscbrowser.app.feature.browser.domain.ShortcutEntry
import com.uscbrowser.app.feature.browser.domain.SidebarApp
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android counterpart of BrowsingDataService + ShortcutsService + SidebarService + SiteShieldsService
 * from the desktop app (which all share one SQLite file). Plain SQLiteOpenHelper — no Room/KSP
 * needed for a handful of tiny tables.
 */
@Singleton
class BrowsingDataRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val helper = object : SQLiteOpenHelper(context, "usc-browsing.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE Bookmarks (Id INTEGER PRIMARY KEY AUTOINCREMENT, Title TEXT NOT NULL, Url TEXT NOT NULL UNIQUE, Added INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE History (Id INTEGER PRIMARY KEY AUTOINCREMENT, Title TEXT NOT NULL, Url TEXT NOT NULL, Visited INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX IdxHistoryVisited ON History(Visited)")
            db.execSQL("CREATE TABLE Shortcuts (Id INTEGER PRIMARY KEY AUTOINCREMENT, Name TEXT NOT NULL, Url TEXT NOT NULL, SortOrder INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE SidebarApps (Id INTEGER PRIMARY KEY AUTOINCREMENT, Name TEXT NOT NULL, Url TEXT NOT NULL, SortOrder INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE SiteShields (Host TEXT PRIMARY KEY)")
            DEFAULT_SHORTCUTS.forEachIndexed { i, (n, u) -> insertSimple(db, "Shortcuts", n, u, i) }
            DEFAULT_SIDEBAR.forEachIndexed { i, (n, u) -> insertSimple(db, "SidebarApps", n, u, i) }
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private fun insertSimple(db: SQLiteDatabase, table: String, name: String, url: String, order: Int) {
        db.insert(table, null, ContentValues().apply { put("Name", name); put("Url", url); put("SortOrder", order) })
    }

    private val _bookmarks = MutableStateFlow<List<BrowsingEntry>>(emptyList())
    val bookmarks: StateFlow<List<BrowsingEntry>> = _bookmarks
    private val _shortcuts = MutableStateFlow<List<ShortcutEntry>>(emptyList())
    val shortcuts: StateFlow<List<ShortcutEntry>> = _shortcuts
    private val _sidebar = MutableStateFlow<List<SidebarApp>>(emptyList())
    val sidebarApps: StateFlow<List<SidebarApp>> = _sidebar

    // Hosts with Shields switched off. A StateFlow so the WebView's background request thread can
    // read .value safely without touching the database.
    private val _shieldsOff = MutableStateFlow<Set<String>>(emptySet())
    val shieldsOff: StateFlow<Set<String>> = _shieldsOff

    suspend fun load() = withContext(Dispatchers.IO) {
        runCatching {
            _bookmarks.value = queryEntries("Bookmarks", "Added", null, 500)
            refreshShortcuts()
            refreshSidebar()
            val set = mutableSetOf<String>()
            helper.readableDatabase.rawQuery("SELECT Host FROM SiteShields", null).use { while (it.moveToNext()) set += it.getString(0) }
            _shieldsOff.value = set
        }
    }

    private fun refreshShortcuts() {
        _shortcuts.value = readSimple("Shortcuts") { id, n, u -> ShortcutEntry(id, n, u) }
    }

    private fun refreshSidebar() {
        _sidebar.value = readSimple("SidebarApps") { id, n, u -> SidebarApp(id, n, u) }
    }

    private fun <T> readSimple(table: String, map: (Long, String, String) -> T): List<T> =
        helper.readableDatabase.rawQuery("SELECT Id, Name, Url FROM $table ORDER BY SortOrder, Id", null).use { c ->
            buildList { while (c.moveToNext()) add(map(c.getLong(0), c.getString(1), c.getString(2))) }
        }

    private fun queryEntries(table: String, dateCol: String, filter: String?, limit: Int): List<BrowsingEntry> {
        val like = "%${filter.orEmpty().trim()}%"
        val sql = if (filter.isNullOrBlank()) "SELECT Id, Title, Url, $dateCol FROM $table ORDER BY $dateCol DESC LIMIT $limit"
        else "SELECT Id, Title, Url, $dateCol FROM $table WHERE Title LIKE ? OR Url LIKE ? ORDER BY $dateCol DESC LIMIT $limit"
        val args = if (filter.isNullOrBlank()) null else arrayOf(like, like)
        return helper.readableDatabase.rawQuery(sql, args).use { c ->
            buildList { while (c.moveToNext()) add(BrowsingEntry(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3))) }
        }
    }

    // ---- History -------------------------------------------------------------------------------
    suspend fun addHistory(title: String, url: String) = withContext(Dispatchers.IO) {
        if (!url.startsWith("http")) return@withContext
        runCatching {
            val db = helper.writableDatabase
            // Same URL visited again within a minute is a reload, not a new visit.
            val now = System.currentTimeMillis()
            db.execSQL("DELETE FROM History WHERE Url = ? AND Visited > ?", arrayOf<Any>(url, now - 60_000))
            db.insert("History", null, ContentValues().apply {
                put("Title", title.ifBlank { url }); put("Url", url); put("Visited", now)
            })
        }
        Unit
    }

    suspend fun searchHistory(filter: String?, limit: Int = 500): List<BrowsingEntry> =
        withContext(Dispatchers.IO) { runCatching { queryEntries("History", "Visited", filter, limit) }.getOrDefault(emptyList()) }

    suspend fun deleteHistory(id: Long) {
        withContext(Dispatchers.IO) { runCatching { helper.writableDatabase.delete("History", "Id = ?", arrayOf(id.toString())) } }
    }

    suspend fun clearHistory() {
        withContext(Dispatchers.IO) { runCatching { helper.writableDatabase.delete("History", null, null) } }
    }

    // ---- Bookmarks -----------------------------------------------------------------------------
    fun isBookmarked(url: String) = _bookmarks.value.any { it.url.equals(url, ignoreCase = true) }

    /** Returns true when the page is bookmarked after the call. */
    suspend fun toggleBookmark(title: String, url: String): Boolean = withContext(Dispatchers.IO) {
        val db = helper.writableDatabase
        val existing = _bookmarks.value.firstOrNull { it.url.equals(url, true) }
        if (existing != null) {
            db.delete("Bookmarks", "Id = ?", arrayOf(existing.id.toString()))
        } else {
            db.insertWithOnConflict("Bookmarks", null, ContentValues().apply {
                put("Title", title.ifBlank { url }); put("Url", url); put("Added", System.currentTimeMillis())
            }, SQLiteDatabase.CONFLICT_IGNORE)
        }
        _bookmarks.value = queryEntries("Bookmarks", "Added", null, 500)
        existing == null
    }

    suspend fun deleteBookmark(id: Long) {
        withContext(Dispatchers.IO) {
            runCatching {
                helper.writableDatabase.delete("Bookmarks", "Id = ?", arrayOf(id.toString()))
                _bookmarks.value = queryEntries("Bookmarks", "Added", null, 500)
            }
        }
    }

    suspend fun searchBookmarks(filter: String, limit: Int): List<BrowsingEntry> =
        withContext(Dispatchers.IO) { runCatching { queryEntries("Bookmarks", "Added", filter, limit) }.getOrDefault(emptyList()) }

    // ---- Shortcuts & sidebar -------------------------------------------------------------------
    suspend fun addShortcut(name: String, url: String) = addSimple("Shortcuts", name, url) { refreshShortcuts() }
    suspend fun removeShortcut(id: Long) = removeSimple("Shortcuts", id) { refreshShortcuts() }
    suspend fun addSidebarApp(name: String, url: String) = addSimple("SidebarApps", name, url) { refreshSidebar() }
    suspend fun removeSidebarApp(id: Long) = removeSimple("SidebarApps", id) { refreshSidebar() }

    private suspend fun addSimple(table: String, name: String, url: String, refresh: () -> Unit) {
        withContext(Dispatchers.IO) {
            runCatching {
                val db = helper.writableDatabase
                val order = db.rawQuery("SELECT COALESCE(MAX(SortOrder), -1) + 1 FROM $table", null).use { it.moveToFirst(); it.getInt(0) }
                insertSimple(db, table, name, url, order)
                refresh()
            }
        }
    }

    private suspend fun removeSimple(table: String, id: Long, refresh: () -> Unit) {
        withContext(Dispatchers.IO) {
            runCatching { helper.writableDatabase.delete(table, "Id = ?", arrayOf(id.toString())); refresh() }
        }
    }

    // ---- Per-site Shields ----------------------------------------------------------------------
    fun isShieldsEnabled(host: String?): Boolean {
        val h = normalizeHost(host)
        return h.isEmpty() || h !in _shieldsOff.value
    }

    suspend fun setShieldsEnabled(host: String?, enabled: Boolean) {
        val h = normalizeHost(host)
        if (h.isEmpty()) return
        withContext(Dispatchers.IO) {
            runCatching {
                val db = helper.writableDatabase
                if (enabled) db.delete("SiteShields", "Host = ?", arrayOf(h))
                else db.insertWithOnConflict("SiteShields", null, ContentValues().apply { put("Host", h) }, SQLiteDatabase.CONFLICT_IGNORE)
                _shieldsOff.value = if (enabled) _shieldsOff.value - h else _shieldsOff.value + h
            }
        }
    }

    // ---- Clear browsing data -------------------------------------------------------------------
    enum class ClearKind { HISTORY, COOKIES, CACHE, SITE_DATA }

    suspend fun clear(kinds: Set<ClearKind>, clearWebViewCache: () -> Unit) {
        if (ClearKind.HISTORY in kinds) clearHistory()
        withContext(Dispatchers.Main) {
            if (ClearKind.COOKIES in kinds) CookieManager.getInstance().apply { removeAllCookies(null); flush() }
            if (ClearKind.SITE_DATA in kinds) WebStorage.getInstance().deleteAllData()
            if (ClearKind.CACHE in kinds) clearWebViewCache()
        }
    }

    companion object {
        fun normalizeHost(host: String?): String = (host ?: "").trim().lowercase().removePrefix("www.")
        fun hostOf(url: String?): String = runCatching { normalizeHost(android.net.Uri.parse(url).host) }.getOrDefault("")

        private val DEFAULT_SHORTCUTS = listOf(
            "YouTube" to "https://www.youtube.com",
            "Google" to "https://www.google.com",
            "Facebook" to "https://www.facebook.com",
            "WhatsApp" to "https://web.whatsapp.com",
            "YouTube Music" to "https://music.youtube.com",
        )
        private val DEFAULT_SIDEBAR = listOf(
            "WhatsApp" to "https://web.whatsapp.com",
            "Telegram" to "https://web.telegram.org/k/",
            "Messenger" to "https://www.messenger.com",
            "Instagram" to "https://www.instagram.com",
            "YouTube Music" to "https://music.youtube.com",
        )
    }
}
