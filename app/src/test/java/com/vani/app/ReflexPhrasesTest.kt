package com.vani.app

import com.vani.app.assistant.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** SelfPatch's reflex phrase sets run through the same O(1) table, and never change what an existing phrase means. */
class ReflexPhrasesTest {
    private val t = ReflexPhrases.table({ StreamText.words(it) })

    @Test fun hinglishScrollAndNavAreKnown() {
        assertEquals("scroll", t["neeche scroll karo"]!!.first.tool)
        assertEquals("down", t["neeche scroll karo"]!!.first.args["direction"])
        assertEquals("up", t["upar jao"]!!.first.args["direction"])
        assertEquals("back", t["peeche jao"]!!.first.args["action"])
        assertEquals("home", t["ghar jao"]!!.first.args["action"])
    }

    @Test fun devanagariPhrasesSurviveTokenising() {
        assertEquals("volume", t[StreamText.words("आवाज़ बढ़ाओ").joinToString(" ")]!!.first.args["key"])
        assertEquals("brightness", t[StreamText.words("ब्राइटनेस कम करो").joinToString(" ")]!!.first.args["key"])
    }

    @Test fun aPhraseThatCanGrowIsNotClosed() {
        assertFalse(t["neeche scroll"]!!.second)   // "karo" may follow
        assertTrue(t["neeche scroll karo"]!!.second)
        assertTrue(t["go back"]!!.second)
    }

    @Test fun instantTableKeepsTheMeaningItAlreadyHad() {
        InstantTable.build()
        val before = LocalControls.match("go back")
        assertEquals(before!!.tool, InstantTable.get("go back")!!.first.tool)
        assertEquals("scroll", InstantTable.get("neeche scroll karo")!!.first.tool)
    }
}
