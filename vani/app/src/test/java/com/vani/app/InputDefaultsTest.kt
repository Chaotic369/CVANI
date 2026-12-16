package com.vani.app

import com.vani.app.data.InputTemplate
import com.vani.app.data.Step
import com.vani.app.data.StepType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InputDefaultsTest {
    private fun st(v: String) = Step(StepType.SET_TEXT, value = v)

    @Test fun defaultIsUsedWhenNothingIsGiven() {
        assertEquals("Hi Raja", InputTemplate.apply("Hi {name=Raja}", emptyMap()))
        assertEquals("Hi Sam", InputTemplate.apply("Hi {name=Raja}", mapOf("name" to "Sam")))
        assertEquals("Hi Raja", InputTemplate.apply("Hi {name=Raja}", mapOf("name" to " ")))
    }

    @Test fun plainInputsBehaveAsBefore() {
        assertEquals("Hi {name}", InputTemplate.apply("Hi {name}", emptyMap()))
        assertEquals("Hi Sam", InputTemplate.apply("Hi {name}", mapOf("name" to "Sam")))
    }

    @Test fun defaultedInputsAreNotMissing() {
        assertEquals(listOf("msg"), InputTemplate.missing(listOf(st("{name=Raja} {msg}")), emptyMap()))
        assertEquals(listOf("name", "msg"), InputTemplate.variablesIn(listOf(st("{name=Raja} {msg}"))))
    }

    @Test fun spokenWordsFillTheOneEmptyInput() {
        val steps = listOf(st("{contact}"))
        assertEquals(mapOf("contact" to "Raja"), InputTemplate.fillFromSpoken(steps, emptyMap(), "message Raja please", "Message {contact}"))
        assertEquals(mapOf("contact" to "Raja Kumar"), InputTemplate.fillFromSpoken(steps, emptyMap(), "open chat with Raja Kumar", "open chat with {contact}"))
    }

    @Test fun spokenWordsNeverGuessBetweenTwoInputs() {
        assertTrue(InputTemplate.fillFromSpoken(listOf(st("{a} {b}")), emptyMap(), "do it x y", "do it").isEmpty())
    }

    @Test fun givenInputsAndDefaultsAreNotOverwrittenBySpeech() {
        assertEquals(mapOf("contact" to "Z"), InputTemplate.fillFromSpoken(listOf(st("{contact}")), mapOf("contact" to "Z"), "message Raja", "Message {contact}"))
        assertTrue(InputTemplate.fillFromSpoken(listOf(st("{c=Raja}")), emptyMap(), "message Sam", "Message").isEmpty())
    }
}
