package com.uscbrowser.app.feature.browser.data

import com.uscbrowser.app.feature.browser.domain.SuggestionItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/** Counterpart of SuggestionService.cs: instant local matches (bookmarks, history) + Google suggestions. Never throws. */
@Singleton
class SuggestionService @Inject constructor(private val data: BrowsingDataRepository) {

    suspend fun local(q: String, maxBookmarks: Int = 3, max: Int = 5): List<SuggestionItem> {
        if (q.isBlank()) return emptyList()
        val items = mutableListOf<SuggestionItem>()
        val seen = HashSet<String>()
        data.searchBookmarks(q, maxBookmarks).forEach {
            if (seen.add(it.url.lowercase())) items += SuggestionItem("★  " + shorten(it.title), it.url, true, true)
        }
        for (h in data.searchHistory(q, 6)) {
            if (items.size >= max) break
            if (seen.add(h.url.lowercase())) items += SuggestionItem("⟲  " + shorten(h.title), h.url, true)
        }
        return items
    }

    suspend fun remote(q: String, max: Int = 6): List<SuggestionItem> = withContext(Dispatchers.IO) {
        if (q.isBlank()) return@withContext emptyList()
        runCatching {
            val conn = URL("https://suggestqueries.google.com/complete/search?client=firefox&hl=es&q=" + URLEncoder.encode(q, "UTF-8"))
                .openConnection() as HttpURLConnection
            conn.connectTimeout = 3000
            conn.readTimeout = 3000
            try {
                val arr = JSONArray(conn.inputStream.bufferedReader().readText()).getJSONArray(1)
                (0 until minOf(arr.length(), max)).map { arr.getString(it) }.filter { it.isNotBlank() }.map { SuggestionItem(it, it, false) }
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(emptyList())
    }

    private fun shorten(s: String, max: Int = 60) = if (s.length <= max) s else s.take(max) + "…"
}
