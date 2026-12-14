package com.vani.app.executor

/**
 * Picks the element a spoken label means, from the in-memory screen index, with plain string work only (microseconds).
 * It is deliberately strict: when two different elements fit equally well it says AMBIGUOUS and the caller uses the careful path,
 * and a tap on words that look like paying, sending or deleting is never decided here.
 */
object HotMatch {
    /** One candidate from the screen index. [labels] are its text and content description. */
    class Cand(val labels: List<String>, val clickable: Boolean, val editable: Boolean, val cx: Int, val cy: Int)

    const val NONE = -1
    const val AMBIGUOUS = -2

    private val NON_WORD = Regex("[^\\p{L}\\p{M}\\p{N} ]")
    private val SPACES = Regex("\\s+")
    fun norm(s: String): String = s.lowercase().replace(NON_WORD, " ").replace(SPACES, " ").trim()

    /** Words that make a tap risky: those taps always go through the guarded path (pay screens, money, deleting, sending). */
    private val RISKY = Regex("(?i)\\b(pay|paying|payment|proceed|confirm|submit|send|transfer|buy|order|purchase|delete|remove|uninstall|erase|format|reset|factory|sign out|log out|logout|place order|checkout|subscribe|install)\\b")
    fun risky(label: String): Boolean = RISKY.containsMatchIn(label)

    /** 0 = no match. 100 exact, 85 starts with the words, 70 contains them as whole words, 55 every word is somewhere in it. */
    fun score(label: String, query: String): Int {
        val l = norm(label); val q = norm(query)
        if (l.isEmpty() || q.isEmpty()) return 0
        if (l == q) return 100
        val padL = " $l "; val padQ = " $q "
        if (l.startsWith("$q ")) return 85
        if (padL.contains(padQ)) return 70
        val qw = q.split(' ')
        val lw = l.split(' ').toHashSet()
        if (qw.size >= 2 && qw.all { it in lw }) return 55
        return 0
    }

    /** Index into [cands] of the best element, [NONE] when nothing fits well enough, [AMBIGUOUS] when two different ones tie. */
    fun pick(cands: List<Cand>, query: String): Int {
        var best = NONE; var bestScore = 0; var tieAt = -1
        for ((i, c) in cands.withIndex()) {
            var s = 0
            for (l in c.labels) s = maxOf(s, score(l, query))
            if (s < 55) continue
            if (c.clickable) s += 5
            if (c.editable) s -= 3   // a field that merely shows the word is rarely what "tap X" means
            if (s > bestScore) { bestScore = s; best = i; tieAt = -1 }
            else if (s == bestScore && best >= 0) {
                val b = cands[best]
                // the same thing seen twice (a label and the button around it) sits at about the same spot
                if (Math.abs(b.cx - c.cx) > 60 || Math.abs(b.cy - c.cy) > 60) tieAt = i
            }
        }
        return if (best >= 0 && tieAt >= 0) AMBIGUOUS else best
    }
}
