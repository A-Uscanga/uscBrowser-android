package com.uscbrowser.app.feature.browser.data

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import kotlin.math.abs
import com.uscbrowser.app.feature.browser.data.BrowsingDataRepository
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import com.uscbrowser.app.feature.browser.R
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.media.MediaBrowserServiceCompat
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import com.uscbrowser.app.feature.browser.domain.NowPlayingInfo as NPI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import androidx.media.app.NotificationCompat as MediaNotificationCompat
import androidx.media.session.MediaButtonReceiver
import coil.imageLoader
import coil.request.ImageRequest
import com.uscbrowser.app.feature.browser.domain.NowPlayingInfo
import com.uscbrowser.app.feature.browser.domain.RepeatMode
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Hosts a real MediaSessionCompat for whichever tab NowPlayingController reports as currently
 * playing. What used to be a bare session that existed only to satisfy the mediaPlayback
 * foreground-service-type AppOps check (see the old BackgroundPlaybackService) now drives the
 * system notification, lock screen, and Bluetooth/car (AVRCP) transport controls with real
 * title/artist/artwork, whenever ANYTHING is playing — not just while the app is backgrounded.
 *
 * Normally only ever started as a direct causal result of NowPlayingController.current becoming
 * non-null (via BackgroundPlaybackController.onPlaybackChanged), so by the time onCreate() runs
 * there is already real metadata to build the very first notification from — no generic
 * placeholder notification is needed while waiting for the first Flow emission.
 *
 * The one exception: the manifest's MediaButtonReceiver can also cold-start this service directly
 * off a bare ACTION_MEDIA_BUTTON broadcast (a car head unit's Play button, pressed before the app
 * was ever opened this process) with no now-playing metadata at all. applyInfo(null, ...) already
 * renders a safe generic/paused notification for that case; Play then just does nothing (it never
 * navigates anywhere).
 */
@AndroidEntryPoint
class NowPlayingService : MediaBrowserServiceCompat() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var isForeground = false

    @Inject lateinit var nowPlayingController: NowPlayingController
    @Inject lateinit var browsingData: com.uscbrowser.app.feature.browser.data.BrowsingDataRepository

    private var mediaSession: MediaSessionCompat? = null
    private var sessionActivityIntent: PendingIntent? = null
    private var lastRenderedInfo: NowPlayingInfo? = null
    private var lastArtworkUrl: String? = null
    private var lastArtworkBitmap: Bitmap? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()

        sessionActivityIntent = packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
            // Package-implicit launch intent rather than a direct MainActivity reference — this
            // module can't depend on :app, which owns that class.
            PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        mediaSession = MediaSessionCompat(this, "UscBrowserNowPlaying").apply {
            @Suppress("DEPRECATION") // still required by some Bluetooth/car head units on older OS versions
            setFlags(MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS)
            setCallback(object : MediaSessionCompat.Callback() {
                // Play/Pause only ever drive the media already loaded in a tab — they never navigate or open pages.
                override fun onPlay() { if (!nowPlayingController.play()) resumeLastMedia() }
                override fun onPause() = nowPlayingController.pause()
                override fun onSkipToNext() = nowPlayingController.next()
                override fun onSkipToPrevious() = nowPlayingController.previous()
                override fun onSeekTo(pos: Long) = nowPlayingController.seekToMs(pos)
                // A car's "stop" must not hide the session (that left the next Play with nothing to resume): treat it as pause.
                // Closing the player is the notification's own × (ACTION_DISMISS).
                override fun onStop() = nowPlayingController.pause()
                override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) = playMediaId(mediaId)
                // Repeat / shuffle: the custom actions are Android Auto's on-screen buttons; the two "set mode" calls
                // come from the voice assistant and Bluetooth (AVRCP) head units.
                override fun onCustomAction(action: String?, extras: Bundle?) {
                    when (action) {
                        CUSTOM_SHUFFLE -> nowPlayingController.toggleShuffle()
                        CUSTOM_REPEAT -> nowPlayingController.cycleRepeat()
                    }
                }
                override fun onSetRepeatMode(repeatMode: Int) = nowPlayingController.setRepeat(
                    when (repeatMode) {
                        PlaybackStateCompat.REPEAT_MODE_ONE -> RepeatMode.ONE
                        PlaybackStateCompat.REPEAT_MODE_ALL, PlaybackStateCompat.REPEAT_MODE_GROUP -> RepeatMode.ALL
                        else -> RepeatMode.NONE
                    },
                )
                override fun onSetShuffleMode(shuffleMode: Int) = nowPlayingController.setShuffle(
                    shuffleMode == PlaybackStateCompat.SHUFFLE_MODE_ALL || shuffleMode == PlaybackStateCompat.SHUFFLE_MODE_GROUP,
                )
            })
            sessionActivityIntent?.let(::setSessionActivity)
            isActive = true
        }

        // The service is only ever started once NowPlayingController.current already holds real
        // metadata (see class doc), so this first call can build the notification from it
        // directly instead of waiting on the collector below's first emission.
        // Android Auto / Bluetooth / the system UI find the session through the browser service.
        mediaSession?.sessionToken?.let { sessionToken = it }
        scope.launch { browsingData.load() }
        applyInfo(nowPlayingController.current.value, promoteToForeground = false)
        instance = this

        scope.launch {
            nowPlayingController.current.collect { info ->
                // Keep the CPU (and Wi-Fi) awake while audio is heard so locking the phone doesn't cut the connection.
                setKeepAwake(info?.isPlaying == true && info.isAudible)
                val prev = lastRenderedInfo
                when {
                    info == prev -> Unit
                    info != null && prev != null && info.copy(positionMs = 0) == prev.copy(positionMs = 0) -> {
                        lastRenderedInfo = info
                        // The system advances the position on its own while playing: only a seek or stall needs an update.
                        if (positionDrifted(info)) updatePlaybackState(info)
                    }
                    else -> applyInfo(info, promoteToForeground = false)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_DISMISS) {
            nowPlayingController.dismiss()
        } else {
            // Started by BackgroundPlaybackController (startForegroundService): must go foreground now.
            if (!isForeground) applyInfo(nowPlayingController.current.value, promoteToForeground = true)
            mediaSession?.let { MediaButtonReceiver.handleIntent(it, intent) }
        }
        // Not START_STICKY: an OS-initiated restart outside of BackgroundPlaybackController's own
        // onPlaybackChanged-driven decision would just repeat whatever denial or stale state
        // caused the kill in the first place — see that class for the full rationale.
        return START_NOT_STICKY
    }

    private var wakeLock: android.os.PowerManager.WakeLock? = null
    private var wifiLock: android.net.wifi.WifiManager.WifiLock? = null

    @SuppressLint("WakelockTimeout")
    private fun setKeepAwake(on: Boolean) {
        runCatching {
            if (on) {
                if (wakeLock == null) {
                    val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
                    wakeLock = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "UscBrowser:playback").apply { setReferenceCounted(false) }
                }
                if (wakeLock?.isHeld != true) wakeLock?.acquire()
                // Android 10+ only offers a low-latency Wi-Fi lock, which works solely with the app on screen and the
                // screen on: it never helped a locked phone and only switched Wi-Fi power saving off. Older versions
                // still need the high-performance lock to stream with the screen off.
                if (Build.VERSION.SDK_INT < 29) {
                    if (wifiLock == null) {
                        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
                        @Suppress("DEPRECATION")
                        wifiLock = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "UscBrowser:playback")
                            .apply { setReferenceCounted(false) }
                    }
                    if (wifiLock?.isHeld != true) wifiLock?.acquire()
                }
            } else {
                if (wakeLock?.isHeld == true) wakeLock?.release()
                if (wifiLock?.isHeld == true) wifiLock?.release()
            }
        }
    }

    override fun onDestroy() {
        setKeepAwake(false)
        NotificationManagerCompat.from(this).cancel(BIG_NOTIFICATION_ID)
        instance = null
        scope.cancel()
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    private fun applyInfo(info: NowPlayingInfo?, promoteToForeground: Boolean) {
        lastRenderedInfo = info
        val session = mediaSession ?: return

        if (info?.artworkUrl != lastArtworkUrl) {
            lastArtworkUrl = info?.artworkUrl
            lastArtworkBitmap = null
            loadArtwork(info?.artworkUrl)
        }

        val metadataBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, info?.title ?: "UscBrowser")
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, info?.artist.orEmpty())
            // Bluetooth head units (AVRCP) and Android Auto's list views read these too; some show a blank line without an album.
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "UscBrowser")
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ARTIST, info?.artist.orEmpty())
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, info?.title ?: "UscBrowser")
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, info?.artist.orEmpty())
            // 320 px keeps the Bitmap well under the Binder size limit; the full image goes via the content:// URI below.
            .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, lastArtworkBitmap?.let { Bitmap.createScaledBitmap(it, 320, 320, true) })
        // Android Auto's projected UI renders in its own process on the phone (not on the car
        // head unit), which fetches artwork from this URI itself rather than trusting the Bitmap
        // above — that Bitmap has to cross a Binder IPC hop to reach it and can silently fail to
        // arrive (a 512x512 ARGB_8888 bitmap is ~1MB, right at the classic Binder
        // transaction-size cliff), even though the phone's own notification/lock screen (drawn
        // in-process here) shows the same artwork fine. Confirmed: album art missing specifically
        // on the car display while the phone side already had it correct.
        if (info?.artworkUrl != null) {
            val artUri = artworkUri(info.artworkUrl).toString()
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, artUri)
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON_URI, artUri)
        }
        // Omit the key entirely rather than putting 0/-1: Android Auto and Bluetooth (AVRCP) treat
        // a present-but-zero duration as a real zero-length track and keep the seekbar disabled
        // either way, but only omitting it matches what MediaMetadataCompat itself considers
        // "unknown" (getLong returns 0 by default, same as never calling putLong).
        if (info != null && info.durationMs > 0) {
            metadataBuilder.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, info.durationMs)
        }
        session.setMetadata(metadataBuilder.build())

        updatePlaybackState(info)

        val notification = buildBigNotification(info)
        // Bound-only (Android Auto browsing, nothing playing): keep the session but show no notification.
        if (!promoteToForeground && !isForeground) return
        if (promoteToForeground) {
            startForegroundWithNotification(notification)
        } else {
            postNotificationUpdate(notification)
        }
    }


    // ---- Big-button notification -------------------------------------------------------------------
    // Android draws the system media card (the one built from the MediaStyle notification/session) with small,
    // fixed-size buttons. This second, ongoing notification carries large previous / play-pause / next buttons
    // (compact view: 52–60 dp, expanded: 76–92 dp) so the controls are easy to hit straight from the shade.
    @SuppressLint("MissingPermission")
    private fun buildBigNotification(info: NowPlayingInfo?): Notification {
        val shown = info ?: NowPlayingInfo("", "UscBrowser", "", null, false, false, false, 0, 0)

        fun pi(action: Long) = MediaButtonReceiver.buildMediaButtonPendingIntent(this, action)
        val playPause = pi(PlaybackStateCompat.ACTION_PLAY_PAUSE)
        val prev = pi(PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS)
        val next = pi(PlaybackStateCompat.ACTION_SKIP_TO_NEXT)
        val close = PendingIntent.getService(
            this, 2, Intent(this, NowPlayingService::class.java).setAction(ACTION_DISMISS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val cover = lastArtworkBitmap?.let { Bitmap.createScaledBitmap(it, 192, 192, true) }

        fun fill(rv: android.widget.RemoteViews, withClose: Boolean) {
            rv.setTextViewText(R.id.np_title, shown.title)
            rv.setTextViewText(R.id.np_artist, shown.artist)
            if (cover != null) rv.setImageViewBitmap(R.id.np_cover, cover)
            rv.setImageViewResource(R.id.np_play, if (shown.isPlaying) R.drawable.ic_np_pause else R.drawable.ic_np_play)
            rv.setOnClickPendingIntent(R.id.np_play, playPause)
            rv.setOnClickPendingIntent(R.id.np_prev, prev)
            rv.setOnClickPendingIntent(R.id.np_next, next)
            if (withClose) rv.setOnClickPendingIntent(R.id.np_close, close)
        }
        val compact = android.widget.RemoteViews(packageName, R.layout.notification_player_compact).also { fill(it, false) }
        val big = android.widget.RemoteViews(packageName, R.layout.notification_player_big).also { fill(it, true) }

        val n = NotificationCompat.Builder(this, BIG_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(compact)
            .setCustomBigContentView(big)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .apply { sessionActivityIntent?.let(::setContentIntent) }
            .build()
        return n
    }
    private var statePositionMs = 0L
    private var stateSetAt = 0L

    /** True when the real position no longer matches what the system extrapolates from the last published state. */
    private fun positionDrifted(info: NowPlayingInfo): Boolean {
        val elapsed = if (info.isPlaying) SystemClock.elapsedRealtime() - stateSetAt else 0L
        return abs(info.positionMs - (statePositionMs + elapsed)) > POSITION_TOLERANCE_MS
    }

    // Published only when something changed or the position drifted — every publish wakes the system UI and Bluetooth.
    private fun updatePlaybackState(info: NowPlayingInfo?) {
        val session = mediaSession ?: return
        statePositionMs = info?.positionMs ?: 0L
        stateSetAt = SystemClock.elapsedRealtime()
        val actions = PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID or PlaybackStateCompat.ACTION_STOP or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            (if (info != null && info.durationMs > 0) PlaybackStateCompat.ACTION_SEEK_TO else 0L) or
            (if (info?.canSkipPrevious == true) PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS else 0L) or
            (if (info?.canSkipNext == true) PlaybackStateCompat.ACTION_SKIP_TO_NEXT else 0L) or
            (if (info?.repeatMode != null) PlaybackStateCompat.ACTION_SET_REPEAT_MODE else 0L) or
            (if (info?.shuffle != null) PlaybackStateCompat.ACTION_SET_SHUFFLE_MODE else 0L)
        session.setRepeatMode(
            when (info?.repeatMode) {
                RepeatMode.ONE -> PlaybackStateCompat.REPEAT_MODE_ONE
                RepeatMode.ALL -> PlaybackStateCompat.REPEAT_MODE_ALL
                else -> PlaybackStateCompat.REPEAT_MODE_NONE
            },
        )
        session.setShuffleMode(if (info?.shuffle == true) PlaybackStateCompat.SHUFFLE_MODE_ALL else PlaybackStateCompat.SHUFFLE_MODE_NONE)
        val state = PlaybackStateCompat.Builder()
        // Android Auto does not draw repeat/shuffle buttons by itself: they have to be custom actions, and the icon
        // (a dot underneath = on) is how the current setting shows, since the car tints icons to a single colour.
        info?.shuffle?.let { on ->
            state.addCustomAction(
                CUSTOM_SHUFFLE,
                if (on) "Aleatorio: activado" else "Aleatorio: desactivado",
                if (on) R.drawable.ic_np_shuffle_on else R.drawable.ic_np_shuffle,
            )
        }
        info?.repeatMode?.let { mode ->
            state.addCustomAction(
                CUSTOM_REPEAT,
                when (mode) {
                    RepeatMode.NONE -> "Repetir: desactivado"
                    RepeatMode.ALL -> "Repetir: toda la lista"
                    RepeatMode.ONE -> "Repetir: esta canción"
                },
                when (mode) {
                    RepeatMode.NONE -> R.drawable.ic_np_repeat
                    RepeatMode.ALL -> R.drawable.ic_np_repeat_all
                    RepeatMode.ONE -> R.drawable.ic_np_repeat_one
                },
            )
        }
        session.setPlaybackState(
            state
                .setActions(actions)
                .setState(
                    if (info?.isPlaying == true) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                    info?.positionMs ?: PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN,
                    // Speed must be 0 while paused, or the system extrapolates the position forward.
                    if (info?.isPlaying == true) 1f else 0f,
                )
                .build(),
        )
    }

    private fun loadArtwork(url: String?) {
        if (url == null) return
        scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val request = ImageRequest.Builder(applicationContext)
                        .data(url)
                        .size(coil.size.Size.ORIGINAL)
                        // A hardware bitmap can't be parceled into MediaMetadataCompat or used
                        // safely as a notification large icon across the Binder call to the
                        // system media/notification services.
                        .allowHardware(false)
                        .build()
                    (applicationContext.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
                        // Square crop (drops YouTube's black thumbnail bars) so it reads as album art.
                        ?.let { ArtworkProvider.squareCrop(it, url, ARTWORK_SIZE_PX) }
                }.getOrNull()
            }
            // Discard if a newer track superseded this fetch while it was in flight.
            if (url == lastArtworkUrl) {
                lastArtworkBitmap = bitmap
                applyInfo(lastRenderedInfo, promoteToForeground = false)
            }
        }
    }

    private fun buildNotification(info: NowPlayingInfo?, session: MediaSessionCompat): Notification {
        val actions = mutableListOf<NotificationCompat.Action>()
        val compactIndices = mutableListOf<Int>()

        if (info?.canSkipPrevious == true) {
            compactIndices += actions.size
            actions += NotificationCompat.Action(
                android.R.drawable.ic_media_previous,
                "Anterior",
                MediaButtonReceiver.buildMediaButtonPendingIntent(this, PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS),
            )
        }
        compactIndices += actions.size
        actions += NotificationCompat.Action(
            if (info?.isPlaying == true) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (info?.isPlaying == true) "Pausar" else "Reproducir",
            MediaButtonReceiver.buildMediaButtonPendingIntent(this, PlaybackStateCompat.ACTION_PLAY_PAUSE),
        )
        if (info?.canSkipNext == true) {
            compactIndices += actions.size
            actions += NotificationCompat.Action(
                android.R.drawable.ic_media_next,
                "Siguiente",
                MediaButtonReceiver.buildMediaButtonPendingIntent(this, PlaybackStateCompat.ACTION_SKIP_TO_NEXT),
            )
        }

        // The desktop player's ×: hides the player until something starts playing again.
        if (info != null) {
            actions += NotificationCompat.Action(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cerrar",
                PendingIntent.getService(
                    this, 1, Intent(this, NowPlayingService::class.java).setAction(ACTION_DISMISS),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(info?.title ?: "UscBrowser")
            .setContentText(info?.artist.orEmpty())
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(info?.isPlaying == true)
            .setOnlyAlertOnce(true)
            .setStyle(
                MediaNotificationCompat.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(*compactIndices.toIntArray()),
            )
        lastArtworkBitmap?.let(builder::setLargeIcon)
        sessionActivityIntent?.let(builder::setContentIntent)
        actions.forEach(builder::addAction)
        return builder.build()
    }

    private fun startForegroundWithNotification(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
            isForeground = true
        } catch (e: Exception) {
            // Android refuses a foreground start from the background after its grace window; keep the session alive anyway.
        }
    }

    // No runtime POST_NOTIFICATIONS check needed: without it granted, this call simply doesn't
    // surface the update to the user (same as startForeground's own notification) rather than
    // throwing — MainActivity already requests the permission on API 33+.
    @SuppressLint("MissingPermission")
    private fun postNotificationUpdate(notification: Notification) {
        NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Reproducción en curso", NotificationManager.IMPORTANCE_LOW),
            )
            // Big-button controls: normal importance so they sit with the regular notifications (not under "Silenciadas"), but without sound or vibration.
            manager.createNotificationChannel(
                NotificationChannel(BIG_CHANNEL_ID, "Controles de reproducción", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
            )
        }
    }

    // ---- Android Auto / media browsing -----------------------------------------------------------
    // Android Auto (and Bluetooth/Assistant) discover media apps through a MediaBrowserService: the root has one
    // flat list — "now playing" (or resume) followed by the start-page shortcuts as playable items.
    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot =
        BrowserRoot(ROOT_ID, Bundle().apply { putBoolean(CONTENT_STYLE_SUPPORTED, true) })

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowserCompat.MediaItem>>) {
        if (parentId != ROOT_ID) { result.sendResult(mutableListOf()); return }
        result.detach()
        scope.launch {
            browsingData.load()
            val items = mutableListOf<MediaBrowserCompat.MediaItem>()
            val current = nowPlayingController.current.value
            items += MediaBrowserCompat.MediaItem(
                MediaDescriptionCompat.Builder()
                    .setMediaId(ID_NOW)
                    .setTitle(current?.title ?: "Reanudar reproducción")
                    .setSubtitle(current?.artist ?: "Reanudar")
                    .apply { current?.artworkUrl?.let { setIconUri(artworkUri(it)) } }
                    .build(),
                MediaBrowserCompat.MediaItem.FLAG_PLAYABLE,
            )
            browsingData.shortcuts.value.forEach { s ->
                val host = BrowsingDataRepository.hostOf(s.url)
                items += MediaBrowserCompat.MediaItem(
                    MediaDescriptionCompat.Builder()
                        .setMediaId(ID_URL_PREFIX + s.url)
                        .setTitle(s.name)
                        .setSubtitle(host)
                        .setIconUri(Uri.parse("https://www.google.com/s2/favicons?domain=$host&sz=128"))
                        .build(),
                    MediaBrowserCompat.MediaItem.FLAG_PLAYABLE,
                )
            }
            result.sendResult(items)
        }
    }

    private fun artworkUri(url: String): Uri =
        if (url.startsWith("https://")) ArtworkProvider.uriFor(url) else Uri.parse(url)

    private fun playMediaId(mediaId: String?) {
        when {
            mediaId == null || mediaId == ID_NOW -> {
                if (!nowPlayingController.play()) resumeLastMedia()
            }
            mediaId.startsWith(ID_URL_PREFIX) -> openUrlInApp(mediaId.removePrefix(ID_URL_PREFIX))
        }
    }

    /** Play with nothing loaded (app process was restarted): reopen the last page that was playing; it autoplays. */
    private fun resumeLastMedia() {
        if (nowPlayingController.resumeLast()) return
        // No WebView exists yet in this process: best effort (Android may refuse a background activity start).
        nowPlayingController.lastMediaUrl()?.let { nowPlayingController.armAutoResume(); openUrlInApp(it) }
    }

    private fun openUrlInApp(url: String) {
        runCatching {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    setPackage(packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }
    }

    /** Takes the notification down (used when playback ends while a browser client such as Android Auto is still bound). */
    private fun demote() {
        if (!isForeground) return
        isForeground = false
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        NotificationManagerCompat.from(this).cancel(BIG_NOTIFICATION_ID)
    }

    companion object {
        @Volatile private var instance: NowPlayingService? = null
        private const val ROOT_ID = "usc_root"
        private const val ID_NOW = "now"
        private const val ID_URL_PREFIX = "url:"
        private const val CONTENT_STYLE_SUPPORTED = "android.media.browse.CONTENT_STYLE_SUPPORTED"
        private const val CHANNEL_ID = "now_playing"
        private const val BIG_NOTIFICATION_ID = 4302
        private const val BIG_CHANNEL_ID = "now_playing_controls"
        private const val ACTION_DISMISS = "com.uscbrowser.app.action.DISMISS_NOW_PLAYING"
        private const val NOTIFICATION_ID = 4301
        private const val ARTWORK_SIZE_PX = 512
        private const val POSITION_TOLERANCE_MS = 1_500L
        private const val CUSTOM_SHUFFLE = "com.uscbrowser.app.action.SHUFFLE"
        private const val CUSTOM_REPEAT = "com.uscbrowser.app.action.REPEAT"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, NowPlayingService::class.java))
        }

        fun stop(context: Context) {
            // If Android Auto is still bound the service would survive stopService with its notification:
            // take it down explicitly first.
            instance?.demote()
            context.stopService(Intent(context, NowPlayingService::class.java))
        }
    }
}
