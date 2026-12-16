package com.vani.app

import com.vani.app.assistant.TurnTiming
import org.junit.Assert.assertEquals
import org.junit.Test

class TurnTimingTest {
    @Test fun normalModeWaitsForTheSlider() {
        assertEquals(800, TurnTiming.of(false, 0.8f).silenceMs)
        assertEquals(1500, TurnTiming.of(false, 1.5f).silenceMs)
        assertEquals("END_SENSITIVITY_LOW", TurnTiming.of(false, 0.8f).endSensitivity)
    }

    @Test fun normalModeNeverCutsUnder700ms() {
        assertEquals(700, TurnTiming.of(false, 0.3f).silenceMs)
    }

    @Test fun instantModeIsUnchanged() {
        assertEquals(TurnTiming.Vad(50, "END_SENSITIVITY_HIGH", 20), TurnTiming.of(true, 0.8f))
    }
}
