package com.uscbrowser.app.feature.browser.presentation

import android.content.Context
import android.view.View
import android.webkit.WebView

/**
 * The fix VisibilitySpoofScript (JS-level document.hidden/visibilitychange override) turned out
 * not to be: that script had zero effect on the pause-on-background, which — same delay with or
 * without it — meant the page's own JS was never the thing deciding to pause. Chromium's actual
 * signal for "this page is hidden, may suspend media" is WebContents::WasHidden(), which Android's
 * System WebView drives internally off the hosting View's onWindowVisibilityChanged callback, not
 * off anything exposed to page JS. Backgrounding the Activity fires that callback with something
 * other than VISIBLE, WebView calls into Chromium's native side, and it suspends playback — all
 * before any page script gets a say.
 *
 * This subclass intercepts that one callback and always reports VISIBLE to the base WebView
 * implementation, regardless of the hosting window's real state, so Chromium's native side never
 * learns the tab went to background. VisibilitySpoofScript is left in place alongside this since
 * it's harmless and still correct for the (different) case of a site pausing itself off its own
 * visibilitychange listener.
 */
internal class BackgroundAwareWebView(context: Context) : WebView(context) {

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(View.VISIBLE)
    }

    // Switching tabs hides the old tab's WebView (INVISIBLE); Chromium must not learn about it, or YouTube pauses.
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, View.VISIBLE)
    }
}
