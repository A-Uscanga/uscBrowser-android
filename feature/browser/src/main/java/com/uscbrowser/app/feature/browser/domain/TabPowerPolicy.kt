package com.uscbrowser.app.feature.browser.domain

/**
 * Decides which tabs need to keep running, to save battery. Every pooled WebView reports itself as visible to Chromium
 * (that is what keeps audio alive with the screen off), so without this nothing ever slows down: pages keep running
 * their timers at full speed for hours behind a locked screen.
 *
 * A tab stays awake while it is on screen (app in the foreground) or producing sound, plus a grace period afterwards:
 * long for a tab that was just playing (track changes, ad gaps, a phone call), short for the rest.
 *
 * Framework-free; the caller supplies the clock.
 */
class TabPowerPolicy(
    private val idleGraceMs: Long = IDLE_GRACE_MS,
    private val mediaGraceMs: Long = MEDIA_GRACE_MS,
) {
    data class TabState(val id: String, val onScreen: Boolean, val audible: Boolean)

    private val awakeUntil = HashMap<String, Long>()

    /** Keeps [id] awake for at least [durationMs] from [now]; never shortens a longer reprieve. */
    fun keepAwake(id: String, now: Long, durationMs: Long = idleGraceMs) {
        awakeUntil[id] = maxOf(awakeUntil[id] ?: 0L, now + durationMs)
    }

    /** Same as [keepAwake], with the longer grace given to a tab that was playing. */
    fun keepMediaAwake(id: String, now: Long) = keepAwake(id, now, mediaGraceMs)

    fun forget(id: String) {
        awakeUntil.remove(id)
    }

    /** Returns the ids of the tabs that must stay awake; every other tab in [tabs] may sleep. */
    fun update(now: Long, appInForeground: Boolean, tabs: List<TabState>): Set<String> {
        val awake = HashSet<String>()
        for (tab in tabs) {
            val visible = appInForeground && tab.onScreen
            // A tab seen for the first time gets the grace period to load and start whatever it is going to start.
            if (tab.id !in awakeUntil) keepAwake(tab.id, now)
            if (tab.audible) keepMediaAwake(tab.id, now) else if (visible) keepAwake(tab.id, now)
            if (visible || tab.audible || now < awakeUntil.getValue(tab.id)) awake += tab.id
        }
        return awake
    }

    companion object {
        const val IDLE_GRACE_MS = 20_000L
        const val MEDIA_GRACE_MS = 120_000L
    }
}
