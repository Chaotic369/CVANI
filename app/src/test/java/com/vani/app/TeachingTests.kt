package com.vani.app

import com.vani.app.assistant.PhraseLearn
import com.vani.app.assistant.SkillLint
import com.vani.app.assistant.SkillTidy
import com.vani.app.data.Step
import com.vani.app.data.StepType
import com.vani.app.data.Target
import org.junit.Assert.*
import org.junit.Test

class TeachingTests {
    private fun tap(text: String?, expect: String? = null, id: String? = null, relX: Float? = null) =
        Step(StepType.TAP, Target(viewId = id, text = text, relX = relX, relY = relX), expect = expect)

    @Test fun aWellTaughtSkillHasNoComplaints() {
        val r = SkillLint.check(listOf(Step(StepType.LAUNCH, value = "com.x"), tap("Search", expect = "Results"), tap("Filters", expect = "Apply")))
        assertTrue(r.text(), r.clean); assertEquals(100, r.score); assertEquals("", r.text())
    }

    @Test fun aTapByPositionOnlyIsAFix() {
        val r = SkillLint.check(listOf(tap(null, relX = 0.4f)))
        assertTrue(r.fragile); assertTrue(r.text(), r.text().contains("fixed screen position")); assertTrue(r.score <= 75)
    }

    @Test fun mostlyBlindStepsAreAFix() {
        val r = SkillLint.check(listOf(tap("A"), tap("B"), tap("C", expect = "Done"), tap("D")))
        assertEquals(4, r.navSteps); assertEquals(3, r.blindSteps); assertTrue(r.fragile)
        assertTrue(r.text(), r.text().contains("3 of 4 steps have no check"))
    }

    @Test fun aSwitchTapCountsAsCheckedBecauseItKnowsItsEndState() {
        val r = SkillLint.check(listOf(Step(StepType.TAP, Target(text = "Wi-Fi"), toggleOn = true), Step(StepType.TAP, Target(text = "Bluetooth"), toggleOn = false), Step(StepType.TAP, Target(text = "Save"), expect = "Saved")))
        assertEquals(0, r.blindSteps); assertTrue(r.clean)
    }

    @Test fun theSameTapTwiceInARowIsAFixUnlessItIsASwitch() {
        assertTrue(SkillLint.check(listOf(tap("Like", expect = "x"), tap("Like", expect = "x"))).fragile)
        val sw = Step(StepType.TAP, Target(text = "Wi-Fi"), toggleOn = true)
        assertFalse(SkillLint.check(listOf(sw, sw)).fragile)
    }

    @Test fun labelsWithNumbersAndFixedTypedTextAreOnlyNotes() {
        val r = SkillLint.check(listOf(tap("3 new messages", expect = "Inbox"), Step(StepType.SET_TEXT, Target(text = "Search"), value = "biryani", expect = "x")))
        assertFalse(r.fragile); assertEquals(2, r.issues.size); assertEquals(90, r.score)
    }

    @Test fun inputsInBracesAreNotFixedText() {
        val r = SkillLint.check(listOf(Step(StepType.SET_TEXT, Target(text = "Search"), value = "{query}", expect = "x")))
        assertTrue(r.clean)
    }

    @Test fun scrollsThatCancelAreDropped() {
        val down = Step(StepType.SCROLL, value = "down", amount = 0.5f); val up = Step(StepType.SCROLL, value = "up", amount = 0.5f)
        assertEquals(listOf(tap("A")), SkillTidy.tidy(listOf(down, up, tap("A"))))
        assertEquals(3, SkillTidy.tidy(listOf(down, up.copy(amount = 0.8f), tap("A"))).size)   // different distance: not the same
        val until = Step(StepType.SCROLL, Target(text = "Settings"), value = "down", mode = "until")
        assertEquals(2, SkillTidy.tidy(listOf(until, up)).size)                                  // a search scroll is never cancelled
    }

    @Test fun repeatedWaitUntilIsKeptOnce() {
        val w = Step(StepType.WAIT_UNTIL, Target(text = "Ready"))
        assertEquals(listOf(w, tap("A")), SkillTidy.tidy(listOf(w, w, tap("A"))))
    }

    @Test fun aNewPhraseIsLearnedOnlyWhenItIsAboutTheSkillNotTheValue() {
        val phrases = listOf("order my usual pizza")
        assertEquals("get me pizza", PhraseLearn.candidate("get me pizza.", "order pizza", phrases, emptyMap()))
        assertNull("same words", PhraseLearn.candidate("Order my usual pizza!", "order pizza", phrases, emptyMap()))
        assertNull("the name itself", PhraseLearn.candidate("order pizza", "Order Pizza", phrases, emptyMap()))
        assertNull("one word", PhraseLearn.candidate("pizza", "order pizza", phrases, emptyMap()))
        assertNull("filler only", PhraseLearn.candidate("do it again", "order pizza", phrases, emptyMap()))
        assertNull("contains a value of this run", PhraseLearn.candidate("play songs by arijit", "play music", emptyList(), mapOf("artist" to "Arijit")))
        assertNull("has a number", PhraseLearn.candidate("set timer 5 minutes", "timer", emptyList(), emptyMap()))
        assertNull("too long", PhraseLearn.candidate("please could you maybe order the usual pizza from the place near home", "order pizza", phrases, emptyMap()))
    }

    @Test fun aSentenceWithSeveralJobsIsNeverLearnedAsOnePhrase() {
        assertNull(PhraseLearn.candidate("order pizza and set alarm", "order pizza", emptyList(), emptyMap()))
        assertNull(PhraseLearn.candidate("pizza mangao phir alarm lagao", "order pizza", emptyList(), emptyMap()))
    }

    @Test fun aSkillStopsLearningPhrasesAtTheLimit() {
        val many = (1..PhraseLearn.MAX_PHRASES).map { "phrase number $it x" }
        assertNull(PhraseLearn.candidate("something new here", "x", many, emptyMap()))
    }
}
