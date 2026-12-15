package com.vani.app

import com.vani.app.executor.HumanGesture
import com.vani.app.executor.HumanTap
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

class HumanGestureTest {
    private fun joined(f: List<HumanGesture.Frame>, finger: Int) = f.map { it.fingers[finger] }

    @Test fun slicesAreChainedExactly() {
        val f = HumanGesture.pinch(500, 1000, 60, 400, 700)
        for (finger in 0..1) for (k in 1 until f.size) {
            val prevEnd = f[k - 1].fingers[finger].last(); val start = f[k].fingers[finger].first()
            assertEquals(prevEnd.first, start.first, 0.001f); assertEquals(prevEnd.second, start.second, 0.001f)
        }
    }

    @Test fun pinchStartsAndEndsExactlyAndFingersStayOpposite() {
        val f = HumanGesture.pinch(500, 1000, 60, 400, 700)
        val d = 0.70710678
        val a0 = f.first().fingers[0].first(); val b0 = f.first().fingers[1].first()
        assertEquals(500 - 60 * d, a0.first.toDouble(), 0.01); assertEquals(1000 + 60 * d, a0.second.toDouble(), 0.01)
        assertEquals(500 + 60 * d, b0.first.toDouble(), 0.01)
        val a1 = f.last().fingers[0].last(); val b1 = f.last().fingers[1].last()
        assertEquals(500 - 400 * d, a1.first.toDouble(), 0.01); assertEquals(500 + 400 * d, b1.first.toDouble(), 0.01)
        // the middle of the gesture keeps the centre within the few px of the bow
        for (fr in f) for (j in 0 until 3) {
            val a = fr.fingers[0][j]; val b = fr.fingers[1][j]
            assertEquals(500.0, ((a.first + b.first) / 2).toDouble(), 0.5); assertEquals(1000.0, ((a.second + b.second) / 2).toDouble(), 0.5)
        }
    }

    @Test fun speedIsSlowAtTheEndsAndFastInTheMiddle() {
        val f = HumanGesture.pinch(500, 1000, 60, 400, 700)
        val dist = f.map { fr -> val p = fr.fingers[0]; hypot(p.last().first - p.first().first, p.last().second - p.first().second) }
        assertTrue(dist[0] < dist[2] && dist.last() < dist[2])
        assertEquals("equal time per slice", f[0].ms, f[1].ms)
    }

    @Test fun durationsGrowWithTravelAndNeverShrinkBelowTheRequest() {
        assertTrue(HumanGesture.pinchDurationMs(340.0, 450) >= 560)
        assertEquals(900, HumanGesture.pinchDurationMs(10.0, 900))
        assertTrue(HumanGesture.dragDurationMs(800.0, 450) > 450)
        assertEquals("a long request is never cut short", 6000L, HumanGesture.dragDurationMs(100.0, 6000))
        assertEquals(3000L, HumanGesture.pinchDurationMs(100.0, 3000))
    }

    @Test fun dragKeepsWaypointsAndEndpointsExactly() {
        val pts = listOf(100f to 200f, 300f to 900f)
        val f = HumanGesture.drag(pts, 700)
        assertEquals(100f, f.first().fingers[0].first().first, 0.01f); assertEquals(200f, f.first().fingers[0].first().second, 0.01f)
        assertEquals(300f, f.last().fingers[0].last().first, 0.01f); assertEquals(900f, f.last().fingers[0].last().second, 0.01f)
        assertEquals(700L, f.sumOf { it.ms })
        val three = HumanGesture.drag(listOf(0f to 0f, 400f to 0f, 400f to 400f), 600)
        assertEquals(400f, three.last().fingers[0].last().first, 0.01f); assertEquals(400f, three.last().fingers[0].last().second, 0.01f)
    }

    @Test fun aTapLandsNearTheAimAndNeverFarAway() {
        var sx = 0.0; var sy = 0.0
        for (seed in 1L..500L) {
            val (x, y) = HumanTap.landing(500f, 900f, seed)
            assertTrue(Math.abs(x - 500f) <= HumanTap.MAX_MISS_PX + 0.01f); assertTrue(Math.abs(y - 900f) <= HumanTap.MAX_MISS_PX + 0.01f)
            sx += x - 500f; sy += y - 900f
        }
        assertTrue("no sideways bias", Math.abs(sx / 500) < 0.5 && Math.abs(sy / 500) < 0.5)
        assertEquals("same seed, same touch", HumanTap.landing(10f, 10f, 7), HumanTap.landing(10f, 10f, 7))
        assertTrue("different seeds differ", (1L..20L).map { HumanTap.landing(10f, 10f, it) }.toSet().size > 10)
    }

    @Test fun tapAndPauseTimesStayInsideHumanRanges() {
        for (seed in 1L..500L) {
            assertTrue(HumanTap.tapMs(seed) in 55..115)
            assertTrue(HumanTap.doubleGapMs(seed) in 70..130)
            assertTrue(HumanTap.longMs(550, seed) in 550..640)
        }
        assertTrue("not constant", (1L..50L).map { HumanTap.tapMs(it) }.toSet().size > 5)
    }
}
