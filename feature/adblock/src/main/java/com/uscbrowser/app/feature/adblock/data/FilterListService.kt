package com.uscbrowser.app.feature.adblock.data

import android.content.Context
import com.uscbrowser.app.feature.adblock.filtering.BuiltInFilters
import com.uscbrowser.app.feature.adblock.filtering.FilterEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Port of Services/Filtering/FilterListService.cs: owns the active [FilterEngine], loads the cached community lists
 * at startup, downloads/refreshes them in the background (every 12 h, lists older than 72 h) and swaps in a freshly
 * built engine atomically, so request handling never waits on list I/O. Never throws: without lists the browser
 * keeps working with the built-in rules.
 */
@Singleton
class FilterListService @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir = File(context.filesDir, "filter-lists")
    @Volatile private var started = false

    @Volatile var engine: FilterEngine = FilterEngine.EMPTY
        private set

    // Until the first (async) build finishes, the tiny built-in baseline is available immediately.
    init {
        engine = FilterEngine.build(BuiltInFilters.lines().asSequence())
    }

    fun start() {
        if (started) return
        started = true
        scope.launch {
            runCatching {
                dir.mkdirs()
                rebuild() // cached lists (or just the built-in rules on the very first run)
                while (true) {
                    var changed = false
                    for ((file, url) in LISTS) changed = refresh(file, url) || changed
                    if (changed) rebuild()
                    delay(RECHECK_EVERY_MS)
                }
            }
        }
    }

    private fun rebuild() {
        runCatching {
            val lines = sequence {
                yieldAll(BuiltInFilters.lines())
                for ((file, _) in LISTS) {
                    val f = File(dir, file)
                    if (f.exists()) f.useLines { yieldAll(it) }
                }
            }
            engine = FilterEngine.build(lines)
        }
    }

    private fun refresh(file: String, url: String): Boolean = runCatching {
        val target = File(dir, file)
        if (target.exists() && System.currentTimeMillis() - target.lastModified() < MAX_AGE_MS) return@runCatching false
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 90_000
        conn.setRequestProperty("User-Agent", "UscBrowser-FilterUpdater/1.0")
        try {
            val text = conn.inputStream.bufferedReader().readText()
            val head = text.take(400)
            if (text.length < 1000 || !(head.contains('!') || head.contains('['))) return@runCatching false // error page, captive portal, ...
            val tmp = File(dir, "$file.tmp")
            tmp.writeText(text)
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
            true
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(false)

    companion object {
        private const val MAX_AGE_MS = 72L * 60 * 60 * 1000
        private const val RECHECK_EVERY_MS = 12L * 60 * 60 * 1000
        private val LISTS = listOf(
            "easylist.txt" to "https://easylist.to/easylist/easylist.txt",
            "easyprivacy.txt" to "https://easylist.to/easylist/easyprivacy.txt",
            "ubo-filters.txt" to "https://ublockorigin.github.io/uAssets/filters/filters.txt",
            "ubo-privacy.txt" to "https://ublockorigin.github.io/uAssets/filters/privacy.txt",
            "ubo-unbreak.txt" to "https://ublockorigin.github.io/uAssets/filters/unbreak.txt",
            "brave-specific.txt" to "https://raw.githubusercontent.com/brave/adblock-lists/master/brave-lists/brave-specific.txt",
        )
    }
}
