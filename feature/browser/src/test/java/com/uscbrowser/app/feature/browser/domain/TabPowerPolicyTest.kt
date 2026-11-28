package com.uscbrowser.app.feature.browser.domain

import com.uscbrowser.app.feature.browser.domain.TabPowerPolicy.TabState
import org.junit.Assert.assertEquals
import org.junit.Test

class TabPowerPolicyTest {

    private val policy = TabPowerPolicy(idleGraceMs = 20, mediaGraceMs = 120)

    private fun tab(id: String, onScreen: Boolean = false, audible: Boolean = false) = TabState(id, onScreen, audible)

    @Test
    fun `on screen tab stays awake in the foreground for as long as it is shown`() {
        val tabs = listOf(tab("a", onScreen = true))
        assertEquals(setOf("a"), policy.update(0, true, tabs))
        assertEquals(setOf("a"), policy.update(1_000_000, true, tabs))
    }

    @Test
    fun `hidden silent tab sleeps once its grace period is over`() {
        val tabs = listOf(tab("a", onScreen = true), tab("b"))
        assertEquals(setOf("a", "b"), policy.update(0, true, tabs))
        assertEquals(setOf("a", "b"), policy.update(19, true, tabs))
        assertEquals(setOf("a"), policy.update(20, true, tabs))
    }

    @Test
    fun `leaving the app lets the on screen tab sleep after the grace period`() {
        val tabs = listOf(tab("a", onScreen = true))
        policy.update(0, true, tabs)
        assertEquals(setOf("a"), policy.update(19, false, tabs))
        assertEquals(emptySet<String>(), policy.update(20, false, tabs))
    }

    @Test
    fun `audible tab never sleeps in the background`() {
        val tabs = listOf(tab("a", audible = true), tab("b"))
        policy.update(0, false, tabs)
        assertEquals(setOf("a"), policy.update(10_000, false, tabs))
    }

    @Test
    fun `a tab that was playing gets the long grace period after pausing`() {
        policy.update(0, false, listOf(tab("a", audible = true)))
        val paused = listOf(tab("a"))
        assertEquals(setOf("a"), policy.update(119, false, paused))
        assertEquals(emptySet<String>(), policy.update(120, false, paused))
    }

    @Test
    fun `a media command wakes a sleeping tab`() {
        val tabs = listOf(tab("a"))
        policy.update(0, false, tabs)
        assertEquals(emptySet<String>(), policy.update(500, false, tabs))
        policy.keepAwake("a", 500, 30)
        assertEquals(setOf("a"), policy.update(529, false, tabs))
        assertEquals(emptySet<String>(), policy.update(530, false, tabs))
    }

    @Test
    fun `a short reprieve never cuts a longer one`() {
        policy.keepMediaAwake("a", 0)
        policy.keepAwake("a", 0)
        assertEquals(setOf("a"), policy.update(100, false, listOf(tab("a"))))
    }

    @Test
    fun `a forgotten tab starts over with a fresh grace period`() {
        val tabs = listOf(tab("a"))
        policy.update(0, false, tabs)
        policy.forget("a")
        assertEquals(setOf("a"), policy.update(1_000, false, tabs))
    }
}
