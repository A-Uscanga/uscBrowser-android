package com.uscbrowser.app.feature.adblock.filtering

/**
 * The curated rules of the desktop BlockingService.LoadDefaultFilters, expressed as filter-list lines
 * (BlockingService.ToFilterLines) so the engine always has a baseline before the community lists are downloaded:
 * `||domain^` blocks, plain path fragments, and `@@||domain^` exceptions for hosts that serve the content itself.
 */
object BuiltInFilters {
    private val GOOGLE_ADS = listOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "google-analytics.com", "googletagservices.com", "adservice.google.com",
        "pagead2.googlesyndication.com", "securepubads.g.doubleclick.net",
        "static.doubleclick.net", "stats.g.doubleclick.net", "s0.2mdn.net", "2mdn.net",
        "googleads.g.doubleclick.net", "ad.doubleclick.net", "imasdk.googleapis.com",
        "pagead.l.google.com", "partnerad.l.google.com", "gan.doubleclick.net",
        "cm.g.doubleclick.net", "ade.googlesyndication.com",
    )

    private val AD_NETWORKS = listOf(
        "adnxs.com", "adform.net", "adroll.com", "criteo.com", "criteo.net",
        "outbrain.com", "taboola.com", "pubmatic.com", "rubiconproject.com", "openx.net",
        "casalemedia.com", "smartadserver.com", "media.net", "bidswitch.net",
        "contextweb.com", "indexexchange.com", "sharethrough.com", "sovrn.com",
        "teads.tv", "yieldmo.com", "appnexus.com", "moatads.com", "moat.com",
        "adsafeprotected.com", "doubleverify.com", "mathtag.com", "adsrvr.org",
        "adtelligent.com", "advertising.com", "bluekai.com", "exelator.com",
        "mookie1.com", "rlcdn.com", "tapad.com", "chango.com", "zedo.com",
        "adblade.com", "revcontent.com", "mgid.com", "propellerads.com", "popads.net",
        "adcolony.com", "vungle.com", "unityads.unity3d.com", "chartboost.com",
    )

    private val VIDEO_ADS = listOf(
        "spotxchange.com", "spotx.tv", "tremorhub.com", "springserve.com",
        "freewheel.tv", "fwmrm.net", "innovid.com", "serving-sys.com", "yospace.com",
        "3qsdn.com", "vidible.tv", "bitmovin.com/ads", "connatix.com", "jwpltx.com",
        "vast.impressiondesk.com", "video-ads.tv",
    )

    private val SOCIAL_TRACKERS = listOf(
        "ads-twitter.com", "analytics.twitter.com", "ads.linkedin.com",
        "connect.facebook.net", "facebook.com/tr", "pixel.facebook.com",
        "amazon-adsystem.com", "aax.amazon-adsystem.com", "ads.yahoo.com",
        "adtechus.com", "adtech.de",
    )

    private val TRACKERS = listOf(
        "scorecardresearch.com", "quantserve.com", "quantcount.com", "hotjar.com",
        "fullstory.com", "mouseflow.com", "crazyegg.com", "mixpanel.com",
        "segment.io", "segment.com", "amplitude.com", "clicktale.net",
        "clarity.ms", "newrelic.com", "nr-data.net",
    )

    // Same-host ad traffic that can't be blocked by domain alone because the host also serves legitimate content.
    private val PATH_PATTERNS = listOf(
        "/api/stats/ads", "/pagead/", "/ptracking", "/get_midroll_", "/pagead/interaction/",
        "/pagead/adview", "/gen_204?ad", "/vast?", "/vast.xml",
        "/vpaid/", "/videoplayback?ctier=l",
    )

    // Never block the hosts that legitimately serve the media/content itself.
    private val ALLOW = listOf(
        "youtube.com", "youtube-nocookie.com", "ytimg.com", "googlevideo.com",
        "gstatic.com", "googleusercontent.com",
        "amazon.com", "amazon.com.mx", "amazon.co.uk", "amazon.de", "amazon.fr",
        "amazon.it", "amazon.es", "amazon.co.jp", "amazon.ca", "amazon.com.br",
        "amazon.com.au", "amazon.in", "amazon.nl", "amazon.se", "amazon.pl",
        "amazon.ae", "amazon.sa", "amazon.eg", "amazon.sg", "amazon.com.tr",
        "primevideo.com", "media-amazon.com", "ssl-images-amazon.com",
        "fls-na.amazon.com", "unagi-na.amazon.com", "images-amazon.com",
        "amazonaws.com", "amzn.com", "amazonvideo.com", "amazon-dss.com",
        "a2z.com", "cloudfront.net",
    )

    fun lines(): List<String> {
        val domains = GOOGLE_ADS + AD_NETWORKS + VIDEO_ADS + SOCIAL_TRACKERS + TRACKERS
        val out = ArrayList<String>(domains.size + PATH_PATTERNS.size + ALLOW.size)
        for (d in domains) out.add(if (d.contains('/')) "||$d" else "||$d^")
        out.addAll(PATH_PATTERNS)
        for (a in ALLOW) out.add("@@||$a^")
        return out
    }
}
