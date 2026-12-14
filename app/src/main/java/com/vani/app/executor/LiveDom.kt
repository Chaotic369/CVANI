package com.vani.app.executor

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Process
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The screen is already read. (Ported idea: SelfPatch LiveDomIndex.)
 *
 * While an Instant session is on, accessibility events are coalesced (22 ms) on a high-priority thread and the visible element tree
 * is kept in memory. When a command arrives nothing is read: [snapshot] hands back what is already there. Zero overhead when
 * Instant mode is off (the event hook returns at once, and no thread work happens).
 *
 * Passwords are never stored: a password field keeps no text.
 */
object LiveDom {
    private const val COALESCE_MS = 22L
    private const val MAX_NODES = 220
    private const val MAX_DEPTH = 40

    class Node(
        val text: String, val desc: String, val viewId: String, val cls: String,
        val left: Int, val top: Int, val right: Int, val bottom: Int,
        val clickable: Boolean, val editable: Boolean, val scrollable: Boolean, val checkable: Boolean, val checked: Boolean,
        val password: Boolean, val focused: Boolean,
        /** The live node, for a direct ACTION_CLICK / SET_TEXT / SCROLL. May be stale: always try [refresh] first. */
        val src: AccessibilityNodeInfo?,
    ) {
        val cx: Int get() = (left + right) / 2
        val cy: Int get() = (top + bottom) / 2
        val area: Long get() = (right - left).toLong() * (bottom - top)
        val label: String get() = text.ifBlank { desc }
    }

    class Snap(val pkg: String, val nodes: List<Node>, val keyboard: Boolean, val seq: Long, val atMs: Long)

    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread({ runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY) }; r.run() }, "VaniLiveDom").apply { priority = Thread.MAX_PRIORITY; isDaemon = true }
    }
    private val ref = AtomicReference<Snap?>(null)
    private val pending = AtomicBoolean(false)
    @Volatile private var dirty = false
    @Volatile private var lastEndMs = 0L
    @Volatile private var seq = 0L
    private val signal = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var savedTimeout = -1L
    /** On from [begin] to [end]: the event hook does nothing while this is off. */
    @Volatile var active = false; private set

    /** Instant session starts: lower the event delay so changes reach the index at once, and take a first picture. */
    fun begin(svc: AccessibilityService) {
        active = true
        runCatching {
            val info = svc.serviceInfo ?: return@runCatching
            if (savedTimeout < 0) savedTimeout = info.notificationTimeout
            if (info.notificationTimeout != 0L) { info.notificationTimeout = 0L; svc.serviceInfo = info }
        }
        schedule(svc, true)
    }

    /** Instant session ends: give the service its normal event delay back and drop the picture (and the live node references in it). */
    fun end(svc: AccessibilityService?) {
        active = false
        if (svc != null && savedTimeout >= 0) runCatching {
            val info = svc.serviceInfo
            if (info != null) { info.notificationTimeout = savedTimeout; svc.serviceInfo = info }
        }
        savedTimeout = -1L
        ref.set(null)
    }

    /** Called for every accessibility event. Returns at once unless an Instant session is on. */
    fun onEvent(svc: AccessibilityService, e: AccessibilityEvent) {
        if (!active) return
        if (e.packageName?.toString() == svc.packageName) return
        val t = e.eventType
        schedule(svc, t == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || t == AccessibilityEvent.TYPE_WINDOWS_CHANGED)
    }

    private fun schedule(svc: AccessibilityService, force: Boolean) {
        if (!pending.compareAndSet(false, true)) { dirty = true; return }
        val wait = if (force) 0L else (COALESCE_MS - (SystemClock.elapsedRealtime() - lastEndMs)).coerceAtLeast(0L)
        worker.execute {
            try {
                if (wait > 0) SystemClock.sleep(wait)
                dirty = false
                ref.set(scrape(svc))
                lastEndMs = SystemClock.elapsedRealtime()
                signal.trySend(Unit)
            } catch (_: Throwable) {
            } finally { pending.set(false) }
            if (dirty) schedule(svc, false)
        }
    }

    /** True when the picture matches the screen as far as events have said: no change is waiting to be read. */
    fun isFresh(): Boolean = ref.get() != null && !pending.get()

    /** The picture in memory. Waits for a scrape that is already in flight (a few ms); takes one itself only if there is none at all. */
    suspend fun snapshot(svc: AccessibilityService, maxWaitMs: Long = 120L): Snap {
        ref.get()?.let { if (!pending.get()) return it }
        if (pending.get()) {
            val t0 = SystemClock.elapsedRealtime()
            while (pending.get() && SystemClock.elapsedRealtime() - t0 < maxWaitMs) withTimeoutOrNull(10) { signal.receive() }
            ref.get()?.let { if (!pending.get()) return it }
        }
        return scrapeNow(svc)
    }

    /** Reads the screen right now (used when a node went stale, and when no picture exists yet). */
    fun scrapeNow(svc: AccessibilityService): Snap = scrape(svc).also { ref.set(it); lastEndMs = SystemClock.elapsedRealtime() }

    /**
     * Waits (event-driven, no fixed sleep) until [ok] is true for the picture, or [timeoutMs] passes. A screen that is already right
     * returns immediately. Returns the matching picture or null.
     */
    suspend fun await(svc: AccessibilityService, timeoutMs: Long, ok: (Snap) -> Boolean): Snap? {
        val t0 = SystemClock.elapsedRealtime()
        schedule(svc, true)
        while (true) {
            val s = ref.get()
            if (s != null && !pending.get() && ok(s)) return s
            val left = timeoutMs - (SystemClock.elapsedRealtime() - t0)
            if (left <= 0) return null
            withTimeoutOrNull(minOf(left, 40L)) { signal.receive() }
            if (!pending.get() && ref.get()?.let(ok) != true && SystemClock.elapsedRealtime() - lastEndMs > 120L) schedule(svc, true)   // no event came: look once more
        }
    }

    // ------------------------------------------------------------------------------------------------------------------------

    private fun scrape(svc: AccessibilityService): Snap {
        val own = svc.packageName
        val out = ArrayList<Node>(128)
        var pkg = ""
        val wins = runCatching { svc.windows }.getOrDefault(emptyList())
        val h = svc.resources.displayMetrics.heightPixels
        val ordered = wins.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION || it.type == AccessibilityWindowInfo.TYPE_SYSTEM }.sortedByDescending { it.layer }
        for (w in ordered) {
            val r = runCatching { w.root }.getOrNull() ?: continue
            val p = r.packageName?.toString() ?: continue
            if (p == own) continue
            if (w.type == AccessibilityWindowInfo.TYPE_SYSTEM) {
                val rb = Rect(); w.getBoundsInScreen(rb)
                if ((rb.top <= 4 || rb.bottom >= h - 4) && rb.height() < h * 0.12f) continue   // thin status / navigation bars
            }
            if (pkg.isEmpty()) pkg = p
            walk(r, out, 0)
            if (out.size >= MAX_NODES) break
        }
        if (out.isEmpty()) {
            val a = runCatching { svc.rootInActiveWindow }.getOrNull()
            val p = a?.packageName?.toString()
            if (a != null && p != null && p != own) { pkg = p; walk(a, out, 0) }
        }
        val kb = wins.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        return Snap(pkg, out, kb, ++seq, SystemClock.elapsedRealtime())
    }

    private fun walk(n: AccessibilityNodeInfo, out: MutableList<Node>, depth: Int) {
        if (out.size >= MAX_NODES || depth > MAX_DEPTH) return
        if (!n.isVisibleToUser) return
        val pw = n.isPassword
        val t = if (pw) "" else n.text?.toString().orEmpty()
        val d = n.contentDescription?.toString().orEmpty()
        val interactive = n.isClickable || n.isEditable || n.isScrollable || n.isCheckable
        if (t.isNotEmpty() || d.isNotEmpty() || interactive) {
            val r = Rect(); n.getBoundsInScreen(r)
            if (r.width() > 0 && r.height() > 0) {
                out.add(Node(t, d, n.viewIdResourceName.orEmpty(), n.className?.toString().orEmpty(), r.left, r.top, r.right, r.bottom,
                    n.isClickable, n.isEditable, n.isScrollable, n.isCheckable, n.isChecked, pw, n.isFocused, n))
            }
        }
        for (i in 0 until n.childCount) { val c = n.getChild(i) ?: continue; walk(c, out, depth + 1) }
    }
}
