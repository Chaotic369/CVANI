package com.vani.app

import com.vani.app.executor.ScrollPower
import org.junit.Assert.*
import org.junit.Test

class ScrollPowerTest {
    @Test fun namesAreNormalised() {
        assertEquals("slow", ScrollPower.norm("Slowly"))
        assertEquals("fast", ScrollPower.norm("quickly"))
        assertEquals("top", ScrollPower.norm("to the top"))
        assertEquals("bottom", ScrollPower.norm("to_bottom"))
        assertEquals("until", ScrollPower.norm("until"))
        assertNull(ScrollPower.norm(null))
        assertNull(ScrollPower.norm("  "))
    }

    @Test fun fastIsLongerAndHarderThanNormal() {
        val n = ScrollPower.of(null, null); val f = ScrollPower.of("fast", null)
        assertTrue("longer", f.frac > n.frac)
        assertTrue("harder (shorter stroke)", f.ms < n.ms)
        assertEquals("two chained flings", 2, f.flings)
        assertEquals("one fling by default", 1, n.flings)
        assertTrue("default is longer than the old 0.66", n.frac >= 0.78f)
    }

    @Test fun topAndBottomHitHardAndSlowStaysControlled() {
        for (m in listOf("top", "bottom", "to the bottom")) assertEquals(2, ScrollPower.of(m, null).flings)
        val s = ScrollPower.of("slow", null)
        assertTrue("slow is a controlled drag, not a fling", s.ms >= 700L)
        assertEquals(1, s.flings)
        assertTrue(s.frac < ScrollPower.of(null, null).frac)
    }

    @Test fun anAskedForAmountIsKeptAndClamped() {
        assertEquals(0.3f, ScrollPower.of(null, 0.3f).frac, 0f)
        assertEquals(700L, ScrollPower.of(null, 0.3f).ms)
        assertEquals(0.96f, ScrollPower.of("fast", 2f).frac, 0f)
        assertEquals(0.12f, ScrollPower.of("slow", 0.01f).frac, 0f)
    }

    private fun m(s: String) = com.vani.app.assistant.LocalControls.match(s)

    @Test fun voiceIntensities() {
        assertNull(m("scroll down")!!.args["mode"])
        assertEquals("slow", m("scroll slowly down")!!.args["mode"])
        assertEquals("slow", m("slow scroll up")!!.args["mode"])
        assertEquals("fast", m("scroll down fast")!!.args["mode"])
        assertEquals("fast", m("fast scroll down")!!.args["mode"])
        assertEquals("down", m("scroll fast down")!!.args["direction"])
        assertEquals("bottom", m("scroll to the bottom")!!.args["mode"])
        assertEquals("down", m("scroll to the bottom")!!.args["direction"])
        assertEquals("top", m("fast scroll to top")!!.args["mode"])
        assertEquals("up", m("scroll all the way to the top")!!.args["direction"])
        assertEquals("slow", m("scroll slowly to the bottom")!!.args["mode"])
        assertEquals("bottom", m("go to the bottom")!!.args["mode"])
    }
}
