package com.vani.app

import com.vani.app.assistant.AppRow
import com.vani.app.assistant.BookLabel
import com.vani.app.assistant.Conflicts
import com.vani.app.assistant.DeviceContact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConflictsTest {
    private val people = listOf(
        DeviceContact("Raj Kumar", "+919876543210"),
        DeviceContact("Raj Sharma", "+919123456780"),
        DeviceContact("Mom", "9811111111"),
        DeviceContact("Amit", "9822222222"),
        DeviceContact("Amit", "9833333333"),
    )

    @Test fun firstNameSharedByTwoPeopleAsksWhich() {
        val m = Conflicts.contactDoubt("raj", people, emptyList())
        assertNotNull(m)
        assertTrue(m!!.startsWith("AMBIGUOUS"))
        assertTrue(m.contains("Raj Kumar") && m.contains("Raj Sharma"))
        assertTrue(m.contains("name_contacts"))          // the model is told to ask what to call each, and to save it
        assertTrue(m.contains("3210") && m.contains("6780"))
    }

    @Test fun identicalNamesWithDifferentNumbersAskWhich() {
        assertEquals(2, Conflicts.contactCandidates("Amit", people).size)
        assertNotNull(Conflicts.contactDoubt("amit", people, emptyList()))
    }

    @Test fun oneClearPersonAsksNothing() {
        assertNull(Conflicts.contactDoubt("mom", people, emptyList()))
        assertNull(Conflicts.contactDoubt("raj kumar", people, emptyList()))
    }

    @Test fun samePersonTwiceIsNotAConflict() {
        val dup = listOf(DeviceContact("Neha", "+91 98765 43210"), DeviceContact("Neha Singh", "9876543210"))
        assertNull(Conflicts.contactDoubt("neha", dup, emptyList()))
    }

    @Test fun anExactFullNameBeatsALongerName() {
        val l = listOf(DeviceContact("Raj", "9000000001"), DeviceContact("Raj Kumar", "9000000002"))
        assertNull(Conflicts.contactDoubt("raj", l, emptyList()))
    }

    @Test fun aNameTheUserGaveSettlesIt() {
        val labels = listOf(BookLabel("Raj office", "Raj Kumar", "+919876543210"))
        assertNull(Conflicts.contactDoubt("Raj Office", people, labels))
    }

    @Test fun theBareNameStillAsksAndMentionsTheNamesAlreadyGiven() {
        val labels = listOf(BookLabel("Raj office", "Raj Kumar", "+919876543210"))
        val m = Conflicts.contactDoubt("raj", people, labels)!!
        assertTrue(m.contains("Raj office"))
    }

    @Test fun aNumberIsNeverAConflict() {
        assertNull(Conflicts.contactDoubt("9822222222", people, emptyList()))
    }

    @Test fun labelsParse() {
        val l = Conflicts.parseLabels("Raj office=9876543210; Raj home = 9123456780\nbad row|=5|x=")
        assertEquals(listOf("Raj office" to "9876543210", "Raj home" to "9123456780"), l)
    }

    @Test fun labelTargetIsFoundByNumberOrUniqueName() {
        assertEquals("Raj Kumar", Conflicts.resolveTarget("98765 43210", people)?.name)
        assertEquals("Mom", Conflicts.resolveTarget("mom", people)?.name)
        assertNull(Conflicts.resolveTarget("raj", people))                       // ambiguous: not guessed
        assertEquals("9555555555", Conflicts.resolveTarget("9555555555", people)?.number)   // a number that is not saved is still a number
    }

    @Test fun twoAppsWithOneNameAskWhichAndKeepPackagesForLater() {
        val apps = listOf(AppRow("YouTube", "com.google.android.youtube", "built in"), AppRow("YouTube", "app.revanced.youtube", "installed later"), AppRow("Maps", "com.maps"))
        val m = Conflicts.appDoubt("youtube", apps)!!
        assertTrue(m.startsWith("AMBIGUOUS"))
        assertTrue(m.contains("built in") && m.contains("installed later"))
        assertTrue(m.contains("only if the user asks"))                         // package names are not to be read out unprompted
        assertTrue(m.contains("com.google.android.youtube") && m.contains("app.revanced.youtube"))
        assertTrue(m.contains("save_app_name"))
        assertNull(Conflicts.appDoubt("maps", apps))
    }

    @Test fun theSameAppListedTwiceIsOneApp() {
        assertFalse(Conflicts.sameLabelApps("maps", listOf(AppRow("Maps", "a"), AppRow("Maps", "a"))).size > 1)
    }
}
