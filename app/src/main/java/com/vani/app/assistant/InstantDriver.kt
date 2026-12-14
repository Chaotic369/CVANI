package com.vani.app.assistant

import com.vani.app.VaniApp
import com.vani.app.executor.InstantMode
import com.vani.app.executor.VaniAccessibilityService
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Instant mode, Android side. Wraps the pure [StreamEngine]: whoever hears speech (Gemini's transcript, Android's recogniser,
 * the on-device streaming model) feeds it text; every command that becomes complete is queued and run IN ORDER by one worker,
 * so the listener never waits for a command and commands never overlap.
 *
 * Everything runs through intents, global actions and accessibility nodes: nothing here reads the screen, takes a screenshot
 * or runs OCR. Opening an app is one startActivity; "search X" is one Intent URL for the app that is open.
 */
class InstantDriver(private val app: VaniApp, private val live: LiveSession) {
    private val queue = Channel<InstantStep>(Channel.UNLIMITED)
    private var worker: Job? = null
    /** Commands found but not finished (queued or running). The session must not end, and nobody may say "done", while this is above 0. */
    private val pending = AtomicInteger(0)
    fun busy(): Boolean = pending.get() > 0
    /** Waits until every queued command has finished (or [maxMs] passes). Used before ending a session so the last taps are not dropped. */
    suspend fun drain(maxMs: Long = 8000L) { val t0 = System.currentTimeMillis(); while (busy() && System.currentTimeMillis() - t0 < maxMs) kotlinx.coroutines.delay(60) }
    @Volatile private var lastPkg: String? = null
    @Volatile private var lastPkgAt = 0L

    /** Called on the listener's thread the moment a step is found, before it runs (Gemini mode uses it to silence the model's duplicate answer). */
    @Volatile var onFound: ((InstantStep) -> Unit)? = null
    /** Called after a step ran, with the tool name and arguments it is equivalent to (Gemini mode uses it to answer the model's duplicate tool call). */
    @Volatile var onDone: ((InstantStep, Boolean) -> Unit)? = null

    val engine = StreamEngine(InstantGrammar { lexicon() }) { step -> WordTimer.action("matched", step.toString().take(60)); onFound?.invoke(step); pending.incrementAndGet(); queue.trySend(step) }

    private fun lexicon(): Lexicon = InstantControls.lexicon(app, app.repo.appsNow(), app.repo.actionsNow())

    fun on(): Boolean = InstantControls.instantOn(app)

    fun start() {
        if (worker?.isActive == true) return
        worker = live.scope.launch(Dispatchers.Default) {
            for (s in queue) { val ok = try { InstantMode.around { runCatching { run(s) }.getOrDefault(false) } } finally { pending.decrementAndGet() }; WordTimer.action(if (ok) "done" else "failed", s.toString().take(60)); onDone?.invoke(s, ok); if (ok) Beep.ack(live.scope) }
        }
    }

    fun stop() {
        worker?.cancel(); worker = null
        while (queue.tryReceive().isSuccess) { }
        pending.set(0)
        engine.reset()
    }

    private fun contextPkg(): String? {
        if (System.currentTimeMillis() - lastPkgAt < 60_000L) lastPkg?.let { return it }
        return runCatching { VaniAccessibilityService.instance?.rootInActiveWindow?.packageName?.toString() }.getOrNull()
    }

    private suspend fun tool(name: String, args: JsonObject): Boolean {
        val (ok, note) = live.runLocalTool(name, args)
        // "NOT confirmed" / UNCONFIRMED means the screen did not react: never report that as done.
        return ok && !note.contains("NOT confirmed", true) && !note.startsWith("UNCONFIRMED", true) && !note.startsWith("FAILED", true)
    }

    private suspend fun run(s: InstantStep): Boolean = when (s) {
        is InstantStep.Open -> {
            lastPkg = s.app.packageName; lastPkgAt = System.currentTimeMillis()
            if (!live.isOffScreen() && InstantControls.launch(app, s.app.packageName)) true
            else tool("launch_app", buildJsonObject { put("appName", s.app.label); put("fast", "true") })
        }
        is InstantStep.Ctl -> tool(s.control.tool, buildJsonObject { s.control.args.forEach { (k, v) -> put(k, v) } })
        is InstantStep.Act -> tool("run_skill", buildJsonObject { put("name", s.action.name) })
        is InstantStep.Search -> {
            val route = SearchRoute.resolve(s.query, s.target, contextPkg(), s.play)
            if (route != null && !live.isOffScreen() && InstantControls.view(app, route.url, route.pkg)) {
                route.pkg?.let { lastPkg = it; lastPkgAt = System.currentTimeMillis() }
                true
            } else tool("web_search", buildJsonObject { put("query", s.query) })
        }
    }
}
