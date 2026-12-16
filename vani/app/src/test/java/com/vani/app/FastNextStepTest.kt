package com.vani.app

import com.vani.app.data.*
import com.vani.app.data.Target
import com.vani.app.executor.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** A page that never goes quiet (rotating ad) must not hold up the next step once its target is there. */
class FastNextStepTest {
    private class Busy : ScreenDriver {
        var opened = false; var sent = false; var reads = 0; var waited = 0L
        override suspend fun root(): UiNode {
            val ad = FakeNode(text = "Ad ${reads++}", bounds = Bounds(0, 1500, 1000, 1600))
            val button = if (!opened) FakeNode(text = "Open", bounds = Bounds(100, 100, 400, 200), onClick = { opened = true })
                else FakeNode(text = "Send", bounds = Bounds(100, 300, 400, 400), onClick = { sent = true })
            return FakeNode(bounds = Bounds(0, 0, 1000, 2000), children = listOf(ad, button))
        }
        override suspend fun currentPackage() = "app"
        override suspend fun screenSize() = 1000 to 2000
        override suspend fun tapAt(x: Int, y: Int): Boolean { if (y < 250) opened = true else sent = true; return true }
        override suspend fun longPressAt(x: Int, y: Int) = false
        override suspend fun swipe(direction: String, gentle: Boolean) = false
        override suspend fun back() = false
        override suspend fun launch(packageName: String) = true
        override suspend fun pause(ms: Long) { waited += ms }
    }

    private fun tap(label: String) = Step(StepType.TAP, Target(text = label), timeoutMs = 2000, retries = 0)

    @Test fun theNextStepStartsAsSoonAsItsTargetIsSteady() = runTest {
        val d = Busy()
        assertNull(StepExecutor(d).run(listOf(tap("Open"), tap("Send")), emptyMap()))
        assertTrue(d.opened && d.sent)
        val alone = Busy()
        assertNull(StepExecutor(alone).run(listOf(tap("Open")), emptyMap()))
        println("WAITED with next=${d.waited} single=${alone.waited}")
        assertTrue("${d.waited} vs ${alone.waited}", d.waited < alone.waited * 3 / 2)
    }
}
