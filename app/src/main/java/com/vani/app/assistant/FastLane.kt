package com.vani.app.assistant

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.vani.app.VaniApp
import com.vani.app.executor.HotMatch
import com.vani.app.executor.HotPath
import com.vani.app.executor.LiveDom
import com.vani.app.executor.OpcodeIr
import com.vani.app.executor.SystemControl
import com.vani.app.executor.VaniAccessibilityService
import com.vani.app.executor.VisionState
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Instant mode's fastest pipeline. Three layers, all in memory, none of them waits after an action:
 *
 *  1. HOT REFLEXES (HotDomReflex idea): scroll, back / home / recents, tap-by-label, phone controls and typing run straight from
 *     the screen index ([LiveDom]) with direct accessibility actions. No tool lock, no screen read, no settle, no verification pass.
 *  2. ONE-CALL BATCH (OpcodeIrEngine idea): [plan] asks Gemini ONCE for a whole task as an opcode line and [runBatch] runs it.
 *  3. Anything the reflexes will not decide (risky words, password / secure screens, an ambiguous label, a rule that blocks it) returns
 *     null and goes to the normal guarded path exactly as before.
 *
 * Safety rules kept: the user's own "never do X" rules are checked first, nothing here taps words that look like paying, sending or
 * deleting, password fields are never read or typed into, and secure screens always use the careful path.
 */
object FastLane {
    private val GLOBALS = setOf("home", "back", "recents", "notifications", "quick_settings", "dismiss_shade", "lock_screen", "screenshot", "power_dialog", "split_screen", "all_apps")
    private val SCROLL_EXTRAS = setOf("mode", "untilText", "index", "query", "amount")
    /** Planner model: the same fast model used for transcription. */
    private const val PLAN_MODEL = "gemini-3.5-flash-lite"

    /**
     * Runs a phone control the hot way. null = this is not a hot reflex (or it is not safe to decide here): use the normal path.
     * true / false = it ran (or definitely failed); a false lets the caller hand the sentence to Gemini.
     */
    suspend fun control(app: VaniApp, tool: String, args: Map<String, String>): Boolean? {
        val svc = VaniAccessibilityService.instance ?: return null
        val call = "$tool " + buildJsonObject { args.forEach { (k, v) -> put(k, v) } }
        if (RuleGuard.blocked(app.settings.userRulesCache, call) != null) return null   // the normal path says why
        val ok: Boolean? = when (tool) {
            "global_action" -> global(svc, args["action"].orEmpty())
            "press_key" -> when (args["key"]?.uppercase()) { "BACK" -> global(svc, "back"); "HOME" -> global(svc, "home"); "RECENTS" -> global(svc, "recents"); "ENTER", "SEARCH" -> svc.driver().submit(); else -> null }
            "scroll" -> if (args.keys.any { it in SCROLL_EXTRAS }) null else scroll(svc, args["direction"].orEmpty())
            "tap_element" -> if (args["doubleTap"] == "true") null else tap(svc, args["query"].orEmpty())
            "system_action" -> system(svc, args)
            else -> null
        }
        if (ok == true) { HotPath.noteHit(); runCatching { Understand.observe(tool, args) } }
        return ok
    }

    private suspend fun global(svc: VaniAccessibilityService, action: String): Boolean? {
        val a = action.trim().lowercase().replace(' ', '_')
        if (a !in GLOBALS) return null
        return svc.driver().global(a)
    }

    private suspend fun scroll(svc: VaniAccessibilityService, dirRaw: String): Boolean? {
        val dir = dirRaw.trim().lowercase().ifBlank { "down" }
        if (dir !in setOf("up", "down", "left", "right")) return null
        val s = LiveDom.snapshot(svc)
        val fwd = dir == "down" || dir == "right"
        val n = s.nodes.filter { it.scrollable && it.src != null }.maxByOrNull { it.area }?.src
        if (n != null) {
            val specific = when (dir) {
                "down" -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
                "up" -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
                "right" -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.id
                else -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.id
            }
            if (runCatching { n.performAction(specific) || n.performAction(if (fwd) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) }.getOrDefault(false)) return true
        }
        // nothing scrollable known (or it refused): the finger moves the other way from the content, as the normal path does
        return svc.driver().swipe(when (dir) { "down" -> "up"; "up" -> "down"; "right" -> "left"; else -> "right" })
    }

    private fun candsOf(s: LiveDom.Snap): List<HotMatch.Cand> =
        s.nodes.map { HotMatch.Cand(listOf(it.text, it.desc), it.clickable, it.editable, it.cx, it.cy) }

    /** Taps the element whose label is [query]. [waitMs]: how long to wait (event-driven) for it to appear; 0 = only what is on screen now. */
    private suspend fun tap(svc: VaniAccessibilityService, query: String, waitMs: Long = 450L): Boolean? {
        val q = query.trim()
        if (q.isEmpty() || HotMatch.risky(q)) return null
        var s = LiveDom.snapshot(svc)
        if (s.nodes.any { it.password } || VisionState.known(s.pkg) == true) return null   // PIN / password / secure screen: guarded path only
        var i = HotMatch.pick(candsOf(s), q)
        if (i == HotMatch.NONE && waitMs > 0) {
            s = LiveDom.await(svc, waitMs) { HotMatch.pick(candsOf(it), q) != HotMatch.NONE } ?: return null
            i = HotMatch.pick(candsOf(s), q)
        }
        if (i < 0) return null   // none, or two different elements fit equally well: the careful path decides
        var n = s.nodes[i]
        if (n.src?.let { runCatching { it.refresh() }.getOrDefault(false) } != true) {   // the live node went stale: read once, now
            s = LiveDom.scrapeNow(svc)
            i = HotMatch.pick(candsOf(s), q)
            if (i < 0) return null
            n = s.nodes[i]
        }
        if (clickNode(n)) return true
        return svc.driver().tapAt(n.cx, n.cy)
    }

    private fun clickNode(n: LiveDom.Node): Boolean {
        var c: AccessibilityNodeInfo? = n.src
        var hops = 0
        while (c != null && hops < 6) {
            if (c.isClickable && c.isEnabled) return runCatching { c!!.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
            c = runCatching { c!!.parent }.getOrNull(); hops++
        }
        return false
    }

    private suspend fun system(svc: VaniAccessibilityService, args: Map<String, String>): Boolean? {
        val key = args["key"].orEmpty().trim().lowercase()
        if (key.isEmpty()) return null
        return try { SystemControl.run(svc, svc.driver(), key, args["value"].orEmpty()); true }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { false }
    }

    /** Types into the focused field (or the first field on screen) with one accessibility action. Never into a password field. */
    private suspend fun typeText(svc: VaniAccessibilityService, text: String, submit: Boolean): Boolean {
        val s = LiveDom.snapshot(svc)
        val field = s.nodes.firstOrNull { it.editable && it.focused && !it.password } ?: s.nodes.firstOrNull { it.editable && !it.password } ?: return false
        val src = field.src ?: return false
        val b = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        if (!runCatching { src.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b) }.getOrDefault(false)) return false
        return if (submit) svc.driver().submit() else true
    }

    // ------------------------------------------------------------------------------------------------------------------------
    // One Gemini call plans the whole task; the phone runs it as a batch.

    sealed interface BatchResult {
        data object NotPlanned : BatchResult
        data object Done : BatchResult
        data class Stopped(val step: Int, val of: Int, val why: String) : BatchResult
    }

    /** Asks Gemini once. Null when the sentence is not a phone task, there is no key / network, or the plan was not fully understood. */
    suspend fun plan(app: VaniApp, spoken: String): OpcodeIr.Program? {
        if (!OpcodeIr.looksLikeTask(spoken)) return null
        if (app.settings.geminiKey().isNullOrBlank()) return null
        val labels = runCatching { app.repo.installedApps().map { it.label } }.getOrDefault(emptyList())
        val line = runCatching { app.gemini.planLine(PLAN_MODEL, OpcodeIr.systemPrompt(labels), spoken) }.getOrNull() ?: return null
        return OpcodeIr.parse(line).takeIf { OpcodeIr.runnable(it) }
    }

    suspend fun planAndRun(app: VaniApp, spoken: String): BatchResult {
        val prog = plan(app, spoken) ?: return BatchResult.NotPlanned
        return runBatch(app, prog)
    }

    /** Runs every op in order with no sleeps. Stops at the first op that fails and says which. */
    suspend fun runBatch(app: VaniApp, prog: OpcodeIr.Program): BatchResult {
        val svc = VaniAccessibilityService.instance ?: return BatchResult.Stopped(0, prog.ops.size, "accessibility is off")
        var openedPkg: String? = null   // set right after an app is opened: the next screen op waits (event-driven) until that app is on screen
        for ((i, op) in prog.ops.withIndex()) {
            val ok: Boolean = try {
                when (op) {
                    is OpcodeIr.Op.Open -> {
                        val pkg = packageFor(app, op.app)
                        if (pkg != null && InstantControls.launch(app, pkg)) { openedPkg = pkg; true } else false
                    }
                    is OpcodeIr.Op.Tap -> { awaitApp(svc, openedPkg); openedPkg = null; tap(svc, op.label, 1200L) == true }
                    is OpcodeIr.Op.Type -> { awaitApp(svc, openedPkg); openedPkg = null; typeText(svc, op.text, op.submit) }
                    is OpcodeIr.Op.Scroll -> { awaitApp(svc, openedPkg); openedPkg = null; scroll(svc, op.dir) == true }
                    is OpcodeIr.Op.System -> system(svc, mapOf("key" to op.key, "value" to op.value)) == true
                    is OpcodeIr.Op.Global -> global(svc, op.action) == true
                    is OpcodeIr.Op.Url -> InstantControls.view(app, op.url, null).also { if (it) openedPkg = null }
                    is OpcodeIr.Op.Search -> {
                        val route = SearchRoute.resolve(op.query, op.target, null, false)
                        if (route != null) InstantControls.view(app, route.url, route.pkg).also { if (it) openedPkg = route.pkg } else false
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { false }
            if (!ok) return BatchResult.Stopped(i + 1, prog.ops.size, describe(op))
        }
        HotPath.noteHit()
        return BatchResult.Done
    }

    private suspend fun awaitApp(svc: VaniAccessibilityService, pkg: String?) {
        if (pkg == null) return
        LiveDom.await(svc, 1500L) { it.pkg == pkg && it.nodes.size > 2 }
    }

    private suspend fun packageFor(app: VaniApp, name: String): String? {
        if (name.contains('.') && !name.contains(' ')) return name
        val lex = InstantControls.lexicon(app, app.repo.appsNow(), app.repo.actionsNow())
        return lex.app(StreamText.squash(name), true)?.packageName
    }

    private fun describe(op: OpcodeIr.Op): String = when (op) {
        is OpcodeIr.Op.Open -> "open ${op.app}"
        is OpcodeIr.Op.Tap -> "tap ${op.label}"
        is OpcodeIr.Op.Type -> "type text"
        is OpcodeIr.Op.Scroll -> "scroll ${op.dir}"
        is OpcodeIr.Op.System -> "${op.key} ${op.value}"
        is OpcodeIr.Op.Global -> op.action
        is OpcodeIr.Op.Url -> "open link"
        is OpcodeIr.Op.Search -> "search ${op.query}"
    }
}
