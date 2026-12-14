package com.vani.app.executor

import java.util.concurrent.atomic.AtomicInteger

/**
 * Instant mode never looks at pixels: no screenshot, no OCR, no region thumbnails. Every action goes through intents,
 * global actions and accessibility nodes. [session] is on for the whole Instant session; [around] covers one queued command.
 */
object InstantMode {
    @Volatile var session = false
    /** True from the moment an Instant session's driver starts until it stops (local ear and Gemini transcript alike). Unlike [session] it does NOT switch vision off. */
    @Volatile var live = false
    private val running = AtomicInteger(0)
    fun noVision(): Boolean = session || running.get() > 0
    /** Instant never sleeps: every fixed settle / pause-after-action is skipped while this is true. Condition waits that return the moment the screen is ready stay. */
    fun noWait(): Boolean = live || session || running.get() > 0
    /** True only while an Instant COMMAND is running (not for model-driven tool calls in the same session). */
    fun inCommand(): Boolean = running.get() > 0
    suspend fun <T> around(block: suspend () -> T): T { running.incrementAndGet(); try { return block() } finally { running.decrementAndGet() } }
}
