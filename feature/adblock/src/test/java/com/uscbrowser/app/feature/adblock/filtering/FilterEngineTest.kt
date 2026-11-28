package com.uscbrowser.app.feature.adblock.filtering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterEngineTest {

    private fun engine(vararg rules: String) = FilterEngine.build(rules.asSequence())

    private fun FilterEngine.blocks(url: String, page: String = "news.example", type: Int = RequestType.SCRIPT) =
        match(url, page, type).block

    @Test
    fun `host rule blocks the domain and its subdomains but not look-alikes`() {
        val e = engine("||ads.com^")
        assertTrue(e.blocks("https://ads.com/banner.js"))
        assertTrue(e.blocks("https://cdn.ads.com/banner.js"))
        assertTrue(e.blocks("https://ads.com:8443/x"))
        assertFalse(e.blocks("https://badads.com/banner.js"))
        assertFalse(e.blocks("https://ads.company.org/banner.js"))
        assertFalse(e.blocks("https://safe.org/?ref=ads.company"))
    }

    @Test
    fun `separator matches punctuation or the end of the address`() {
        val e = engine("/track^")
        assertTrue(e.blocks("https://x.org/track?id=1"))
        assertTrue(e.blocks("https://x.org/track"))
        assertFalse(e.blocks("https://x.org/tracking"))
    }

    @Test
    fun `start and end anchors are honoured`() {
        val start = engine("|https://promo.")
        assertTrue(start.blocks("https://promo.example.org/a"))
        assertFalse(start.blocks("https://x.org/?u=https://promo.example.org"))
        val end = engine("/pixel.gif|")
        assertTrue(end.blocks("https://x.org/pixel.gif"))
        assertFalse(end.blocks("https://x.org/pixel.gif?cache=1"))
    }

    @Test
    fun `wildcard spans any text`() {
        val e = engine("/banner/*/ad_")
        assertTrue(e.blocks("https://x.org/banner/2026/summer/ad_1.png"))
        assertFalse(e.blocks("https://x.org/banner/ad.png"))
    }

    @Test
    fun `third party option only blocks requests to another site`() {
        val e = engine("||metrics.net^\$third-party")
        assertTrue(e.blocks("https://metrics.net/a.js", page = "shop.example"))
        assertFalse(e.blocks("https://metrics.net/a.js", page = "www.metrics.net"))
    }

    @Test
    fun `type options include and exclude resource types`() {
        val onlyScript = engine("||cdn.org^\$script")
        assertTrue(onlyScript.blocks("https://cdn.org/a", type = RequestType.SCRIPT))
        assertFalse(onlyScript.blocks("https://cdn.org/a", type = RequestType.IMAGE))
        val allButImages = engine("||cdn.org^\$~image")
        assertTrue(allButImages.blocks("https://cdn.org/a", type = RequestType.SCRIPT))
        assertFalse(allButImages.blocks("https://cdn.org/a", type = RequestType.IMAGE))
    }

    @Test
    fun `domain option limits a rule to the listed pages`() {
        val e = engine("/promo.js\$domain=shop.example|~safe.shop.example")
        assertTrue(e.blocks("https://x.org/promo.js", page = "shop.example"))
        assertTrue(e.blocks("https://x.org/promo.js", page = "www.shop.example"))
        assertFalse(e.blocks("https://x.org/promo.js", page = "safe.shop.example"))
        assertFalse(e.blocks("https://x.org/promo.js", page = "other.example"))
    }

    @Test
    fun `exception wins over a block and important wins over the exception`() {
        val allowed = engine("||ads.com^", "@@||ads.com/ok.js")
        assertFalse(allowed.blocks("https://ads.com/ok.js"))
        assertTrue(allowed.blocks("https://ads.com/other.js"))
        val forced = engine("||ads.com^\$important", "@@||ads.com/ok.js")
        assertTrue(forced.blocks("https://ads.com/ok.js"))
    }

    @Test
    fun `badfilter cancels the rule it names`() {
        val e = engine("||ads.com^\$script", "||ads.com^\$script,badfilter")
        assertFalse(e.blocks("https://ads.com/a.js"))
        assertEquals(0, e.filterCount)
    }

    @Test
    fun `document exception exempts the whole page`() {
        val e = engine("||ads.com^", "@@||trusted.example^\$document")
        assertTrue(e.isPageExempt("https://trusted.example/home", "trusted.example"))
        assertFalse(e.isPageExempt("https://other.example/home", "other.example"))
    }

    @Test
    fun `comments cosmetic rules regexes and unsupported options are skipped`() {
        for (rule in listOf(
            "! comment", "[Adblock Plus 2.0]", "example.org##.ad", "example.org#@#.ad", "/banner[0-9]+/",
            "||x.org^\$redirect=noop.js", "||x.org^\$csp=script-src 'none'", "",
        )) assertNull(rule, FilterParser.parse(rule))
    }

    @Test
    fun `matching ignores letter case`() {
        assertTrue(engine("||Ads.COM^").blocks("HTTPS://ADS.com/A.JS"))
    }

    @Test
    fun `an empty engine allows everything`() {
        assertFalse(FilterEngine.EMPTY.blocks("https://ads.com/a.js"))
    }

    @Test
    fun `built in rules block ad networks and leave ordinary pages alone`() {
        val e = FilterEngine.build(BuiltInFilters.lines().asSequence())
        assertTrue(e.blocks("https://securepubads.g.doubleclick.net/tag/js/gpt.js"))
        assertTrue(e.blocks("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js"))
        assertFalse(e.blocks("https://es.wikipedia.org/wiki/Portada", page = "es.wikipedia.org"))
    }

    @Test
    fun `same site is decided by the registrable domain`() {
        assertEquals("tienda.com.mx", DomainUtil.registrable("www.cdn.tienda.com.mx"))
        assertEquals("example.org", DomainUtil.registrable("a.b.example.org"))
        assertEquals("192.168.0.1", DomainUtil.registrable("192.168.0.1"))
        assertTrue(DomainUtil.sameSite("img.tienda.com.mx", "www.tienda.com.mx"))
        assertFalse(DomainUtil.sameSite("tienda.com.mx", "otra.com.mx"))
        assertTrue(DomainUtil.hostMatches("www.shop.co.uk", "shop.*"))
    }
}
