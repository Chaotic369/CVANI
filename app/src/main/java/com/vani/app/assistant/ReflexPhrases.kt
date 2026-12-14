package com.vani.app.assistant

/**
 * SelfPatch's hot reflex phrase sets (HotDomReflex.kt: SCROLL_*_EXACT, BACK_*, HOME_*, RECENTS, SCREENSHOT, LOCK, VOL_*, BRIGHT_*,
 * MEDIA_*, CLIP_*, shade / panel sets), copied word for word, English + Hinglish + Hindi, and wired to Vani's own tools.
 *
 * Each phrase becomes one entry of the compiled [InstantTable]. The entries are ADDITIVE: a phrase the regex path already knows keeps
 * the meaning it has today, so nothing that works now changes; the phrases it did not know ("neeche scroll karo", "peeche jao",
 * "awaz badhao", "ब्राइटनेस बढ़ाओ" ...) now run in the same O(1) lookup, with no regex and no model.
 *
 * Pure Kotlin (no Android), so it is unit-tested on a JVM.
 */
object ReflexPhrases {
    private fun glob(action: String) = LocalIntent.Control("global_action", mapOf("action" to action), "")
    private fun sys(key: String, value: String) = LocalIntent.Control("system_action", mapOf("key" to key, "value" to value), "")
    private fun scroll(dir: String) = LocalIntent.Control("scroll", mapOf("direction" to dir), "")
    private fun clip(action: String) = LocalIntent.Control("clipboard", mapOf("action" to action), "")

    private val SCROLL_DOWN = setOf(
        "scroll down", "swipe up", "page down", "move down",
        "neeche scroll", "neeche scroll karo", "niche scroll", "niche scroll karo",
        "scroll neeche", "scroll niche", "upar swipe", "upar swipe karo",
        "neeche karo", "niche karo", "neeche jao", "niche jao",
        "नीचे स्क्रॉल करो", "नीचे स्क्रॉल", "नीचे करो", "ऊपर स्वाइप करो",
    )
    private val SCROLL_UP = setOf(
        "scroll up", "swipe down", "page up", "move up",
        "upar scroll", "upar scroll karo", "scroll upar",
        "neeche swipe", "neeche swipe karo", "niche swipe",
        "upar karo", "upar jao",
        "ऊपर स्क्रॉल करो", "ऊपर स्क्रॉल", "ऊपर करो", "नीचे स्वाइप करो",
    )
    private val SCROLL_LEFT = setOf("scroll left", "swipe left", "left swipe", "slide left", "left scroll", "baaye swipe", "left karo", "बाएं स्वाइप", "बाएं स्वाइप करो")
    private val SCROLL_RIGHT = setOf("scroll right", "swipe right", "right swipe", "slide right", "right scroll", "daaye swipe", "right karo", "दाएं स्वाइप", "दाएं स्वाइप करो")

    private val BACK = setOf(
        "go back", "back karo", "back kardo", "back jao", "go previous", "peeche jao", "piche jao", "wapas jao", "vapas jao",
        "बैक करो", "पीछे जाओ", "वापस जाओ", "back", "peeche", "piche", "wapas", "बैक", "वापस", "पीछे",
    )
    private val HOME = setOf("go home", "go to home", "home screen", "home jao", "ghar jao", "होम जाओ", "होम स्क्रीन", "home", "होम")
    private val RECENTS = setOf("recent apps", "open recents", "show recents", "switch apps", "recent kholo", "recents", "रीसेंट ऐप्स", "रीसेंट")
    private val SCREENSHOT = setOf("take screenshot", "take a screenshot", "capture screen", "screenshot lo", "screenshot lelo", "स्क्रीनशॉट लो", "screenshot", "स्क्रीनशॉट")
    private val LOCK = setOf("lock screen", "lock phone", "screen lock", "phone lock karo", "screen lock karo", "स्क्रीन लॉक", "फोन लॉक करो")
    private val POWER_MENU = setOf("power menu", "power dialog", "shutdown menu", "restart menu")
    private val DISMISS_SHADE = setOf("close notifications", "hide notifications", "close shade", "dismiss notifications")
    private val QUICK_SETTINGS = setOf("quick settings", "open quick settings", "control center")
    private val NOTIFICATIONS = setOf("open notifications", "notification shade", "pull down notifications")

    private val VOL_UP = setOf(
        "volume up", "increase volume", "raise volume", "louder", "sound up", "volume badhao", "awaz badhao", "aawaz badhao",
        "volume jyada karo", "awaz tez karo", "आवाज़ बढ़ाओ", "आवाज बढ़ाओ", "वॉल्यूम बढ़ाओ",
    )
    private val VOL_DOWN = setOf(
        "volume down", "decrease volume", "lower volume", "quieter", "sound down", "volume kam", "volume kam karo", "awaz kam",
        "awaz kam karo", "aawaz kam karo", "awaz dheere karo", "आवाज़ कम करो", "आवाज कम करो", "वॉल्यूम कम करो",
    )
    private val VOL_MAX = setOf("volume full", "full volume", "volume max", "max volume", "maximum volume", "awaz full", "awaz full karo", "volume hundred", "आवाज़ फुल करो", "वॉल्यूम फुल")
    private val VOL_HALF = setOf("volume half", "half volume", "volume medium", "medium volume", "volume 50")
    private val VOL_LOW = setOf("volume low", "low volume", "volume min", "min volume", "minimum volume")
    private val MUTE = setOf("mute volume", "mute audio", "mute sound", "awaz band", "awaz band karo", "aawaz band karo", "आवाज़ बंद करो", "आवाज बंद करो", "mute")
    private val UNMUTE = setOf("unmute volume", "unmute audio", "unmute sound", "awaz chalu", "awaz chalu karo", "aawaz chalu karo", "आवाज़ चालू करो", "unmute")

    private val BRIGHT_UP = setOf("brightness up", "increase brightness", "brighter", "more brightness", "brightness badhao", "roshni badhao", "light badhao", "ब्राइटनेस बढ़ाओ", "रोशनी बढ़ाओ")
    private val BRIGHT_DOWN = setOf("brightness down", "decrease brightness", "dim screen", "dimmer", "less brightness", "brightness kam", "brightness kam karo", "roshni kam", "roshni kam karo", "ब्राइटनेस कम करो", "रोशनी कम करो")
    private val BRIGHT_MAX = setOf("brightness full", "full brightness", "brightness max", "max brightness", "maximum brightness", "brightness hundred", "ब्राइटनेस फुल")
    private val BRIGHT_HALF = setOf("brightness half", "half brightness", "brightness medium", "medium brightness", "brightness 50")
    private val BRIGHT_LOW = setOf("brightness low", "low brightness", "brightness min", "min brightness", "minimum brightness", "brightness minimum", "ब्राइटनेस कम")

    private val MEDIA_PLAY = setOf("play music", "play song", "resume music", "resume song", "music play", "song play", "gaana chalao", "gana chalao", "music chalao", "music chalu", "गाना चलाओ", "म्यूजिक चलाओ")
    private val MEDIA_PAUSE = setOf("pause music", "pause song", "stop music", "stop song", "music pause", "song pause", "music stop", "gaana roko", "gana roko", "gaana band", "gana band", "music band", "गाना रोको", "गाना बंद करो")
    private val MEDIA_NEXT = setOf("next song", "next track", "next music", "skip song", "skip track", "next video", "agla gana", "agla gaana", "next gana", "अगला गाना")
    private val MEDIA_PREV = setOf("previous song", "previous track", "previous music", "last song", "prev song", "previous video", "pichla gana", "pichla gaana", "पिछला गाना")

    private val PASTE = setOf("paste it", "paste text", "paste karo", "paste kardo", "पेस्ट करो", "paste", "पेस्ट")
    private val COPY = setOf("copy it", "copy text", "copy all", "copy karo", "copy kardo", "कॉपी करो", "copy", "कॉपी")
    private val CUT = setOf("cut text", "cut it", "cut all", "cut karo")
    private val ENTER = setOf("press enter", "hit enter", "enter dabao", "press search", "press go", "एंटर दबाओ")

    /** Every reflex phrase with the control it runs. Later groups never replace an earlier phrase. */
    val ENTRIES: List<Pair<String, LocalIntent.Control>> by lazy {
        buildList {
            fun put(set: Set<String>, c: LocalIntent.Control) { for (p in set) add(p to c) }
            put(SCROLL_DOWN, scroll("down")); put(SCROLL_UP, scroll("up")); put(SCROLL_LEFT, scroll("left")); put(SCROLL_RIGHT, scroll("right"))
            put(BACK, glob("back")); put(HOME, glob("home")); put(RECENTS, glob("recents")); put(SCREENSHOT, glob("screenshot")); put(LOCK, glob("lock_screen"))
            put(POWER_MENU, glob("power_dialog")); put(DISMISS_SHADE, glob("dismiss_shade")); put(QUICK_SETTINGS, glob("quick_settings")); put(NOTIFICATIONS, glob("notifications"))
            put(VOL_UP, sys("volume", "music:up")); put(VOL_DOWN, sys("volume", "music:down")); put(VOL_MAX, sys("volume", "music:max"))
            put(VOL_HALF, sys("volume", "music:50%")); put(VOL_LOW, sys("volume", "music:min"))
            put(MUTE, sys("mute", "on")); put(UNMUTE, sys("mute", "off"))
            put(BRIGHT_UP, sys("brightness", "up")); put(BRIGHT_DOWN, sys("brightness", "down")); put(BRIGHT_MAX, sys("brightness", "max"))
            put(BRIGHT_HALF, sys("brightness", "50")); put(BRIGHT_LOW, sys("brightness", "min"))
            put(MEDIA_PLAY, sys("media", "play")); put(MEDIA_PAUSE, sys("media", "pause")); put(MEDIA_NEXT, sys("media", "next")); put(MEDIA_PREV, sys("media", "previous"))
            put(PASTE, clip("paste")); put(COPY, clip("copy")); put(CUT, clip("cut"))
            put(ENTER, LocalIntent.Control("press_key", mapOf("key" to "ENTER"), ""))
        }
    }

    /**
     * Phrase (words joined by single spaces) -> (control, closed). [closed] = no longer reflex phrase starts with these words, so the control
     * can run the moment it is heard ("neeche scroll" waits for a possible "karo", "go back" does not).
     */
    fun table(words: (String) -> List<String>, skip: (String) -> Boolean = { false }): Map<String, Pair<LocalIntent.Control, Boolean>> {
        val keys = ENTRIES.map { words(it.first).joinToString(" ") }.filter { it.isNotEmpty() }
        val out = LinkedHashMap<String, Pair<LocalIntent.Control, Boolean>>()
        for ((phrase, ctl) in ENTRIES) {
            val k = words(phrase).joinToString(" ")
            if (k.isEmpty() || out.containsKey(k) || skip(k)) continue
            val closed = keys.none { it.length > k.length && it.startsWith("$k ") }
            out[k] = ctl to closed
        }
        return out
    }
}
