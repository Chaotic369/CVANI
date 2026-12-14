package com.vani.app.executor

import android.content.Context
import android.os.Build
import android.os.PerformanceHintManager
import android.os.Process
import android.util.Log
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher

/**
 * Instant mode's hardwired execution lane (ported from the SelfPatch fast-voice path).
 *
 *  - ONE pre-started URGENT_AUDIO thread runs every instant command, so a command never waits for a thread to be created or woken cold.
 *  - [arm] is called the moment speech starts: the thread spins (briefly) until a command is queued, so the hand-off costs microseconds
 *    instead of a futex wake-up. Noise cannot pin a core: every miss doubles a cool-down (150 ms ... 8 s).
 *  - Best-effort ADPF hint (Android 12+) tells the CPU governor this thread is latency critical while armed.
 *
 * Nothing here waits after an action. It only removes the time between "words complete" and "action starts".
 */
internal object HotPath {
    private const val TAG = "VaniHotPath"
    private const val SPIN_WINDOW_NS = 600_000_000L
    private const val SPIN_MAX_NS = 1_500_000_000L
    private const val COOLDOWN_BASE_NS = 150_000_000L
    private const val COOLDOWN_MAX_NS = 8_000_000_000L
    private const val HINT_TARGET_NS = 4_000_000L
    private const val HINT_REPORT_NS = 12_000_000L
    private const val HINT_REFRESH_NS = 100_000_000L

    @Volatile private var spinning = false
    @Volatile private var spinStartNs = 0L
    @Volatile private var spinDeadlineNs = 0L
    @Volatile private var nextArmNs = 0L
    @Volatile private var missStreak = 0
    @Volatile private var hintDisabled = false
    private var hintSession: Any? = null
    private var hintTid = 0

    /** The single pre-started exec thread. Created on first use (when an Instant session starts) and kept for the life of the process. */
    val pool: ThreadPoolExecutor by lazy {
        ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue<Runnable>(),
            ThreadFactory { r ->
                Thread({
                    runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
                    r.run()
                }, "VaniInstantExec").apply { priority = Thread.MAX_PRIORITY; isDaemon = true }
            }
        ).also { it.prestartAllCoreThreads() }
    }

    /** Coroutine view of [pool]: the Instant worker runs on it, so queued commands start on the already-hot thread. */
    val dispatcher: CoroutineDispatcher by lazy { pool.asCoroutineDispatcher() }

    /** Starts the thread now (call when an Instant session starts), so the first command finds it ready. */
    fun warm() { pool.prestartAllCoreThreads() }

    /** Speech onset / partial transcript: spin the exec thread until a task is queued. O(1) no-op while armed or cooling down. */
    fun arm(ctx: Context) {
        val now = System.nanoTime()
        if (spinning) { spinDeadlineNs = now + SPIN_WINDOW_NS; return }
        if (now - nextArmNs < 0L) return
        spinStartNs = now
        spinDeadlineNs = now + SPIN_WINDOW_NS
        spinning = true
        try {
            val app = ctx.applicationContext
            pool.execute { spinHold(app) }
        } catch (t: Throwable) {
            spinning = false
        }
    }

    /** A real command was dispatched: lift any back-off. */
    fun noteHit() { missStreak = 0; nextArmNs = 0L }

    private fun spinHold(ctx: Context) {
        val q = pool.queue
        var hit = false
        var lastHintNs = 0L
        try {
            while (true) {
                if (!q.isEmpty()) { hit = true; break }
                val now = System.nanoTime()
                if (now - spinDeadlineNs >= 0L || now - spinStartNs >= SPIN_MAX_NS) break
                if (now - lastHintNs >= HINT_REFRESH_NS) { lastHintNs = now; reportHint(ctx) }
            }
        } finally {
            if (hit) { missStreak = 0; nextArmNs = 0L }
            else {
                val s = (missStreak + 1).coerceAtMost(6)
                missStreak = s
                nextArmNs = System.nanoTime() + (COOLDOWN_BASE_NS shl s).coerceAtMost(COOLDOWN_MAX_NS)
            }
            spinning = false
        }
    }

    private fun reportHint(ctx: Context) {
        if (hintDisabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        try {
            val tid = Process.myTid()
            var s = hintSession as? PerformanceHintManager.Session
            if (s == null || hintTid != tid) {
                runCatching { s?.close() }
                s = ctx.getSystemService(PerformanceHintManager::class.java)?.createHintSession(intArrayOf(tid), HINT_TARGET_NS)
                hintSession = s
                hintTid = tid
                if (s == null) { hintDisabled = true; return }
                Log.i(TAG, "ADPF hint session armed (tid=$tid)")
            }
            s?.reportActualWorkDuration(HINT_REPORT_NS)
        } catch (t: Throwable) {
            hintDisabled = true
            hintSession = null
        }
    }
}
