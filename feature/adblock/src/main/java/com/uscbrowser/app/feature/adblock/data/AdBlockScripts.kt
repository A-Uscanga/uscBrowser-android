package com.uscbrowser.app.feature.adblock.data

/**
 * Client-side ad-block payloads — port of Form1._adCosmeticHideScript + Helpers/AdSkipHelper.cs + Form1.ShieldsGuard.
 * Registered via WebViewCompat.addDocumentStartJavaScript so it runs before page scripts on every navigation.
 *
 * YouTube ads are defused at the data layer (adPlacements/playerAds/adSlots are stripped from the player response
 * before the player reads it), so no ad is requested and nothing is left for an anti-adblock check to notice; the
 * rest is cosmetic cleanup plus an anti-adblock wall dismisser / last-resort skip. Nothing is published on window:
 * the on/off switch is baked into the script text.
 */
object AdBlockScripts {

    private const val COSMETIC_HIDE =
        "(function(){try{var css=\"ins.adsbygoogle,.adsbygoogle,[id^='google_ads_iframe'],[id^='div-gpt-ad'],.taboola-widget," +
            "[id^='taboola-'],.OUTBRAIN,.outbrain-widget,.ad-slot-container,.advertisement-banner," +
            "aside[aria-label='Advertisement' i],div[aria-label='Advertisement' i],.sponsored-content-label," +
            ".dfp-ad-container,.ad-wrapper-gpt{display:none!important}\";var s=document.createElement('style');" +
            "s.setAttribute('data-venpo','adblock-cosmetic');s.textContent=css;" +
            "function inject(){try{(document.head||document.documentElement).appendChild(s);}catch(e){}}" +
            "if(document.readyState==='loading'){document.addEventListener('DOMContentLoaded',inject);}else{inject();}}catch(e){}})();"

    private val YOUTUBE_SCRIPT = """
(function () {
    'use strict';
    if (!/(^|\.)youtube(-nocookie)?\.com${'$'}/.test(location.hostname)) return;

    // ── 1. Remove ad placements from player data ────────────────────────────────────────────
    var AD_KEYS = ['adPlacements', 'playerAds', 'adSlots'];
    function pruneOne(x) {
        if (!x || typeof x !== 'object') return;
        for (var i = 0; i < AD_KEYS.length; i++) {
            if (AD_KEYS[i] in x) { try { delete x[AD_KEYS[i]]; } catch (e) {} }
        }
    }
    function prune(o) {
        if (!o || typeof o !== 'object') return o;
        pruneOne(o);
        pruneOne(o.playerResponse);
        if (Array.isArray(o)) for (var i = 0; i < o.length; i++) { pruneOne(o[i]); if (o[i]) pruneOne(o[i].playerResponse); }
        return o;
    }

    var nativeParse = JSON.parse;
    JSON.parse = new Proxy(nativeParse, {
        apply: function (target, self, args) {
            var result = Reflect.apply(target, self, args);
            try { prune(result); } catch (e) {}
            return result;
        }
    });

    var nativeJson = Response.prototype.json;
    Response.prototype.json = new Proxy(nativeJson, {
        apply: function (target, self, args) {
            return Reflect.apply(target, self, args).then(function (r) { try { prune(r); } catch (e) {} return r; });
        }
    });

    // The first player response is an inline assignment (var ytInitialPlayerResponse = {...}); a setter sees it first.
    (function () {
        var value;
        try {
            Object.defineProperty(window, 'ytInitialPlayerResponse', {
                configurable: true, enumerable: true,
                get: function () { return value; },
                set: function (v) { try { prune(v); } catch (e) {} value = v; }
            });
        } catch (e) {}
    })();

    // ── 2. Leftover ad containers ───────────────────────────────────────────────────────────
    var css = 'ytd-ad-slot-renderer,ytd-in-feed-ad-layout-renderer,ytd-banner-promo-renderer,ytd-statement-banner-renderer,'
        + 'ytd-display-ad-renderer,ytd-promoted-sparkles-web-renderer,ytd-companion-slot-renderer,ytd-player-legacy-desktop-watch-ads-renderer,'
        + 'ytm-promoted-sparkles-web-renderer,ytm-promoted-video-renderer,ytm-companion-ad-renderer,ytm-ad-slot-renderer,ytm-in-feed-ad-layout-renderer,ytm-statement-banner-renderer,ytm-banner-promo-renderer,ytm-display-ad-renderer,ad-slot-renderer,'
        + '#masthead-ad,#player-ads,.ytp-ad-module,.ytp-ad-overlay-container,.ytp-ad-image-overlay{display:none!important}';
    var style = document.createElement('style');
    style.textContent = css;
    function attachStyle() { try { (document.head || document.documentElement).appendChild(style); } catch (e) {} }
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', attachStyle); else attachStyle();

    // ── 3. Anti-adblock wall and last-resort skip ───────────────────────────────────────────
    var SKIP = 'button.ytp-ad-skip-button,button.ytp-skip-button,.ytp-ad-skip-button,.ytp-skip-ad-button,.ytp-ad-skip-button-modern,.ytp-ad-skip-button-container button';
    var adSince = 0, forced = null;

    function player() { return document.getElementById('movie_player') || document.querySelector('.html5-video-player'); }
    function press(el) {
        try {
            ['pointerdown', 'mousedown', 'pointerup', 'mouseup', 'click'].forEach(function (t) {
                var C = t.indexOf('pointer') === 0 ? PointerEvent : MouseEvent;
                el.dispatchEvent(new C(t, { bubbles: true, cancelable: true, view: window }));
            });
        } catch (e) { try { el.click(); } catch (e2) {} }
    }
    function realSkip(root) {
        var nodes = root.querySelectorAll(SKIP);
        for (var i = 0; i < nodes.length; i++) {
            var el = nodes[i];
            if (el.disabled) el.disabled = false;
            if (el.getClientRects().length > 0) return el;
        }
        return null;
    }
    function endAd(root) {
        var v = root.querySelector('video');
        if (!v) return;
        try { v.muted = true; v.playbackRate = 16; if (isFinite(v.duration) && v.duration > 0) v.currentTime = Math.max(0, v.duration - 0.05); } catch (e) {}
    }
    function dismissWall() {
        var wall = document.querySelector('ytd-enforcement-message-view-model');
        if (!wall) return;
        var dialog = wall.closest('tp-yt-paper-dialog') || wall;
        try { dialog.remove(); } catch (e) {}
        document.querySelectorAll('tp-yt-iron-overlay-backdrop').forEach(function (b) { try { b.remove(); } catch (e) {} });
        var v = document.querySelector('video');
        if (v && v.paused) { try { v.play(); } catch (e) {} }
    }

    setInterval(function () {
        try {
            dismissWall();
            var root = player();
            if (!root) return;
            var showing = root.classList.contains('ad-showing') || root.classList.contains('ad-interrupting');
            if (!showing) {
                adSince = 0;
                if (forced) { forced.remove(); forced = null; }
                return;
            }
            if (!adSince) adSince = Date.now();
            var real = realSkip(root);
            if (real) { press(real); return; }
            if (Date.now() - adSince < 2000 || forced) return;   // defusing normally prevents this state at all
            forced = document.createElement('button');
            forced.type = 'button';
            forced.textContent = 'Saltar anuncio ▶';
            forced.style.cssText = 'position:absolute;right:12px;bottom:64px;z-index:99999;padding:8px 14px;background:rgba(0,0,0,.8);'
                + 'color:#fff;border:1px solid rgba(255,255,255,.6);border-radius:4px;font:600 14px Roboto,Arial,sans-serif;cursor:pointer;';
            forced.addEventListener('click', function (ev) {
                ev.preventDefault(); ev.stopPropagation();
                var r = player(); if (r) endAd(r);
            }, true);
            root.appendChild(forced);
        } catch (e) {}
    }, 400);
})();
""".trimIndent()

    /**
     * JS guard prepended to every Shields script: they do nothing on sites whose Shields are switched off. The list is
     * baked into the registration, so toggling a site re-registers the scripts.
     */
    private fun shieldsGuard(script: String, disabledHosts: Collection<String>): String {
        val off = disabledHosts.joinToString(",", "[", "]") { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" }
        return "(function(OFF){var h=location.hostname.toLowerCase().replace(/^www\\./,'');" +
            "for(var i=0;i<OFF.length;i++){if(h===OFF[i]||h.endsWith('.'+OFF[i]))return;}" +
            script + "})($off);"
    }

    /** Empty when AdBlock is off for the tab, so nothing is injected at all. */
    fun bundledScript(adBlockEnabled: Boolean, disabledHosts: Collection<String> = emptyList()): String =
        if (adBlockEnabled) shieldsGuard(COSMETIC_HIDE + YOUTUBE_SCRIPT, disabledHosts) else ""
}
