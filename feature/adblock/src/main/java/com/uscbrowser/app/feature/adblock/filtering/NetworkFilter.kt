package com.uscbrowser.app.feature.adblock.filtering

/** Resource types of the Adblock Plus / uBlock Origin filter syntax ($script, $image, ...). Port of RequestType.cs. */
object RequestType {
    const val NONE = 0
    const val DOCUMENT = 1          // main frame navigation
    const val SUB_DOCUMENT = 2      // iframe
    const val STYLESHEET = 4
    const val SCRIPT = 8
    const val IMAGE = 16
    const val FONT = 32
    const val MEDIA = 64
    const val XML_HTTP_REQUEST = 128 // XHR and fetch()
    const val PING = 256
    const val WEB_SOCKET = 512
    const val OBJECT = 1024
    const val OTHER = 2048

    /** A filter with no explicit type applies to everything except the page itself. */
    const val DEFAULT = SUB_DOCUMENT or STYLESHEET or SCRIPT or IMAGE or FONT or MEDIA or XML_HTTP_REQUEST or PING or WEB_SOCKET or OBJECT or OTHER
    const val ALL = DEFAULT or DOCUMENT
}

/** Port of DomainUtil.cs. */
object DomainUtil {
    // Second-level suffixes under which sites register (co.uk, com.mx, ...). A compact stand-in for the full
    // Public Suffix List: it only has to decide "same site or not" for the third-party option.
    private val TWO_LEVEL_SUFFIXES = hashSetOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk", "ltd.uk", "plc.uk", "net.uk",
        "com.au", "net.au", "org.au", "edu.au", "gov.au", "co.nz", "org.nz", "net.nz",
        "co.jp", "or.jp", "ne.jp", "ac.jp", "go.jp", "co.kr", "or.kr", "co.in", "net.in", "org.in", "firm.in", "gen.in",
        "com.mx", "org.mx", "gob.mx", "edu.mx", "net.mx", "com.br", "net.br", "org.br", "gov.br", "edu.br",
        "com.ar", "gob.ar", "org.ar", "com.co", "org.co", "com.pe", "com.ve", "com.ec", "com.uy", "com.py", "com.bo", "com.cl",
        "com.cn", "net.cn", "org.cn", "gov.cn", "com.hk", "com.tw", "com.sg", "com.my", "com.ph", "com.vn", "co.th", "co.id",
        "com.tr", "com.sa", "com.eg", "com.ua", "co.il", "co.za", "co.ke", "com.ng", "com.pk", "com.bd",
        "co.at", "or.at", "com.es", "com.pt", "com.pl", "com.ru", "com.gr", "com.de", "com.fr",
        "github.io", "gitlab.io", "pages.dev", "netlify.app", "vercel.app", "herokuapp.com", "blogspot.com",
        "appspot.com", "web.app", "firebaseapp.com", "azurewebsites.net", "cloudfront.net", "amazonaws.com",
    )

    fun registrable(h: String): String {
        if (h.isEmpty() || h.last().isDigit() || h.contains(':')) return h // IPv4 / IPv6 literal
        val parts = h.split('.')
        if (parts.size <= 2) return h
        val lastTwo = parts[parts.size - 2] + "." + parts[parts.size - 1]
        val take = if (lastTwo in TWO_LEVEL_SUFFIXES) 3 else 2
        return if (take >= parts.size) h else parts.subList(parts.size - take, parts.size).joinToString(".")
    }

    fun sameSite(requestHost: String, topHost: String): Boolean = registrable(requestHost) == registrable(topHost)

    /** "example.com" matches example.com and any subdomain; "example.*" matches the label under any TLD. */
    fun hostMatches(host: String, rule: String): Boolean {
        if (rule.endsWith(".*")) {
            val label = rule.dropLast(2)
            return host.startsWith("$label.") || host.contains(".$label.")
        }
        return host == rule || host.endsWith(".$rule")
    }
}

/** A request as seen by the matcher. Built once per request. Port of FilterRequest. */
class FilterRequest(url: String, topHost: String?, val type: Int) {
    val url: String = url.lowercase()   // lower-cased full URL
    val topHost: String = topHost ?: ""  // lower-cased host of the page the request belongs to ("" if unknown)
    var hostStart = 0
        private set
    var hostEnd = 0
        private set
    val thirdParty: Boolean

    init {
        val u = this.url
        val scheme = u.indexOf("://")
        if (scheme > 0) {
            var start = scheme + 3
            var end = u.indexOfAny(HOST_TERMINATORS, start)
            if (end < 0) end = u.length
            val at = lastIndexIn(u, '@', start, end - 1)             // user:pass@host
            if (at >= start) start = at + 1
            val colon = lastIndexIn(u, ':', start, end - 1)          // :port
            if (colon > start && u.indexOf(']', start).let { it < 0 || it >= end }) end = colon
            hostStart = start
            hostEnd = end
        }
        thirdParty = this.topHost.isNotEmpty() && hostEnd > hostStart &&
            !DomainUtil.sameSite(u.substring(hostStart, hostEnd), this.topHost)
    }

    private companion object {
        val HOST_TERMINATORS = charArrayOf('/', '?', '#')

        /** Last index of [c] within [from, toInclusive], or -1. */
        fun lastIndexIn(s: String, c: Char, from: Int, toInclusive: Int): Int {
            var i = minOf(toInclusive, s.length - 1)
            while (i >= from) { if (s[i] == c) return i; i-- }
            return -1
        }
    }
}

/** One parsed network filter: anchors, wildcards, the ^ separator, type/party/domain options, exceptions and $important. */
class NetworkFilter {
    var raw = ""
    var key = ""                                  // raw without $badfilter, to cancel filters
    var segments: Array<String> = emptyArray()    // pattern split at '*', lower-cased
    var anchorHost = false
    var anchorStart = false
    var anchorEnd = false
    var exception = false
    var important = false
    var badFilter = false
    var types = RequestType.DEFAULT
    var party = 0                                 // 0 any, 1 third-party only, 2 first-party only
    var domainsInclude: Array<String>? = null
    var domainsExclude: Array<String>? = null

    /** True for a pure "||host^" rule: no path, no wildcards. */
    val isPlainHost: Boolean
        get() = anchorHost && segments.size == 1 && segments[0].length > 1 && segments[0].last() == '^' &&
            segments[0].substring(0, segments[0].length - 1).none { it in PLAIN_HOST_STOPS }

    fun matches(r: FilterRequest): Boolean {
        if ((types and r.type) == 0) return false
        if (party == 1 && !r.thirdParty) return false
        if (party == 2 && r.thirdParty) return false
        if ((domainsInclude != null || domainsExclude != null) && !domainOptionMatches(r.topHost)) return false
        return patternMatches(r)
    }

    private fun domainOptionMatches(topHost: String): Boolean {
        domainsExclude?.forEach { if (DomainUtil.hostMatches(topHost, it)) return false }
        val inc = domainsInclude
        if (inc != null) {
            inc.forEach { if (DomainUtil.hostMatches(topHost, it)) return true }
            return false
        }
        return true
    }

    private fun patternMatches(r: FilterRequest): Boolean {
        val url = r.url
        if (segments.isEmpty()) return true

        if (anchorHost) {
            // The first segment must start at the host or at a label boundary inside it.
            for (p in r.hostStart until r.hostEnd) {
                if (p != r.hostStart && url[p - 1] != '.') continue
                if (matchFrom(url, p)) return true
            }
            return false
        }
        if (anchorStart) return matchFrom(url, 0)

        for (p in 0..url.length) if (matchFrom(url, p)) return true
        return false
    }

    // The first segment matches exactly at p0; the remaining wildcard-separated segments match greedily leftmost
    // (which is correct for '*' semantics).
    private fun matchFrom(url: String, p0: Int): Boolean {
        val segs = segments
        val used0 = segmentAt(url, p0, segs[0])
        if (used0 < 0) return false
        var pos = p0 + used0
        if (segs.size == 1) return !anchorEnd || pos == url.length

        for (i in 1 until segs.size) {
            val last = i == segs.size - 1
            if (last && anchorEnd) {
                for (p in pos..url.length) {
                    val u = segmentAt(url, p, segs[i])
                    if (u >= 0 && p + u == url.length) return true
                }
                return false
            }
            var found = -1
            var foundUsed = 0
            for (p in pos..url.length) {
                val u = segmentAt(url, p, segs[i])
                if (u >= 0) { found = p; foundUsed = u; break }
            }
            if (found < 0) return false
            pos = found + foundUsed
        }
        return true
    }

    companion object {
        private val PLAIN_HOST_STOPS = charArrayOf('/', '?', ':', '^', '*')

        /** Does [seg] match [url] at index [p]? '^' matches one separator character, or the end of the URL. Returns chars used, or -1. */
        private fun segmentAt(url: String, p: Int, seg: String): Int {
            var u = p
            for (c in seg) {
                if (c == '^') {
                    if (u == url.length) continue
                    if (!isSeparator(url[u])) return -1
                    u++
                } else {
                    if (u >= url.length || url[u] != c) return -1
                    u++
                }
            }
            return u - p
        }

        fun isSeparator(c: Char): Boolean =
            !(c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_' || c == '-' || c == '.' || c == '%')
    }
}
