package com.uscbrowser.app.feature.browser.domain

/**
 * Playback metadata for whichever tab is currently "the" now-playing one — not necessarily the
 * on-screen tab, since background/other-tab playback must still drive the notification, lock
 * screen, and in-app mini-player. Framework-free, same style as Tab.
 */
data class NowPlayingInfo(
    val tabId: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val isPlaying: Boolean,
    val canSkipNext: Boolean,
    val canSkipPrevious: Boolean,
    /** 0 means unknown (metadata not loaded yet, or a live stream) — mirrors the JS side. */
    val durationMs: Long,
    val positionMs: Long,
    /** Page the media lives on; used to resume it after the app process was restarted. */
    val pageUrl: String = "",
    /** False for muted media (autoplaying previews): playing, but no reason to keep the phone awake. */
    val isAudible: Boolean = true,
    /** The page player's "repeat" setting; null when the site offers no such control. */
    val repeatMode: RepeatMode? = null,
    /** Shuffle on/off; null when the site offers no such control. */
    val shuffle: Boolean? = null,
)

enum class RepeatMode { NONE, ALL, ONE }
