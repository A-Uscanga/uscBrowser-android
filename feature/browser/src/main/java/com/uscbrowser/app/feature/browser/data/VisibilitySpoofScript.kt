package com.uscbrowser.app.feature.browser.data

/**
 * Injected into every pooled WebView, same mechanism as NowPlayingScript/VisualizerScript.
 * This is the piece NowPlayingService alone couldn't cover: YouTube's own player listens
 * for the Page Visibility API's 'visibilitychange' event and calls video.pause() itself the
 * instant the tab is reported hidden — which happens the moment this app backgrounds, faster than
 * any native foreground-service protection could matter (Brave, Kiwi Browser and similar
 * "background playback" features all use this exact technique). This makes document.hidden /
 * visibilityState permanently report "visible" and swallows the change event before any page
 * listener (registered after this document-start script, i.e. all of them) ever sees it.
 *
 * Personal-use tradeoff worth knowing: a site that legitimately wants to know it's backgrounded
 * (e.g. to skip unnecessary work) will never find out, since this makes every page always look
 * foregrounded.
 */
object VisibilitySpoofScript {

    val SOURCE = """
        (function() {
          if (window.__uscbrowserVisibilitySpoofInstalled) return;
          window.__uscbrowserVisibilitySpoofInstalled = true;

          try {
            Object.defineProperty(document, 'hidden', { get: function() { return false; }, configurable: true });
            Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; }, configurable: true });
            Object.defineProperty(document, 'webkitHidden', { get: function() { return false; }, configurable: true });
            Object.defineProperty(document, 'webkitVisibilityState', { get: function() { return 'visible'; }, configurable: true });
          } catch (e) {}

          function block(e) {
            e.stopImmediatePropagation();
          }
          document.addEventListener('visibilitychange', block, true);
          document.addEventListener('webkitvisibilitychange', block, true);
        })();
    """.trimIndent()
}
