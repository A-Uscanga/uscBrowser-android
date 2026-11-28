package com.uscbrowser.app.feature.visualizer.data

/**
 * Injected into every pooled WebView (see WebViewPool) so this app can render an audio-reactive
 * spectrum without ever asking for MediaProjection's screen-share consent: it wires a Web Audio
 * AnalyserNode onto the page's own <video>/<audio> elements and hands log-spaced frequency bars
 * to the native UscBrowserVisualizerBridge added alongside it. window.__uscbrowserVisualizerStart/Stop are
 * the two entry points WebAudioCaptureController drives via evaluateJavascript.
 *
 * Cross-origin media served without permissive CORS headers (YouTube, Netflix, Spotify Web and
 * most streaming players) makes createMediaElementSource's analyser return silent data — that's
 * the browser's own anti-fingerprinting protection, not something this script can work around.
 * onBlocked() detects the resulting all-zero stream and surfaces it instead of leaving flat bars
 * looking like a bug.
 */
object VisualizerScript {

    fun source(barCount: Int): String = """
        (function() {
          if (window.__uscbrowserVisualizerInstalled) return;
          window.__uscbrowserVisualizerInstalled = true;

          var BAR_COUNT = $barCount;
          var ctx = null;
          var analyser = null;
          var freqData = null;
          var connected = new WeakSet();
          var running = false;
          var silentFrames = 0;
          var idleFrames = 0;
          var scanTimer = null;
          var gen = 0; // each Start begins a new loop generation, so a repeated Start never runs two loops at once

          function ensureContext() {
            if (ctx) return ctx;
            try {
              var Ctor = window.AudioContext || window.webkitAudioContext;
              ctx = new Ctor();
              analyser = ctx.createAnalyser();
              analyser.fftSize = 1024;
              analyser.smoothingTimeConstant = 0;
              // Float (dB) data, not getByteFrequencyData: the byte version quantizes against
              // analyser.minDecibels/maxDecibels (default ceiling -30dBFS), so most active music
              // content already clips to 255 there — every bar reads "loud" and BarShaper's
              // auto-gain/pow shaping (tuned like the desktop panel's raw linear FFT magnitudes)
              // gets fed an already-flattened signal with no dynamic range left to shape.
              freqData = new Float32Array(analyser.frequencyBinCount);
              // Media routed through this context is silent while it is suspended (a call, an interruption). The
              // drawing loop does not run in the background, so resume it from events instead.
              ctx.onstatechange = keepAudible;
              document.addEventListener('playing', keepAudible, true);
            } catch (e) {}
            return ctx;
          }

          function keepAudible() {
            if (ctx && ctx.state !== 'running' && ctx.state !== 'closed' && activeElement(true)) {
              try { ctx.resume(); } catch (e) {}
            }
          }

          function hook(el) {
            if (!el || connected.has(el)) return;
            connected.add(el);
            try {
              ensureContext();
              if (!ctx) return;
              var source = ctx.createMediaElementSource(el);
              source.connect(analyser);
              analyser.connect(ctx.destination);
            } catch (e) {
              // Already routed elsewhere, or a codec Web Audio can't touch — leave it unconnected.
            }
          }

          function scan() {
            var els = document.querySelectorAll('video,audio');
            for (var i = 0; i < els.length; i++) hook(els[i]);
          }

          // Nothing runs until Start: pages where the visualizer is never switched on keep their audio untouched and
          // pay no timers or DOM watching (battery).
          function activeElement(justStarted) {
            var els = document.querySelectorAll('video,audio');
            for (var i = 0; i < els.length; i++) {
              var el = els[i];
              if (!el.paused && !el.ended && (justStarted || el.currentTime > 0)) return el;
            }
            return null;
          }

          function tick(my) {
            if (!running || my !== gen) return;
            var bridge = window.UscBrowserVisualizerBridge;
            var el = activeElement();
            if (el) hook(el);
            idleFrames = el ? 0 : idleFrames + 1;
            if (ctx && analyser && el && bridge) {
              if (ctx.state === 'suspended') { try { ctx.resume(); } catch (e) {} }
              analyser.getFloatFrequencyData(freqData);
              var bins = freqData.length;
              var bars = new Array(BAR_COUNT);
              var sum = 0;
              for (var b = 0; b < BAR_COUNT; b++) {
                var lo = Math.floor(Math.pow(bins, b / BAR_COUNT));
                var hi = Math.min(bins, Math.max(lo + 1, Math.floor(Math.pow(bins, (b + 1) / BAR_COUNT))));
                var maxDb = -Infinity;
                for (var k = lo; k < hi; k++) { if (freqData[k] > maxDb) maxDb = freqData[k]; }
                // dBFS -> linear amplitude (0dBFS = 1.0), same scale family as the desktop panel's
                // raw FFT magnitudes — gives BarShaper real dynamic range to shape instead of an
                // already-quantized-to-255 value.
                var amp = maxDb > -100 ? Math.pow(10, maxDb / 20) : 0;
                bars[b] = amp;
                sum += amp;
              }
              silentFrames = sum < 0.0005 ? silentFrames + 1 : 0;
              if (silentFrames > 45) {
                bridge.onBlocked();
              } else {
                bridge.onFrame(bars.join(','));
              }
            } else if (bridge) {
              bridge.onIdle();
            }
            // ~30 fps while there is sound to draw; a slow heartbeat once the bars have settled or are blocked.
            var quiet = idleFrames > 45 || silentFrames > 45;
            setTimeout(function() { tick(my); }, quiet ? 250 : 33);
          }

          window.__uscbrowserVisualizerStart = function() {
            running = true;
            silentFrames = 0;
            idleFrames = 0;
            ensureContext();
            if (ctx && ctx.state === 'suspended') { try { ctx.resume(); } catch (e) {} }
            scan();
            if (!scanTimer) scanTimer = setInterval(scan, 2000);
            tick(++gen);
          };
          window.__uscbrowserVisualizerStop = function() {
            running = false;
            if (scanTimer) { clearInterval(scanTimer); scanTimer = null; }
          };
        })();
    """.trimIndent()

    const val START_CALL = "window.__uscbrowserVisualizerStart && window.__uscbrowserVisualizerStart();"
    const val STOP_CALL = "window.__uscbrowserVisualizerStop && window.__uscbrowserVisualizerStop();"
}
