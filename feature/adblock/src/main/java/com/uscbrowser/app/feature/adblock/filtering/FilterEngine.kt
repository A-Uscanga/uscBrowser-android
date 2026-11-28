package com.uscbrowser.app.feature.adblock.filtering

/**
 * Parses one line of an Adblock Plus / uBlock Origin list into a [NetworkFilter]. Returns null for comments, cosmetic
 * rules and anything this engine does not implement (regex filters, redirect=, removeparam=, csp=, popup, ...): an
 * unsupported rule is skipped, never half-applied. Port of FilterParser.cs.
 */
object FilterParser {
    private val KNOWN_OPTIONS = hashSetOf(
        "third-party", "3p", "first-party", "1p", "strict1p", "strict3p",
        "script", "image", "stylesheet", "css", "object", "xmlhttprequest", "xhr", "subdocument", "frame", "ping", "beacon",
        "media", "font", "websocket", "other", "document", "doc", "all", "popup", "inline-script", "inline-font",
        "important", "match-case", "domain", "from", "to", "denyallow", "method", "badfilter",
        "redirect", "redirect-rule", "removeparam", "queryprune", "csp", "replace", "cookie", "header", "permissions",
        "generichide", "ghide", "elemhide", "ehide", "specifichide", "shide", "genericblock", "empty", "mp4", "webrtc", "uritransform",
    )

    fun parse(rawLine: String): NetworkFilter? {
        val line = rawLine.trim()
        if (line.isEmpty() || line[0] == '!' || line[0] == '[') return null
        if (line.contains("##") || line.contains("#@#") || line.contains("#?#") || line.contains("#$#") || line.contains("#%#")) return null

        val f = NetworkFilter().also { it.raw = line }
        var body = line
        if (body.startsWith("@@")) { f.exception = true; body = body.substring(2) }

        // Options: everything after the last '$' when it starts with a known option name.
        var options: String? = null
        val dollar = body.lastIndexOf('$')
        if (dollar >= 0) {
            val candidate = body.substring(dollar + 1)
            var first = candidate.split(',')[0].trimStart('~')
            val eq = first.indexOf('=')
            if (eq >= 0) first = first.substring(0, eq)
            if (first.lowercase() in KNOWN_OPTIONS) { options = candidate; body = body.substring(0, dollar) }
        }

        if (options != null && !applyOptions(f, options)) return null
        f.key = if (f.badFilter) buildKey(line) else line

        // Regex filters (/.../) are skipped: expensive and rare.
        if (body.length > 2 && body[0] == '/' && body.last() == '/') return null

        if (body.startsWith("||")) { f.anchorHost = true; body = body.substring(2) }
        else if (body.startsWith("|")) { f.anchorStart = true; body = body.substring(1) }
        if (body.endsWith("|")) { f.anchorEnd = true; body = body.dropLast(1) }

        body = body.lowercase()
        val segments = body.split('*').filter { it.isNotEmpty() }
        // A leading/trailing '*' means that side is open, so the matching anchor makes no sense.
        if (body.startsWith("*")) { f.anchorHost = false; f.anchorStart = false }
        if (body.endsWith("*")) f.anchorEnd = false
        f.segments = segments.toTypedArray()

        // A rule with no pattern and no restricting option would block everything: ignore it.
        if (segments.isEmpty() && f.types == RequestType.DEFAULT && f.domainsInclude == null && f.party == 0) return null
        return f
    }

    private fun buildKey(line: String): String {
        val dollar = line.lastIndexOf('$')
        if (dollar < 0) return line
        val joined = line.substring(dollar + 1).split(',').filter { it != "badfilter" }.joinToString(",")
        return if (joined.isEmpty()) line.substring(0, dollar) else line.substring(0, dollar) + "$" + joined
    }

    /** Returns false when the filter uses an option this engine cannot honour. */
    private fun applyOptions(f: NetworkFilter, options: String): Boolean {
        var include = RequestType.NONE
        var exclude = RequestType.NONE
        val inc = ArrayList<String>()
        val exc = ArrayList<String>()

        for (raw in options.split(',')) {
            var opt = raw.trim()
            if (opt.isEmpty()) continue
            val neg = opt[0] == '~'
            if (neg) opt = opt.substring(1)
            var name = opt
            var value = ""
            val eq = opt.indexOf('=')
            if (eq >= 0) { name = opt.substring(0, eq); value = opt.substring(eq + 1) }
            name = name.lowercase()

            when (name) {
                "third-party", "3p", "strict3p" -> f.party = if (neg) 2 else 1
                "first-party", "1p", "strict1p" -> f.party = if (neg) 1 else 2
                "important" -> f.important = true
                "match-case" -> Unit // matching is case-insensitive here
                "badfilter" -> f.badFilter = true
                "domain", "from" -> for (d in value.split('|').filter { it.isNotEmpty() }) {
                    if (d[0] == '~') exc.add(d.substring(1).lowercase()) else inc.add(d.lowercase())
                }
                "all" -> include = include or RequestType.ALL
                else -> {
                    val t = typeOf(name)
                    if (t == RequestType.NONE) return false // unsupported option
                    if (neg) exclude = exclude or t else include = include or t
                }
            }
        }

        if (include != RequestType.NONE) f.types = include
        if (exclude != RequestType.NONE) f.types = f.types and exclude.inv()
        if (inc.isNotEmpty()) f.domainsInclude = inc.toTypedArray()
        if (exc.isNotEmpty()) f.domainsExclude = exc.toTypedArray()
        return true
    }

    private fun typeOf(name: String): Int = when (name) {
        "script", "inline-script" -> RequestType.SCRIPT
        "image" -> RequestType.IMAGE
        "stylesheet", "css" -> RequestType.STYLESHEET
        "object" -> RequestType.OBJECT
        "xmlhttprequest", "xhr" -> RequestType.XML_HTTP_REQUEST
        "subdocument", "frame" -> RequestType.SUB_DOCUMENT
        "ping", "beacon" -> RequestType.PING
        "media" -> RequestType.MEDIA
        "font", "inline-font" -> RequestType.FONT
        "websocket" -> RequestType.WEB_SOCKET
        "other" -> RequestType.OTHER
        "document", "doc" -> RequestType.DOCUMENT
        else -> RequestType.NONE // popup, denyallow, redirect, removeparam, csp, ...: not implemented
    }
}

data class FilterVerdict(val block: Boolean, val rule: String? = null) {
    companion object { val ALLOW = FilterVerdict(false) }
}

/**
 * Immutable, thread-safe matcher built from filter lists. Filters are indexed by the longest alphanumeric token of
 * their pattern (the approach uBlock Origin / Brave's adblock-rust use), so a request is only compared against the
 * few filters that share one of its tokens instead of against every rule. Port of FilterEngine.cs.
 */
class FilterEngine private constructor(
    private val block: Map<String, List<NetworkFilter>>,
    private val allow: Map<String, List<NetworkFilter>>,
    private val important: Map<String, List<NetworkFilter>>,
    private val documentAllow: List<NetworkFilter>, // @@...$document: switches the engine off for a whole page
    val filterCount: Int,
) {
    fun match(url: String, topHost: String, type: Int): FilterVerdict {
        if (filterCount == 0) return FilterVerdict.ALLOW
        val r = FilterRequest(url, topHost, type)

        // Important blocks beat every normal exception.
        find(important, r)?.let { return FilterVerdict(true, it.raw) }

        val hit = find(block, r) ?: return FilterVerdict.ALLOW
        return if (find(allow, r) != null) FilterVerdict.ALLOW else FilterVerdict(true, hit.raw)
    }

    /** $document exceptions (@@||site^$document): the whole page is exempt from blocking. */
    fun isPageExempt(pageUrl: String, topHost: String): Boolean {
        if (documentAllow.isEmpty() || pageUrl.isEmpty()) return false
        val r = FilterRequest(pageUrl, topHost, RequestType.DOCUMENT)
        return documentAllow.any { it.matches(r) }
    }

    /** Hosts of unconditional "||host^" block rules: useful to pre-filter requests cheaply. */
    fun plainBlockedHosts(): Sequence<String> = block.values.asSequence().flatten()
        .filter { it.isPlainHost && it.types == RequestType.DEFAULT && it.party != 2 && it.domainsInclude == null && it.domainsExclude == null }
        .map { it.segments[0].dropLast(1) }

    private fun find(index: Map<String, List<NetworkFilter>>, r: FilterRequest): NetworkFilter? {
        if (index.isEmpty()) return null
        val url = r.url
        var i = 0
        while (i < url.length) {
            while (i < url.length && !isTokenChar(url[i])) i++
            val start = i
            while (i < url.length && isTokenChar(url[i])) i++
            if (i - start < 2) continue
            index[url.substring(start, i)]?.let { list -> for (f in list) if (f.matches(r)) return f }
        }
        index[""]?.let { list -> for (f in list) if (f.matches(r)) return f }
        return null
    }

    companion object {
        val EMPTY = FilterEngine(emptyMap(), emptyMap(), emptyMap(), emptyList(), 0)

        fun build(lines: Sequence<String>): FilterEngine {
            val parsed = ArrayList<NetworkFilter>(200_000)
            val cancelled = HashSet<String>()
            for (line in lines) {
                val f = FilterParser.parse(line) ?: continue
                if (f.badFilter) { cancelled.add(f.key); continue }
                parsed.add(f)
            }

            val block = HashMap<String, MutableList<NetworkFilter>>()
            val allow = HashMap<String, MutableList<NetworkFilter>>()
            val important = HashMap<String, MutableList<NetworkFilter>>()
            val documentAllow = ArrayList<NetworkFilter>()
            var count = 0

            for (f in parsed) {
                if (f.key in cancelled) continue
                count++
                if (f.exception && (f.types and RequestType.DOCUMENT) != 0) {
                    documentAllow.add(f)
                    if (f.types == RequestType.DOCUMENT) continue
                }
                val target = if (f.exception) allow else if (f.important) important else block
                target.getOrPut(token(f)) { ArrayList(2) }.add(f)
            }
            return FilterEngine(block, allow, important, documentAllow, count)
        }

        // The longest run of letters/digits that is completely delimited inside the pattern: any URL matching the filter
        // must contain exactly that run, so it can be used as a lookup key. Filters without one go to the "" bucket.
        private fun token(f: NetworkFilter): String {
            var best = ""
            for (i in f.segments.indices) {
                val seg = f.segments[i]
                val leftClosed = i == 0 && (f.anchorHost || f.anchorStart)
                val rightClosed = i == f.segments.size - 1 && f.anchorEnd
                var pos = 0
                while (pos < seg.length) {
                    while (pos < seg.length && !isTokenChar(seg[pos])) pos++
                    val start = pos
                    while (pos < seg.length && isTokenChar(seg[pos])) pos++
                    if (pos == start) break
                    val opensLeft = start == 0 && !leftClosed             // may extend left through a '*'
                    val opensRight = pos == seg.length && !rightClosed    // may extend right through a '*' or the open end
                    if (opensLeft || opensRight) continue
                    if (pos - start > best.length) best = seg.substring(start, pos)
                }
            }
            return if (best.length >= 2) best else ""
        }

        private fun isTokenChar(c: Char) = c in 'a'..'z' || c in '0'..'9'
    }
}
