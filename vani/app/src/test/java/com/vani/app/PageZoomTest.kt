package com.vani.app

import com.vani.app.data.Step
import com.vani.app.data.StepType
import com.vani.app.data.Target
import com.vani.app.executor.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test

/** F20: a zoomed-in browser page is detected before a tap and reset (double-tap, then measured pinches), or the step stops. */
class PageZoomTest {
    /** A browser page: text rows and a "Buy" button. [zoom] > 1 means zoomed in; the hSlope gives the sideways-scroll sign. */
    private class Browser(var zoom: Double = 1.0, val doubleTapResets: Boolean = true, val pinchWorks: Boolean = true, val minZoom: Double = 1.0) : ScreenDriver {
        val taps = mutableListOf<Pair<Int, Int>>(); var doubleTaps = 0; var pinches = 0
        private class Scroller(bounds: Bounds, kids: List<UiNode>, val side: Boolean) : UiNode by FakeNode(bounds = bounds, scrollable = true, children = kids) {
            override val canScrollRight get() = side
            override val scrollable get() = true
        }
        override suspend fun root(): UiNode? {
            val rows = (0 until 8).map { i ->
                val l = (40 * zoom).toInt(); val t = (300 + 120 * i * zoom).toInt()
                FakeNode(text = "Line $i of the article", bounds = Bounds(l, t, l + (700 * zoom).toInt(), t + (40 * zoom).toInt()))
            }
            val buy = FakeNode(text = "Buy", bounds = Bounds(100, 1700, 400, 1800), onClick = { taps += 100 to 1700 })
            return Scroller(Bounds(0, 0, 1000, 2000), rows + buy, side = zoom > 1.2)
        }
        override suspend fun currentPackage() = "com.android.chrome"
        override suspend fun screenSize() = 1000 to 2000
        override suspend fun tapAt(x: Int, y: Int): Boolean { taps += x to y; return true }
        override suspend fun doubleTapAt(x: Int, y: Int): Boolean { doubleTaps++; if (doubleTapResets) zoom = 1.0; return true }
        override suspend fun longPressAt(x: Int, y: Int) = false
        override suspend fun swipe(direction: String, gentle: Boolean) = false
        override suspend fun back() = false
        override suspend fun launch(packageName: String) = true
        override suspend fun pause(ms: Long) {}
        override suspend fun pinchRadii(cx: Int, cy: Int, r0: Int, r1: Int, durationMs: Long): Boolean {
            pinches++
            if (pinchWorks) zoom = (zoom * r1.toDouble() / r0).coerceAtLeast(minZoom)
            return true
        }
    }
    @Before fun reset() { StepExecutor(Browser()).forgetZoomSizes(); ScreenRules.provider = { emptyList() } }
    @After fun clear() { ScreenRules.provider = { emptyList() } }

    private val tapBuy = Step(StepType.TAP, Target(text = "Buy"), timeoutMs = 400, retries = 0)

    private fun rule(r: String) { ScreenRules.provider = { listOf(r) } }
    private suspend fun run(b: Browser) = StepExecutor(b, failOnNoEffect = false).runStep(tapBuy)

    @Test fun withoutARuleZoomIsNeverTouched() = runTest {
        val b = Browser(zoom = 1.8); run(b)
        assertEquals(1.8, b.zoom, 0.001); assertEquals(0, b.doubleTaps); assertEquals(0, b.pinches)
    }

    @Test fun aRuleForThisStepRepairsAZoomedPageAfterIt() = runTest {
        rule("check zoom after tap Buy"); val b = Browser(zoom = 1.8); val msg = run(b)
        assertEquals(1.0, b.zoom, 0.001); assertTrue(msg, msg.contains("page zoom was reset"))
    }

    @Test fun aRuleForAnotherStepDoesNothing() = runTest {
        rule("CHECK ZOOM AFTER TAP Send"); val b = Browser(zoom = 1.8); run(b)
        assertEquals(1.8, b.zoom, 0.001)
    }

    @Test fun aShrunkenPageIsEnlargedWhenARuleAsks() = runTest {
        rule("check zoom after any step"); val b = Browser(zoom = 0.3); run(b)
        assertTrue("zoom=${b.zoom}", b.zoom > 0.7)
    }

    @Test fun aPageThatCannotBeFixedIsReportedNotHidden() = runTest {
        rule("check zoom after tap"); val msg = run(Browser(zoom = 2.0, doubleTapResets = false, pinchWorks = false))
        assertTrue(msg, msg.contains("still wrong"))
    }

    @Test fun theNormalSizeOfASiteIsRememberedAndSmallerThanItTextCountsAsZoomed() {
        val calm = PageZoom.Look(false, 0, 40.0)
        val b = PageZoom.Baselines(); b.remember("chrome|a.com", calm)
        assertEquals(40.0, b.get("chrome|a.com")!!, 0.0)
        assertTrue(PageZoom.zoomed(PageZoom.Look(false, 0, 60.0), 40.0))
        assertFalse(PageZoom.zoomed(PageZoom.Look(false, 0, 44.0), 40.0))
        assertFalse("without a baseline a scroll alone is not enough", PageZoom.zoomed(PageZoom.Look(true, 0, 90.0), null))
        assertTrue(PageZoom.zoomed(PageZoom.Look(true, 4, 90.0), null))
        b.remember("chrome|b.com", PageZoom.Look(true, 5, 80.0)); assertNull("a zoomed look is never remembered as normal", b.get("chrome|b.com"))
    }

    @Test fun scaleBackAimsAtTheNormalSize() {
        assertEquals(0.5, PageZoom.scaleBack(PageZoom.Look(false, 0, 80.0), 40.0), 1e-9)
        assertEquals(0.6, PageZoom.scaleBack(PageZoom.Look(true, 4, 80.0), null), 1e-9)
    }

    @Test fun theGuardIsOnlyForBrowsersAndNeverForThePinchStepItself() = runTest {
        val inner = Browser(zoom = 2.0)
        val d = object : ScreenDriver by inner { override suspend fun currentPackage() = "com.shop.app" }
        StepExecutor(d, failOnNoEffect = false).runStep(tapBuy)
        assertEquals(0, inner.doubleTaps)
        val c = Browser(zoom = 1.5)
        StepExecutor(c, failOnNoEffect = false).runStep(Step(StepType.PINCH, value = "in", timeoutMs = 3000, retries = 0))
        assertEquals(0, c.doubleTaps)
    }

    @Test fun aZoomInTheUserAskedForIsNotUndoneByTheNextTap() = runTest {
        val b = Browser()
        val ex = StepExecutor(b, failOnNoEffect = false)
        ex.runStep(Step(StepType.PINCH, value = "in", scale = 1.8f, timeoutMs = 3000, retries = 0))
        assertTrue(b.zoom > 1.3)
        ex.runStep(tapBuy)
        assertEquals("zoom kept", 0, b.doubleTaps)
        ex.forgetZoomSizes()
    }




    @Test fun tinyTextIsSmallAndNormalTextIsNot() {
        assertEquals(PageZoom.Fault.SMALL, PageZoom.fault(PageZoom.Look(false, 0, null, 10.0), null, 2000))
        assertEquals(PageZoom.Fault.NONE, PageZoom.fault(PageZoom.Look(false, 0, 40.0), null, 2000))
        assertEquals(PageZoom.Fault.SMALL, PageZoom.fault(PageZoom.Look(false, 0, 20.0), 40.0, 2000))
    }
}
