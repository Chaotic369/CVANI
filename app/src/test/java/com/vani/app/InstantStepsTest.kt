package com.vani.app

import com.vani.app.assistant.InstantSteps
import com.vani.app.data.Step
import com.vani.app.data.StepType
import com.vani.app.data.Target
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstantStepsTest {
    private val steps = listOf(Step(StepType.LAUNCH, value = "a"), Step(StepType.TAP, Target(text = "Send")), Step(StepType.BACK))

    @Test fun failedStepGoesToTheModelAndTheRestResumes() {
        val m = InstantSteps.handOver("x", steps, 1, emptyMap(), "not found")!!
        assertTrue(m.contains("step 2 of 3"))
        assertTrue(m.contains("from=3"))
        assertFalse(InstantSteps.handOver("x", steps, 2, emptyMap(), "no")!!.contains("from="))
    }

    @Test fun noResumeForBranchesOrUnknownStep() {
        assertNull(InstantSteps.handOver("x", steps, -1, emptyMap(), "no"))
        assertNull(InstantSteps.handOver("x", steps + Step(StepType.END_IF), 1, emptyMap(), "no"))
    }

    @Test fun stopIsAWholeSentence() {
        listOf("stop", " Stop.", "Vani stop", "ruko", "bas karo", "रुको").forEach { assertEquals(it, true, InstantSteps.isStop(it)) }
        listOf("stop the music", "bus stop", "open youtube and stop", "cancel my alarm").forEach { assertEquals(it, false, InstantSteps.isStop(it)) }
    }
}
