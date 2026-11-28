package com.uscbrowser.app.feature.adblock.domain

/**
 * Request-level ad/tracker blocking, driven by the full Adblock Plus / uBlock Origin filter engine
 * (same semantics as the desktop FilterEngine: anchors, wildcards, ^ separators, type/party/domain options,
 * exceptions, $important, $badfilter and $document page exemptions). [type] is a [com.uscbrowser.app.feature.adblock.filtering.RequestType] value.
 */
interface AdBlockEngine {
    fun shouldBlock(url: String, topHost: String, type: Int): Boolean

    /** True when a `@@...$document` exception exempts the whole page from blocking. */
    fun isPageExempt(pageUrl: String, topHost: String): Boolean
}
