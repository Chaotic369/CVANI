package com.vani.app

import com.vani.app.assistant.TimerWords
import org.junit.Assert.*
import org.junit.Test

class TimerWordsTest {
    @Test fun durations() {
        assertEquals(30L, TimerWords.durationSec("add 30 seconds"))
        assertEquals(30L, TimerWords.durationSec("add thirty seconds to the timer"))
        assertEquals(150L, TimerWords.durationSec("2 minutes 30 seconds"))
        assertEquals(60L, TimerWords.durationSec("add a minute"))
        assertEquals(30L, TimerWords.durationSec("half a minute more"))
        assertEquals(5400L, TimerWords.durationSec("one and a half hours"))
        assertEquals(0L, TimerWords.durationSec("set an alarm for 5 pm"))
    }
    @Test fun adds() {
        for (t in listOf("add 30 seconds to the timer", "add 30 seconds", "30 more seconds", "another 30 seconds on the timer", "extend the timer by 30 seconds", "make the timer 30 seconds longer", "add thirty seconds to the countdown"))
            assertEquals(t, "add_time" to 30L, TimerWords.adjust(t, true))
        assertEquals("add_time" to 30L, TimerWords.adjust("add 30 seconds to the existing timer", false))
    }
    @Test fun subtracts() {
        for (t in listOf("remove 30 seconds from the timer", "subtract 30 seconds", "take off 30 seconds", "make the timer 30 seconds shorter", "30 seconds less"))
            assertEquals(t, "subtract_time" to 30L, TimerWords.adjust(t, true))
    }
    @Test fun newTimersAreNotAdjustments() {
        assertNull(TimerWords.adjust("set a timer for 5 minutes plus 30 seconds", true))
        assertNull(TimerWords.adjust("start a timer for 10 minutes", true))
        assertNull(TimerWords.adjust("add another timer for 5 minutes", true))
        assertNull(TimerWords.adjust("add 30 seconds", false))   // no timer running, no timer word: not ours
    }
    @Test fun saysTime() {
        assertEquals("2 minutes 30 seconds", TimerWords.say(150))
        assertEquals("1 hour", TimerWords.say(3600))
        assertEquals("45 seconds", TimerWords.say(45))
    }
}
