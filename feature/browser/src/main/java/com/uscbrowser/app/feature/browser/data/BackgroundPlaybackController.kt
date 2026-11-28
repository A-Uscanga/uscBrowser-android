package com.uscbrowser.app.feature.browser.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Starts/stops NowPlayingService purely based on whether anything is playing, reported by
 * NowPlayingController.onPlaybackChanged — the service now hosts a real, always-on-while-playing
 * MediaSession (notification, lock screen, Bluetooth/car controls), not just a background-audio
 * keep-alive, so there's no reason to gate it on the app's foreground/background state.
 *
 * Stopping is debounced: a transient pause (ad break, buffering, autoplay-next briefly clearing
 * the <video> element) shouldn't tear the service down and immediately restart it. All state
 * changes are funneled onto the main thread since NowPlayingController's callback can arrive off
 * it.
 */
@Singleton
class BackgroundPlaybackController @Inject constructor(
    @ApplicationContext private val appContext: Context,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isPlaying = false
    private var serviceRunning = false
    private var pendingStop: Runnable? = null

    fun onPlaybackChanged(playing: Boolean) {
        mainHandler.post {
            isPlaying = playing
            updateServiceState()
        }
    }

    private fun updateServiceState() {
        if (isPlaying) {
            pendingStop?.let(mainHandler::removeCallbacks)
            pendingStop = null
            if (!serviceRunning) {
                serviceRunning = try {
                    NowPlayingService.start(appContext)
                    true
                } catch (e: IllegalStateException) {
                    // Android denies startForegroundService() once the app's post-background
                    // grace window has elapsed — ForegroundServiceStartNotAllowedException
                    // (extends IllegalStateException) on API 31+, a plain IllegalStateException
                    // on older versions. Starting the moment playback begins (rather than only
                    // once the app backgrounds, as before) keeps almost every start comfortably
                    // inside that window, but a later playback-state blip after a long background
                    // stretch could still get rejected — and since this callback runs on the main
                    // thread with nothing above it to catch, an uncaught exception here kills the
                    // whole app, not just the now-playing feature. Losing the notification-backed
                    // controls for that one transition is an acceptable degradation; crashing the
                    // browser is not.
                    false
                }
            }
        } else if (serviceRunning && pendingStop == null) {
            val stopRunnable = Runnable {
                pendingStop = null
                serviceRunning = false
                NowPlayingService.stop(appContext)
            }
            pendingStop = stopRunnable
            mainHandler.postDelayed(stopRunnable, STOP_GRACE_MS)
        }
    }

    private companion object {
        const val STOP_GRACE_MS = 3_000L
    }
}
