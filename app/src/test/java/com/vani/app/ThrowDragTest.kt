package com.vani.app

import com.vani.app.executor.HumanGesture
import org.junit.Assert.*
import org.junit.Test

class ThrowDragTest {
    private val w = 1080; private val h = 2400

    @Test fun draggingAFileUpOffTheTopIsAThrow() {
        // finger goes UP the screen: y gets smaller, and it ends in the top 7%
        assertTrue(HumanGesture.isThrow(540 to 1200, 540 to 60, w, h))
    }

    @Test fun otherEdgesCountToo() {
        assertTrue("down off the bottom", HumanGesture.isThrow(540 to 1200, 540 to 2380, w, h))
        assertTrue("left", HumanGesture.isThrow(540 to 1200, 10 to 1200, w, h))
        assertTrue("right", HumanGesture.isThrow(540 to 1200, 1075 to 1200, w, h))
    }

    @Test fun placingOrSlidingIsNotAThrow() {
        assertFalse("drop in the middle (reorder, folder)", HumanGesture.isThrow(540 to 1500, 540 to 900, w, h))
        assertFalse("starts at an edge (a pull, not a throw)", HumanGesture.isThrow(540 to 30, 540 to 60, w, h))
        assertFalse("starts at an edge and ends at the other", HumanGesture.isThrow(540 to 20, 540 to 2390, w, h))
        assertFalse("too short to be a throw", HumanGesture.isThrow(540 to 300, 540 to 150, w, h))
        assertFalse("no screen size", HumanGesture.isThrow(1 to 1, 2 to 2, 0, 0))
    }

    @Test fun aThrowLeavesAtSpeed() {
        // constant speed over the whole stroke: 1100 px in the flick time is well above a fling threshold (about 1000 px/s)
        val ms = HumanGesture.flickMs(1100.0)
        assertTrue(1100.0 / (ms / 1000.0) > 3000.0)
    }
}
