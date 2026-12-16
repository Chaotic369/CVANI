package com.vani.app

import com.vani.app.data.*
import com.vani.app.data.Target
import com.vani.app.executor.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** The page suddenly zooms in while Vani is writing. */
class TypingZoomTest {
    private class Page(val zoomOnType: Boolean = false, val zoomOnTap: Boolean = false) : ScreenDriver {
        var zoom = 1.0; var value: String? = null; var pinches = 0; var doubleTaps = 0
        private inner class Field(b: Bounds) : UiNode by FakeNode(viewId = "q", editable = true, bounds = b) {
            override val text: String? get() = value
            override fun setText(value: String): Boolean { this@Page.value = value; if (zoomOnType) zoom = 2.0; return true }
        }
        private class Sheet(kids: List<UiNode>, val side: Boolean) : UiNode by FakeNode(bounds = Bounds(0, 0, 1000, 2000), scrollable = true, children = kids) {
            override val canScrollRight get() = side
        }
        override suspend fun root(): UiNode {
            val rows = (0 until 8).map { i ->
                val l = (40 * zoom).toInt(); val t = (300 + 120 * i * zoom).toInt()
                FakeNode(text = "Line $i of the article", bounds = Bounds(l, t, l + (700 * zoom).toInt(), t + (40 * zoom).toInt()))
            }
            // zoomed by a tap, the search pill and its field are pushed off the screen
            val pill = if (zoomOnTap && zoom > 1.2) emptyList() else listOf(
                if (zoomOnTap && !opened) FakeNode(text = "Search", bounds = Bounds(100, 150, 900, 230))
                else Field(Bounds(100, 150, 900, 230)))
            return Sheet(rows + pill, zoom > 1.2)
        }
        var opened = false
        override suspend fun currentPackage() = "com.android.chrome"
        override suspend fun screenSize() = 1000 to 2000
        override suspend fun tapAt(x: Int, y: Int): Boolean { if (zoomOnTap && !opened) { opened = true; zoom = 2.0 }; return true }
        override suspend fun doubleTapAt(x: Int, y: Int): Boolean { doubleTaps++; zoom = 1.0; return true }
        override suspend fun longPressAt(x: Int, y: Int) = false
        override suspend fun swipe(direction: String, gentle: Boolean) = false
        override suspend fun back() = false
        override suspend fun launch(packageName: String) = true
        override suspend fun pause(ms: Long) {}
        override suspend fun pinchRadii(cx: Int, cy: Int, r0: Int, r1: Int, durationMs: Long): Boolean {
            pinches++; zoom = (zoom * r1.toDouble() / r0).coerceAtLeast(1.0); return true
        }
    }

    @Before fun reset() { StepExecutor(Page()).forgetZoomSizes(); ScreenRules.provider = { listOf("check zoom after type") } }
    @org.junit.After fun clear() { ScreenRules.provider = { emptyList() } }

    @Test fun zoomRightAfterTypingIsUndoneInTheSameStep() = runTest {
        val p = Page(zoomOnType = true)
        StepExecutor(p, failOnNoEffect = false).runStep(Step(StepType.SET_TEXT, Target(viewId = "q"), value = "hello", timeoutMs = 4000, retries = 0))
        assertEquals("hello", p.value); assertEquals(1.0, p.zoom, 0.3)
        assertEquals("a double-tap could drop the cursor", 0, p.doubleTaps)
    }

    @Test fun zoomThatPushesTheFieldAwayIsUndoneAndTheTextIsStillWritten() = runTest {
        val p = Page(zoomOnTap = true)
        StepExecutor(p, failOnNoEffect = false).runStep(Step(StepType.SET_TEXT, Target(text = "Search"), value = "hello", timeoutMs = 6000, retries = 0))
        assertEquals("hello", p.value); assertEquals(1.0, p.zoom, 0.3)
    }
}
