package com.vani.app

import com.vani.app.assistant.RuleGuard
import org.junit.Assert.*
import org.junit.Test

class RuleTeachingTests {
    /** Screen text is matched without regard to case, so only the words matter. */
    private fun same(expected: String, actual: String?) = assertEquals(expected.lowercase(), actual?.lowercase())

    @Test fun screenRulesUnderstandManyNaturalSentences() {
        same("ON Rate this app => TAP Not now", RuleGuard.compile("When the rate this app popup appears, tap Not now"))
        same("ON Rate this app => TAP Not now", RuleGuard.compile("If \"Rate this app\" shows up, press the \"Not now\" button."))
        same("ON Update available => BACK", RuleGuard.compile("whenever update available pops up, dismiss it"))
        same("ON Subscribe => TAP Skip", RuleGuard.compile("if subscribe appears then skip it"))
        same("ON Allow notifications => TAP Not now", RuleGuard.compile("Always tap Not now when allow notifications appears"))
        same("ON Rate this app => TAP Later", RuleGuard.compile("jab rate this app dikhai de to Later dabao"))
        same("ON Rate this app => TAP Later", RuleGuard.compile("jab rate this app khule to Later tap kar do"))
    }

    @Test fun sentencesThatAreNotScreenRulesStayText() {
        assertNull(RuleGuard.compile("I like short answers"))
        assertNull(RuleGuard.compile("when it appears tap Ok"))     // "it" is too short to recognise a screen
    }

    @Test fun existingFormsStillWork() {
        same("ON Update => BACK", RuleGuard.compile("if the update popup comes up, go back"))
        same("ON ads => TAP Close", RuleGuard.compile("when ads show up on screen, click on Close"))
    }

    @Test fun theVerdictSaysHonestlyWhatThePhoneEnforces() {
        assertTrue(RuleGuard.verdict("ON Rate => TAP Later").enforced)
        assertTrue(RuleGuard.verdict("WHEN good morning => []").enforced)
        assertTrue(RuleGuard.verdict("NEVER uninstall").enforced)
        assertTrue(RuleGuard.verdict("When the rate this app popup appears, tap Not now").enforced)
        assertTrue(RuleGuard.verdict("Do not speak after opening apps").enforced)
        assertTrue(RuleGuard.verdict("CHECK ZOOM AFTER tap Search").enforced)
        assertTrue(RuleGuard.verdict("Always open YouTube in com.brave.browser").enforced)
        val soft = RuleGuard.verdict("I prefer short answers")
        assertFalse(soft.enforced); assertTrue(soft.how, soft.how.contains("cannot enforce"))
        assertFalse("a NEVER on a basic control is not enforced", RuleGuard.verdict("NEVER stop").enforced)
    }

    @Test fun oppositeRulesReplaceEachOther() {
        assertTrue(RuleGuard.contradicts("Never open YouTube in Chrome", "Always open YouTube in Chrome"))
        assertTrue(RuleGuard.contradicts("Always ask before sending messages", "Don't ask before sending messages"))
        assertFalse("same direction", RuleGuard.contradicts("Never open YouTube in Chrome", "Never open YouTube in Chrome please"))
        assertFalse("different subject", RuleGuard.contradicts("Never open YouTube in Chrome", "Always open Gmail in Chrome"))
        assertFalse("different app, not an opposite", RuleGuard.contradicts("Never open YouTube in Chrome", "Open YouTube in Brave"))
    }
}
