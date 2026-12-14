package com.vani.app.assistant

/**
 * Compiled O(1) phrase table (TwoStepVoiceMatcher idea). "wifi on", "wifi chalu", "torch band", "scroll down", "go back" ... are looked up
 * in a HashMap before any regex runs. The table is BUILT from [LocalControls.match], so every entry means exactly what the regex path
 * means: it only makes the common phrases faster, it never changes what they do.
 */
object InstantTable {
    private val NAMES = listOf(
        "wifi", "wi fi", "bluetooth", "bt", "airplane mode", "flight mode", "airplane", "nfc", "location", "gps", "dnd", "do not disturb",
        "flashlight", "flash light", "torch", "flash", "hotspot", "hot spot", "battery saver", "power saving", "dark mode", "dark theme",
    )
    private val ON = listOf("%s on", "%s chalu", "%s chalu karo", "turn on %s", "switch on %s", "enable %s", "%s enable", "turn %s on", "switch %s on")
    private val OFF = listOf("%s off", "%s band", "%s band karo", "turn off %s", "switch off %s", "disable %s", "%s disable", "turn %s off", "switch %s off")
    private val FIXED = listOf(
        "home", "go home", "go to home", "back", "go back", "recents", "recent apps", "scroll up", "scroll down", "scroll left", "scroll right",
        "swipe up", "swipe down", "volume up", "volume down", "volume badhao", "volume kam karo", "mute", "unmute", "brightness up", "brightness down",
        "screenshot", "take screenshot", "lock screen", "notifications", "quick settings", "refresh", "select all", "copy", "paste", "cut",
    )

    @Volatile private var table: Map<String, Pair<LocalIntent.Control, Boolean>> = emptyMap()

    /** Builds the table (a few ms). Called when an Instant session starts, off the main thread. */
    fun build() {
        val m = HashMap<String, Pair<LocalIntent.Control, Boolean>>(512)
        fun add(phrase: String) {
            val key = StreamText.words(phrase).joinToString(" ")
            if (key.isEmpty() || m.containsKey(key)) return
            val c = runCatching { LocalControls.match(key) }.getOrNull() ?: return
            val accepted = StreamControls.accept(key, c) ?: return
            m[key] = accepted
        }
        for (n in NAMES) { for (t in ON) add(t.format(n)); for (t in OFF) add(t.format(n)) }
        for (p in FIXED) add(p)
        // SelfPatch's reflex phrase sets (Hinglish / Hindi nav, scroll, volume, brightness, media, clipboard): additive, never replace the above.
        for ((k, v) in ReflexPhrases.table({ StreamText.words(it) })) if (!m.containsKey(k)) m[k] = v
        table = m
    }

    /** The control for exactly these words, or null (the regex path then decides). [seg] is words joined by single spaces. */
    fun get(seg: String): Pair<LocalIntent.Control, Boolean>? = table[seg]
    fun size(): Int = table.size
}
