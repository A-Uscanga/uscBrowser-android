package com.uscbrowser.app.feature.browser.data

import android.content.Context
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.webkit.WebView
import com.uscbrowser.app.feature.browser.domain.NowPlayingInfo
import com.uscbrowser.app.feature.browser.domain.RepeatMode
import com.uscbrowser.app.feature.browser.domain.TabPowerPolicy
import com.uscbrowser.app.feature.settings.domain.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Port of the desktop floating player logic (Form1.Media.cs PollMediaAsync / RunMediaActionAsync / SeekMediaAsync):
 * every second or two each live WebView is asked for window.__uscMedia.info() (see NowPlayingScript), and ONE source is
 * picked — the one that is playing (keeping the current source if it still is), else the current source while it
 * still has media, else the first with media. Controls (toggle / next / prev / seek) are sent to that source via
 * window.__uscMedia.act(). A manual dismiss is respected until something starts playing again or the source changes.
 * The result drives the in-app bar, the system notification, the lock screen and Bluetooth/car controls.
 *
 * The same probe drives the battery saver (see [TabPowerPolicy]): tabs that are neither on screen nor making sound are
 * paused (WebView.onPause), and once the app is in the background with nothing left to play, JavaScript timers and the
 * polling loop stop altogether until the app comes back or a media control is pressed.
 */
@Singleton
class NowPlayingController @Inject constructor(
    private val backgroundPlaybackController: BackgroundPlaybackController,
    private val settingsRepository: SettingsRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: Context,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val webViews = LinkedHashMap<String, WebView>()

    private class Probe(val tabId: String, val info: NowPlayingInfo?, val frameAudio: Boolean = false) {
        val audible: Boolean get() = frameAudio || (info != null && info.isPlaying && info.isAudible)
    }

    private val _current = MutableStateFlow<NowPlayingInfo?>(null)
    val current: StateFlow<NowPlayingInfo?> = _current

    private var enabled = true            // desktop _mediaFloatEnabled (settings.nowPlayingBarEnabled)
    private var dismissed = false         // desktop _mediaDismissed
    private var lastPlaying = false       // desktop _mediaLastPlaying
    private var sourceTabId: String? = null
    private var pollStartedAt = 0L        // 0 = no probe in flight
    private var pollGeneration = 0
    private var lastMediaSeenAt = 0L
    private var mediaTabCount = 0
    private var autoResumeUntil = 0L
    private val prefs by lazy { appContext.getSharedPreferences("now_playing", Context.MODE_PRIVATE) }
    private val audioManager by lazy { appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    // Battery saver state.
    private val powerPolicy = TabPowerPolicy()
    private val sleepingTabs = HashSet<String>()
    private var appInForeground = false
    private var timersPaused = false      // WebView.pauseTimers() is process-wide
    private var lastAudibleTabId: String? = null
    private val tick = Runnable { poll(); scheduleTick() }
    private val audioChangeCheck = Runnable { poll() }

    init {
        // Safety net while asleep: a page can resume on its own (e.g. audio focus handed back by the car after a long
        // interruption). The system announces every playback change, so nothing runs until one happens.
        audioManager.registerAudioPlaybackCallback(
            object : AudioManager.AudioPlaybackCallback() {
                override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                    if (!timersPaused) return
                    mainHandler.removeCallbacks(audioChangeCheck)
                    mainHandler.postDelayed(audioChangeCheck, AUDIO_CHANGE_SETTLE_MS)
                }
            },
            mainHandler,
        )
        scope.launch {
            settingsRepository.settings.collect {
                enabled = it.nowPlayingBarEnabled
                if (enabled) dismissed = false else publish(null)
            }
        }
    }

    fun registerTab(tabId: String, webView: WebView) {
        webViews[tabId] = webView
        powerPolicy.keepAwake(tabId, now())
        resumeTimers()
        mainHandler.removeCallbacks(tick)
        mainHandler.post(tick)
    }

    fun releaseTab(tabId: String) {
        webViews.remove(tabId)
        sleepingTabs.remove(tabId)
        powerPolicy.forget(tabId)
        if (sourceTabId == tabId) sourceTabId = null
        if (lastAudibleTabId == tabId) lastAudibleTabId = null
        pollStartedAt = 0L // any probe in flight may be waiting on the tab that just went away
        poll()
    }

    // ---- Battery saver ---------------------------------------------------------------------------
    /** MainActivity onStart/onStop (onStop also covers the screen turning off). */
    fun setAppForeground(foreground: Boolean) {
        appInForeground = foreground
        if (foreground) {
            resumeTimers()
            webViews.filterValues { it.isOnScreen() }.keys.forEach(::onTabShown)
            poll()
        } else {
            // The grace period of the on-screen tab starts counting from the moment the app leaves the screen.
            webViews.filterValues { it.isOnScreen() }.keys.forEach { powerPolicy.keepAwake(it, now()) }
        }
        scheduleTick()
    }

    /** A tab was just brought on screen: wake it right away instead of waiting for the next probe. */
    fun onTabShown(tabId: String) {
        if (tabId !in webViews) return
        powerPolicy.keepAwake(tabId, now())
        setSleeping(tabId, false)
    }

    private fun applyPowerPolicy(results: List<Probe>) {
        val now = now()
        // Remember which tab made sound last (sticky while it keeps playing).
        if (results.none { it.audible && it.tabId == lastAudibleTabId }) {
            results.firstOrNull { it.audible }?.let { lastAudibleTabId = it.tabId }
        }
        // A phone or VoIP call pauses the music for as long as it lasts; keep that tab able to resume afterwards.
        if (audioManager.mode != AudioManager.MODE_NORMAL) lastAudibleTabId?.let { powerPolicy.keepMediaAwake(it, now) }

        val audibleTabs = results.filter { it.audible }.map { it.tabId }.toSet()
        val states = webViews.map { (id, wv) -> TabPowerPolicy.TabState(id, wv.isOnScreen(), id in audibleTabs) }
        val awake = powerPolicy.update(now, appInForeground, states)
        states.forEach { setSleeping(it.id, it.id !in awake) }

        if (awake.isEmpty()) {
            if (!appInForeground) pauseTimers()
        } else if (timersPaused) {
            resumeTimers()
            scheduleTick()
        }
    }

    private fun WebView.isOnScreen(): Boolean = isAttachedToWindow && visibility == View.VISIBLE

    private fun setSleeping(tabId: String, sleeping: Boolean) {
        val webView = webViews[tabId] ?: return
        if (sleeping) {
            if (sleepingTabs.add(tabId)) { webView.onPause(); Log.d(TAG, "tab asleep $tabId") }
        } else if (sleepingTabs.remove(tabId)) {
            webView.onResume()
            Log.d(TAG, "tab awake $tabId")
        }
    }

    private fun pauseTimers() {
        if (timersPaused) return
        val webView = webViews.values.firstOrNull() ?: return
        webView.pauseTimers()
        timersPaused = true
        mainHandler.removeCallbacks(tick)
        Log.d(TAG, "idle in background: timers and polling stopped")
    }

    private fun resumeTimers() {
        if (!timersPaused) return
        webViews.values.firstOrNull()?.resumeTimers()
        timersPaused = false
        Log.d(TAG, "timers resumed")
    }

    /** A media control is about to run in [tabId]: undo the battery saver first. Returns true if it had to wake it. */
    private fun wake(tabId: String): Boolean {
        val wasAsleep = timersPaused || tabId in sleepingTabs
        powerPolicy.keepAwake(tabId, now(), COMMAND_GRACE_MS)
        resumeTimers()
        setSleeping(tabId, false)
        if (wasAsleep) scheduleTick()
        return wasAsleep
    }

    // ---- Polling ---------------------------------------------------------------------------------
    /** (Re)arms the loop: every second while the user can see a player, slower otherwise, never while idle asleep. */
    private fun scheduleTick() {
        mainHandler.removeCallbacks(tick)
        if (timersPaused || webViews.isEmpty()) return
        val fast = appInForeground && mediaTabCount > 0
        mainHandler.postDelayed(tick, if (fast) POLL_INTERVAL_MS else SLOW_POLL_INTERVAL_MS)
    }

    private fun poll() {
        // A WebView destroyed mid-probe never answers: give up on that round instead of staying stuck forever.
        if (pollStartedAt != 0L && now() - pollStartedAt < POLL_TIMEOUT_MS) return
        val views = webViews.entries.toList()
        if (views.isEmpty()) { pollStartedAt = 0L; sourceTabId = null; lastPlaying = false; publish(null); return }

        pollStartedAt = now()
        val generation = ++pollGeneration
        val results = ArrayList<Probe>(views.size)
        var pending = views.size
        for ((tabId, wv) in views) {
            val done = done@{ probe: Probe ->
                if (generation != pollGeneration) return@done
                results.add(probe)
                if (--pending == 0) { pollStartedAt = 0L; onProbes(results.filter { it.tabId in webViews }) }
            }
            try {
                wv.evaluateJavascript(PROBE_JS) { raw -> done(parseProbe(tabId, raw)) }
            } catch (e: Exception) {
                done(Probe(tabId, null))
            }
        }
    }

    private fun parseProbe(tabId: String, raw: String?): Probe = runCatching {
        if (raw.isNullOrEmpty() || raw == "null") return Probe(tabId, null)
        val parts = JSONArray(raw)
        Probe(tabId, if (parts.isNull(0)) null else parse(tabId, parts.getString(0)), parts.optBoolean(1, false))
    }.getOrDefault(Probe(tabId, null))

    private fun parse(tabId: String, json: String): NowPlayingInfo? = runCatching {
        val r = JSONObject(json)
        val dur = r.optDouble("dur", 0.0).let { if (it.isNaN() || it.isInfinite()) 0.0 else it }
        val pos = r.optDouble("pos", 0.0).let { if (it.isNaN() || it.isInfinite()) 0.0 else it }
        NowPlayingInfo(
            tabId = tabId,
            title = r.optString("title", ""),
            artist = r.optString("artist", ""),
            artworkUrl = r.optString("art", "").ifBlank { null },
            isPlaying = r.optBoolean("playing", false),
            canSkipNext = r.optBoolean("next", false),
            canSkipPrevious = r.optBoolean("prev", false),
            durationMs = (dur * 1000).toLong(),
            positionMs = (pos * 1000).toLong(),
            pageUrl = r.optString("url", ""),
            isAudible = r.optBoolean("audible", true),
            repeatMode = RepeatMode.entries.firstOrNull { !r.isNull("repeat") && it.name.equals(r.optString("repeat"), ignoreCase = true) },
            shuffle = if (r.isNull("shuffle")) null else r.optBoolean("shuffle"),
        )
    }.getOrNull()

    private fun onProbes(results: List<Probe>) {
        applyPowerPolicy(results)
        // With the player switched off in settings the probe only feeds the battery saver.
        if (!enabled) { mediaTabCount = 0; lastPlaying = false; publish(null); return }
        val withMedia = results.filter { it.info != null }
        mediaTabCount = withMedia.size
        if (autoResumeUntil > 0) {
            if (withMedia.any { it.info!!.isPlaying } || android.os.SystemClock.elapsedRealtime() > autoResumeUntil) autoResumeUntil = 0L
            else act("play")
        }
        if (withMedia.isNotEmpty()) lastMediaSeenAt = android.os.SystemClock.elapsedRealtime()
        // Track changes in a SPA (next song) leave the page without a media element for a moment: keep showing the
        // last info for a few seconds instead of flashing the generic "UscBrowser" placeholder on the car/lock screen.
        if (withMedia.isEmpty() && _current.value != null && !dismissed &&
            android.os.SystemClock.elapsedRealtime() - lastMediaSeenAt < TRANSIENT_GAP_MS) return
        if (withMedia.isEmpty()) {
            sourceTabId = null
            lastPlaying = false // otherwise it stays "playing" forever
            publish(null)
            return
        }

        // Source: the one playing (prefer keeping the current one); if none plays, stay with the last source while it exists.
        val playingNow = withMedia.filter { it.info!!.isPlaying }
        val pick = playingNow.firstOrNull { it.tabId == sourceTabId }
            ?: playingNow.firstOrNull()
            ?: withMedia.firstOrNull { it.tabId == sourceTabId }
            ?: withMedia.first()

        val sourceChanged = pick.tabId != sourceTabId
        sourceTabId = pick.tabId
        val info = pick.info!!

        // A manual dismissal is respected until something starts playing again.
        if ((info.isPlaying && !lastPlaying) || sourceChanged) dismissed = false
        lastPlaying = info.isPlaying
        publish(if (dismissed) null else info)
    }

    private fun publish(info: NowPlayingInfo?) {
        // Remember what was playing so Play (car / Bluetooth) can reopen it after the app process was restarted.
        if (info != null && info.isPlaying && info.pageUrl.startsWith("http")) prefs.edit().putString("last_url", info.pageUrl).apply()
        if (_current.value != info) _current.value = info
        // Keep the service (and its notification) while there is media, playing OR paused, so a paused track can be
        // resumed from the notification; it stops a few seconds after the media is gone or the player is dismissed.
        backgroundPlaybackController.onPlaybackChanged(info != null)
    }

    // ---- Controls (desktop MediaFloatForm events) ------------------------------------------------
    fun togglePlayPause() = act("toggle")
    // Explicit play/pause (decided inside the page from its real state) rather than a toggle gated on the cached
    // state, which can be up to a second stale — that made car/Bluetooth Play/Pause presses do nothing or the opposite.
    /** Returns false when there is nothing loaded to resume (the caller may then reopen the last page). */
    fun play(): Boolean {
        dismissed = false
        if (mediaTabCount == 0 && _current.value == null) return false
        act("play")
        return true
    }

    /** After reopening the last page: keep pressing its play button (once a second, up to 25 s) until it plays. */
    fun armAutoResume() { autoResumeUntil = android.os.SystemClock.elapsedRealtime() + 25_000L }

    /**
     * Play with nothing loaded: Android 14+ blocks starting an activity from the background, so instead reload the last
     * page that was playing in an existing tab's WebView (no UI needed) and keep pressing its play button.
     */
    fun resumeLast(): Boolean {
        val url = lastMediaUrl() ?: return false
        val tabId = sourceTabId?.takeIf { it in webViews } ?: webViews.keys.firstOrNull() ?: return false
        val wv = webViews.getValue(tabId)
        armAutoResume()
        mainHandler.post { wake(tabId); runCatching { wv.loadUrl(url) } }
        return true
    }

    fun lastMediaUrl(): String? = prefs.getString("last_url", null)
    fun pause() = act("pause")
    fun next() = act("next")
    fun previous() = act("prev")

    /** Seek to a fraction (0..1) of the track — the desktop progress bar. */
    fun seekToFraction(fraction: Double) {
        val dur = _current.value?.durationMs ?: return
        if (dur <= 0) return
        act("seek:" + (fraction.coerceIn(0.0, 1.0) * dur / 1000.0))
    }

    fun seekToMs(positionMs: Long) = act("seek:" + positionMs / 1000.0)

    // Repeat and shuffle (car buttons, voice, Bluetooth). The page needs a moment to apply them — mobile YouTube may
    // have to open its playlist panel first — so look again a little later to update the buttons' icons promptly.
    fun cycleRepeat() = changeMode("repeat")
    fun setRepeat(mode: RepeatMode) = changeMode("repeat:" + mode.name.lowercase())
    fun toggleShuffle() = changeMode("shuffle")
    fun setShuffle(on: Boolean) = changeMode("shuffle:" + if (on) "on" else "off")

    private fun changeMode(action: String) {
        act(action)
        MODE_REFRESH_MS.forEach { mainHandler.postDelayed({ poll() }, it) }
    }

    /** The × of the floating player: hidden until something starts playing again (or the source changes). */
    fun dismiss() {
        dismissed = true
        publish(null)
    }

    /** Tab that is the current source (JumpToSourceClicked selects it). */
    fun sourceTab(): String? = sourceTabId

    private fun act(action: String) {
        // No tracked source (e.g. it was dismissed from the bar): fall back to any tab so a Play press still resumes it.
        val tabId = sourceTabId?.takeIf { it in webViews } ?: webViews.keys.firstOrNull() ?: return
        val wv = webViews.getValue(tabId)
        // A page that was asleep needs a moment to become active again before it can start playing.
        val delay = if (wake(tabId)) WAKE_SETTLE_MS else 0L
        val run = Runnable {
            if (webViews[tabId] === wv) wv.evaluateJavascript("window.__uscMedia&&window.__uscMedia.act('$action')", null)
        }
        if (delay == 0L) run.run() else mainHandler.postDelayed(run, delay)
        mainHandler.postDelayed({ poll() }, delay + 250)
    }

    private fun now() = SystemClock.elapsedRealtime()

    private companion object {
        const val TAG = "UscPower"
        const val POLL_INTERVAL_MS = 1000L
        const val SLOW_POLL_INTERVAL_MS = 2000L
        const val POLL_TIMEOUT_MS = 5_000L
        const val COMMAND_GRACE_MS = 30_000L
        const val WAKE_SETTLE_MS = 150L
        const val AUDIO_CHANGE_SETTLE_MS = 500L
        const val TRANSIENT_GAP_MS = 8_000L
        val MODE_REFRESH_MS = listOf(900L, 2_500L)
        const val PROBE_JS = "(function(u){return u?[u.info(),!!(u.frameAudio&&u.frameAudio())]:null})(window.__uscMedia)"
    }
}
