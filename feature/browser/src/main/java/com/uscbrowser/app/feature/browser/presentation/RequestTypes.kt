package com.uscbrowser.app.feature.browser.presentation

import android.webkit.WebResourceRequest
import com.uscbrowser.app.feature.adblock.filtering.RequestType

/**
 * Android's WebResourceRequest has no resource-type field (WebView2 gives CoreWebView2WebResourceContext), so the
 * ABP/uBO type is inferred like a content blocker would: iframe-ness from the Accept header, then the URL extension,
 * then the Accept header, falling back to OTHER (which every untyped filter still applies to).
 */
internal object RequestTypes {
    private val SCRIPT_EXT = setOf("js", "mjs")
    private val STYLE_EXT = setOf("css")
    private val IMAGE_EXT = setOf("png", "jpg", "jpeg", "gif", "webp", "avif", "svg", "ico", "bmp")
    private val FONT_EXT = setOf("woff", "woff2", "ttf", "otf", "eot")
    private val MEDIA_EXT = setOf("mp4", "webm", "m4a", "mp3", "ogg", "wav", "m3u8", "mpd", "ts", "m4s", "aac", "flac")

    fun of(request: WebResourceRequest): Int {
        val path = request.url.path.orEmpty().lowercase()
        val ext = path.substringAfterLast('.', "").substringBefore('/')
        val accept = request.requestHeaders["Accept"].orEmpty().lowercase()
        val requestedWith = request.requestHeaders["X-Requested-With"]

        return when {
            ext in SCRIPT_EXT -> RequestType.SCRIPT
            ext in STYLE_EXT -> RequestType.STYLESHEET
            ext in IMAGE_EXT -> RequestType.IMAGE
            ext in FONT_EXT -> RequestType.FONT
            ext in MEDIA_EXT -> RequestType.MEDIA
            accept.startsWith("text/css") -> RequestType.STYLESHEET
            accept.startsWith("image/") -> RequestType.IMAGE
            accept.contains("text/html") -> RequestType.SUB_DOCUMENT
            requestedWith != null && requestedWith != "com.uscbrowser.app" -> RequestType.XML_HTTP_REQUEST
            accept.contains("application/json") || accept == "*/*" && request.method != "GET" -> RequestType.XML_HTTP_REQUEST
            else -> RequestType.OTHER
        }
    }
}
