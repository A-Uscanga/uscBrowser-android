package com.uscbrowser.app.feature.adblock.data

import com.uscbrowser.app.feature.adblock.domain.AdBlockEngine
import com.uscbrowser.app.feature.adblock.filtering.RequestType
import javax.inject.Inject
import javax.inject.Singleton

/** Delegates to whichever [com.uscbrowser.app.feature.adblock.filtering.FilterEngine] FilterListService currently holds. */
@Singleton
class AdBlockEngineImpl @Inject constructor(
    private val lists: FilterListService,
) : AdBlockEngine {

    override fun shouldBlock(url: String, topHost: String, type: Int): Boolean {
        if (type == RequestType.DOCUMENT) return false // the page itself is never blocked
        return lists.engine.match(url, topHost, type).block
    }

    override fun isPageExempt(pageUrl: String, topHost: String): Boolean =
        lists.engine.isPageExempt(pageUrl, topHost)
}
