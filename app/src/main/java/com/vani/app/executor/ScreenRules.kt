package com.vani.app.executor

/**
 * Rules the phone follows by itself when something unexpected is on screen, written as:
 *   ON <text seen on screen> => TAP <label>      (also: BACK, HOME, WAIT <ms>, SWIPE up|down|left|right, SCROLL up|down)
 * Example: ON Rate this app => TAP Not now
 * Checked by [StepExecutor] the moment a step cannot find what it needs (a pop-up is in the way), then the step is tried again.
 * The newest matching rule wins. A rule never fires more than [MAX_FIRES] times in [WINDOW_MS] so a bad rule cannot loop forever.
 */
object ScreenRules {
    const val MAX_FIRES = 3
    const val WINDOW_MS = 15_000L

    /** Where the rules come from (set once by VaniApp). */
    @Volatile var provider: () -> List<String> = { emptyList() }

    data class Rule(val raw: String, val whenText: String, val verb: String, val arg: String)

    private val VERBS = setOf("TAP", "BACK", "HOME", "WAIT", "SWIPE", "SCROLL")

    fun parse(raw: String): Rule? {
        val r = raw.trim()
        if (!r.startsWith("ON ", ignoreCase = false) || " => " !in r) return null
        val cond = r.substring(3, r.indexOf(" => ")).trim()
        val act = r.substringAfter(" => ").trim()
        if (cond.isEmpty() || act.isEmpty()) return null
        val verb = act.substringBefore(' ').uppercase()
        if (verb !in VERBS) return null
        val arg = act.substringAfter(' ', "").trim().trim('"', '\'')
        if (verb == "TAP" && arg.isEmpty()) return null
        return Rule(r, cond.trim('"', '\''), verb, arg)
    }

    /** The newest rule whose text is on screen. [visible] = every text / description currently shown. */
    fun match(rules: List<String>, visible: Collection<String>): Rule? {
        if (visible.isEmpty()) return null
        for (raw in rules.asReversed()) {
            val rule = parse(raw) ?: continue
            if (visible.any { it.contains(rule.whenText, ignoreCase = true) }) return rule
        }
        return null
    }

    private val fired = ArrayDeque<Pair<String, Long>>()

    /** True when [rule] may fire now (not already fired [MAX_FIRES] times in the last [WINDOW_MS]). Records the fire when it says yes. */
    @Synchronized fun allow(rule: Rule, now: Long): Boolean {
        while (fired.isNotEmpty() && now - fired.first().second > WINDOW_MS) fired.removeFirst()
        if (fired.count { it.first == rule.raw } >= MAX_FIRES) return false
        fired.addLast(rule.raw to now)
        return true
    }

    @Synchronized fun reset() = fired.clear()

    /** Looks at the screen and, if a rule matches, does what it says. True = something was done, so the step should be tried again. */
    suspend fun handle(driver: ScreenDriver, now: () -> Long = { System.currentTimeMillis() }): Boolean {
        val rules = runCatching { provider() }.getOrDefault(emptyList())
        if (rules.none { it.startsWith("ON ") }) return false
        val root = driver.root() ?: return false
        val texts = ArrayList<String>()
        root.walk().forEach { n -> if (n.visible) { n.text?.takeIf { it.isNotBlank() }?.let(texts::add); n.contentDesc?.takeIf { it.isNotBlank() }?.let(texts::add) } }
        val rule = match(rules, texts) ?: return false
        if (!allow(rule, now())) return false
        val done = when (rule.verb) {
            "BACK" -> driver.back()
            "HOME" -> driver.global("home")
            "WAIT" -> { driver.pause((rule.arg.toLongOrNull() ?: 1000L).coerceIn(100L, 10_000L)); true }
            "SWIPE" -> driver.swipe(rule.arg.lowercase().ifEmpty { "up" })
            "SCROLL" -> root.walk().firstOrNull { it.scrollable && it.visible }?.scrollDir(rule.arg.lowercase().ifEmpty { "down" }) ?: driver.swipe(rule.arg.lowercase().ifEmpty { "up" })
            else -> {
                val hit = root.walk().firstOrNull { n -> n.visible && n.bounds.area > 0 && (n.text?.equals(rule.arg, true) == true || n.contentDesc?.equals(rule.arg, true) == true) }
                    ?: root.walk().firstOrNull { n -> n.visible && n.bounds.area > 0 && (n.text?.contains(rule.arg, true) == true || n.contentDesc?.contains(rule.arg, true) == true) }
                hit != null && (hit.click() || driver.tapAt(hit.bounds.cx, hit.bounds.cy))
            }
        }
        if (done) driver.settle(300)
        return done
    }
}
