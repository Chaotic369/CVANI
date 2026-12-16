package com.vani.app

import com.vani.app.data.*
import com.vani.app.executor.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** A pause after an action ends when the screen has reacted, and is only a ceiling otherwise. */
class NoFixedPauseTest {
    private class Screen(val reports: Boolean) : ScreenDriver {
        var waited = 0L; var event = 0L
        override suspend fun root(): UiNode = FakeNode(text = "x", bounds = Bounds(0, 0, 100, 100))
        override suspend fun currentPackage() = "app"
        override suspend fun screenSize() = 1000 to 2000
        override suspend fun tapAt(x: Int, y: Int) = true
        override suspend fun longPressAt(x: Int, y: Int) = false
        override suspend fun swipe(direction: String, gentle: Boolean) = false
        override suspend fun back() = false
        override suspend fun launch(packageName: String) = true
        override suspend fun global(action: String): Boolean { if (reports) event = System.currentTimeMillis(); return true }
        override fun lastUiEventMs() = event
        override suspend fun pause(ms: Long) { waited += ms; Thread.sleep(ms) }
    }

    private suspend fun waitedFor(reports: Boolean): Long {
        val d = Screen(reports)
        StepExecutor(d).runStep(Step(StepType.GLOBAL, value = "home", retries = 0))
        return d.waited
    }

    @Test fun aReactionEndsThePauseAtOnce() = runTest { assertTrue(waitedFor(true) < 100) }
    @Test fun withoutAReactionThePauseIsAsBefore() = runTest { assertTrue(waitedFor(false) >= 400) }
}
