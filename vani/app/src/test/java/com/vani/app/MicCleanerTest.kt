package com.vani.app

import com.vani.app.assistant.MicCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class MicCleanerTest {
    private var seed = 12345L
    private fun noise(amp: Float): Float { seed = (seed * 1103515245L + 12345L) and 0x7fffffffL; return ((seed % 2000L) / 1000f - 1f) * amp }
    private fun frame(n: Int = 320, tone: Float = 0f, noiseAmp: Float = 0f, dc: Float = 0f, phase: Int = 0) =
        ShortArray(n) { i -> ((tone * sin(2.0 * PI * 300.0 * (i + phase) / 16000.0).toFloat() + noise(noiseAmp) + dc) * 32768f).toInt().coerceIn(-32768, 32767).toShort() }
    private fun rms(b: ShortArray) = sqrt(b.sumOf { (it / 32768.0) * (it / 32768.0) } / b.size).toFloat()

    @Test fun offLeavesAudioUntouched() {
        val c = MicCleaner { 0 }
        val f = frame(tone = 0.3f); val copy = f.copyOf()
        c.process(f, f.size)
        assertTrue(f.contentEquals(copy))
    }

    @Test fun steadyRoomNoiseIsTurnedDown() {
        val c = MicCleaner { 2 }
        var last = 0f; var before = 0f
        repeat(150) { val f = frame(noiseAmp = 0.01f); before = rms(f); c.process(f, f.size); last = rms(f) }
        assertTrue("noise $before -> $last", last < before * 0.3f)
    }

    @Test fun aClearVoiceAfterNoisePassesAlmostUnchanged() {
        val c = MicCleaner { 2 }
        repeat(150) { c.process(frame(noiseAmp = 0.01f), 320) }
        var out = 0f; var inp = 0f
        repeat(10) { k -> val f = frame(tone = 0.2f, noiseAmp = 0.01f, phase = k * 320); inp = rms(f); c.process(f, f.size); out = rms(f) }
        assertTrue("voice $inp -> $out", out > inp * 0.85f)
    }

    @Test fun residualEchoWhileVaniSpeaksIsGatedButARealInterruptionPasses() {
        val c = MicCleaner { 2 }
        repeat(100) { c.process(frame(noiseAmp = 0.003f), 320, playRms = 0.2f) }
        // a weak leftover of Vani's own voice: well under 20 % of the speaker level
        var weakOut = 0f; var weakIn = 0f
        repeat(10) { k -> val f = frame(tone = 0.03f, phase = k * 320); weakIn = rms(f); c.process(f, f.size, playRms = 0.2f); weakOut = rms(f) }
        assertTrue("echo $weakIn -> $weakOut", weakOut < weakIn * 0.3f)
        // the user talking over it, close to the mic and loud
        var loudOut = 0f; var loudIn = 0f
        repeat(10) { k -> val f = frame(tone = 0.5f, phase = k * 320); loudIn = rms(f); c.process(f, f.size, playRms = 0.2f); loudOut = rms(f) }
        assertTrue("interrupt $loudIn -> $loudOut", loudOut > loudIn * 0.85f)
    }

    @Test fun rumbleAndDcOffsetAreRemoved() {
        val c = MicCleaner { 1 }
        var m = 1f
        repeat(60) { val f = frame(dc = 0.1f, tone = 0.2f); c.process(f, f.size); m = abs(f.map { it.toInt() }.average().toFloat()) / 32768f }
        assertTrue("dc left $m", m < 0.01f)
    }

    @Test fun byteAndShortPathsAgree() {
        val a = MicCleaner { 2 }; val b = MicCleaner { 2 }
        val s = frame(tone = 0.25f, noiseAmp = 0.02f)
        val bytes = ByteArray(s.size * 2) { i -> if (i % 2 == 0) (s[i / 2].toInt() and 0xff).toByte() else ((s[i / 2].toInt() shr 8) and 0xff).toByte() }
        val s2 = s.copyOf()
        a.process(s2, s2.size); b.process(bytes, bytes.size)
        for (i in s2.indices) assertEquals(s2[i].toInt(), ((bytes[2 * i + 1].toInt() shl 8) or (bytes[2 * i].toInt() and 0xff)).toShort().toInt())
    }
}
