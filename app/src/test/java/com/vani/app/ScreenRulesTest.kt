package com.vani.app

import com.vani.app.executor.ScreenRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenRulesTest {
    @Test fun parsesTheRuleForms() {
        val r = ScreenRules.parse("ON Rate this app => TAP Not now")!!
        assertEquals("Rate this app", r.whenText); assertEquals("TAP", r.verb); assertEquals("Not now", r.arg)
        assertEquals("BACK", ScreenRules.parse("ON Update available => BACK")!!.verb)
        assertNull(ScreenRules.parse("ON x => DANCE"))
        assertNull(ScreenRules.parse("ON x => TAP"))
        assertNull(ScreenRules.parse("WHEN hello => []"))
    }

    @Test fun newestMatchingRuleWins() {
        val rules = listOf("ON Rate this app => TAP Not now", "ON Rate => TAP Later")
        assertEquals("Later", ScreenRules.match(rules, listOf("Rate this app"))!!.arg)
        assertNull(ScreenRules.match(rules, listOf("Home")))
    }

    @Test fun aRuleCannotLoopForever() {
        ScreenRules.reset()
        val r = ScreenRules.parse("ON a => BACK")!!
        assertTrue((1..ScreenRules.MAX_FIRES).all { ScreenRules.allow(r, 1000L + it) })
        assertFalse(ScreenRules.allow(r, 1010L))
        assertTrue(ScreenRules.allow(r, 1000L + ScreenRules.WINDOW_MS + 100))
        ScreenRules.reset()
    }
}
