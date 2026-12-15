package com.vani.app

import com.vani.app.assistant.VaniGate
import org.junit.Assert.*
import org.junit.Test

class VaniGateTest {
    @Test fun wakeWordsVaniWaniMani() {
        assertEquals("open youtube", VaniGate.strip("Vani open youtube"))
        assertEquals("call mom", VaniGate.strip("wani, call mom"))
        assertEquals("what time is it", VaniGate.strip("hey mani what time is it"))
        assertEquals("", VaniGate.strip("Mani"))
        assertEquals("खोलो", VaniGate.strip("मनी खोलो"))
    }
    @Test fun ordinaryWordsDoNotWake() {
        assertNull(VaniGate.strip("manipulate this file"))
        assertNull(VaniGate.strip("many people said so"))
        assertNull(VaniGate.strip("vanilla ice cream"))
        assertNull(VaniGate.strip("what is vani"))
    }
    @Test fun windowIs40Seconds() = assertEquals(40_000L, VaniGate.WINDOW_MS)
}

class SearchGateTest {
    @Test fun onlyWhenSearchIsSaid() {
        assertFalse(com.vani.app.assistant.SearchGate.allowed("cat"))
        assertFalse(com.vani.app.assistant.SearchGate.allowed("what is the weather"))
        assertTrue(com.vani.app.assistant.SearchGate.allowed("search cat"))
        assertTrue(com.vani.app.assistant.SearchGate.allowed("google cats"))
        assertTrue(com.vani.app.assistant.SearchGate.allowed("cat ko search karo"))
        assertTrue(com.vani.app.assistant.SearchGate.allowed("look up cats"))
        assertTrue(com.vani.app.assistant.SearchGate.allowed(""))
    }
    @Test fun searchMeansDifferentThingsPerScreen() {
        val R = com.vani.app.assistant.SearchRoute
        assertTrue(R.isHomeOrLock("com.motorola.launcher3"))
        assertTrue(R.isHomeOrLock("com.android.systemui"))
        assertTrue(R.isHomeOrLock(null))
        assertFalse(R.isHomeOrLock("com.google.android.gm"))
        assertEquals("https://search.brave.com/search?q=cat", R.resolve("cat", null, "com.brave.browser", false)?.url)
        assertEquals("https://open.spotify.com/search/lofi", R.resolve("lofi", null, "com.android.chrome", true, "spotify")?.url)
        assertEquals("https://www.youtube.com/results?search_query=lofi", R.resolve("lofi", "youtube", null, true, "spotify")?.url)
        assertNull(R.resolve("cat", null, "com.motorola.launcher3", false))   // home screen: the caller does a browser search
    }
}
