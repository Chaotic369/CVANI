package com.vani.app.voice

import android.content.Context
import com.vani.app.data.Settings
import com.vani.app.assistant.LiveService

object VoiceManager {
    private val voices = listOf("Puck", "Charon", "Kore", "Fenrir", "Aoede", "Leda", "Orus", "Zephyr")
    private var currentIndex = 0

    fun cycleVoice(context: Context) {
        currentIndex = (currentIndex + 1) % voices.size
        val newVoice = voices[currentIndex]
        // Update settings or trigger voice change logic
        // This is a placeholder implementation based on user request
    }
}
