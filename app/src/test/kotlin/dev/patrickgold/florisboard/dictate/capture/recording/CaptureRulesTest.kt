/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.recording

import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules.KeyboardStart
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules.StopRoute
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules.TrampolineAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CaptureRulesTest {

    private val now = 100_000L
    private val recording = CaptureState.Recording(CaptureMode.FIELD, startedAtMs = 90_000L, accumulatedMs = 0L, paused = false, startedAtWallMillis = 1L)
    private val starting = CaptureState.Starting(CaptureMode.NOTE, requestedAtMs = now - 1_000L)
    private val staleStart = CaptureState.Starting(CaptureMode.NOTE, requestedAtMs = now - CaptureRules.START_TIMEOUT_MS)

    @Test
    fun `a session is active while starting or recording, and a start expires`() {
        assertFalse(CaptureRules.isActive(CaptureState.Idle, now))
        assertTrue(CaptureRules.isActive(starting, now))
        assertTrue(CaptureRules.isActive(recording, now))
        assertFalse(CaptureRules.isActive(staleStart, now))
    }

    @Test
    fun `the trampoline starts when nothing records`() {
        assertEquals(TrampolineAction.START, CaptureRules.onTrampoline(CaptureState.Idle, now, dictationCanStart = true))
        assertEquals(TrampolineAction.START, CaptureRules.onTrampoline(staleStart, now, dictationCanStart = true))
    }

    @Test
    fun `a second tap stops the service's recording`() {
        assertEquals(TrampolineAction.STOP, CaptureRules.onTrampoline(recording, now, dictationCanStart = false))
        assertEquals(TrampolineAction.STOP, CaptureRules.onTrampoline(recording, now, dictationCanStart = true))
    }

    @Test
    fun `a tap while the service starts never opens a second recorder`() {
        assertEquals(TrampolineAction.IGNORE, CaptureRules.onTrampoline(starting, now, dictationCanStart = true))
    }

    @Test
    fun `another dictation owning the microphone makes the start busy`() {
        assertEquals(TrampolineAction.BUSY, CaptureRules.onTrampoline(CaptureState.Idle, now, dictationCanStart = false))
    }

    @Test
    fun `with the setting off the keyboard records as upstream`() {
        assertEquals(
            KeyboardStart.UPSTREAM,
            CaptureRules.onKeyboardStart(false, false, false, CaptureState.Idle, now, null),
        )
        // Even with a session state left over, the setting off means upstream.
        assertEquals(KeyboardStart.UPSTREAM, CaptureRules.onKeyboardStart(false, false, false, starting, now, now))
    }

    @Test
    fun `instant recording and the service's own call stay upstream`() {
        assertEquals(KeyboardStart.UPSTREAM, CaptureRules.onKeyboardStart(true, true, false, CaptureState.Idle, now, null))
        assertEquals(KeyboardStart.UPSTREAM, CaptureRules.onKeyboardStart(true, false, true, starting, now, null))
    }

    @Test
    fun `with the setting on the keyboard goes through the trampoline once`() {
        assertEquals(
            KeyboardStart.LAUNCH_TRAMPOLINE,
            CaptureRules.onKeyboardStart(true, false, false, CaptureState.Idle, now, null),
        )
        assertEquals(KeyboardStart.SWALLOW, CaptureRules.onKeyboardStart(true, false, false, starting, now, null))
        assertEquals(KeyboardStart.SWALLOW, CaptureRules.onKeyboardStart(true, false, false, CaptureState.Idle, now, now - 500L))
        assertEquals(
            KeyboardStart.LAUNCH_TRAMPOLINE,
            CaptureRules.onKeyboardStart(true, false, false, CaptureState.Idle, now, now - CaptureRules.KEYBOARD_DEBOUNCE_MS),
        )
    }

    @Test
    fun `a stop goes to the field only in field mode with the keyboard on a field`() {
        assertEquals(StopRoute.FIELD, CaptureRules.route(CaptureMode.FIELD, keyboardOnField = true, forceNote = false))
        assertEquals(StopRoute.NOTE, CaptureRules.route(CaptureMode.FIELD, keyboardOnField = false, forceNote = false))
        assertEquals(StopRoute.NOTE, CaptureRules.route(CaptureMode.NOTE, keyboardOnField = true, forceNote = false))
        assertEquals(StopRoute.NOTE, CaptureRules.route(CaptureMode.FIELD, keyboardOnField = true, forceNote = true))
    }

    @Test
    fun `under one second is too short`() {
        assertTrue(CaptureRules.isTooShort(0L))
        assertTrue(CaptureRules.isTooShort(CaptureRules.PCM_BYTES_PER_SECOND - 2L))
        assertFalse(CaptureRules.isTooShort(CaptureRules.PCM_BYTES_PER_SECOND))
    }

    @Test
    fun `only a call that started after the recording interrupts it`() {
        assertTrue(CaptureRules.isCallInterruption(callAtStart = false, callNow = true))
        assertFalse(CaptureRules.isCallInterruption(callAtStart = true, callNow = true))
        assertFalse(CaptureRules.isCallInterruption(callAtStart = false, callNow = false))
    }

    @Test
    fun `the safety limit saves before the wake lock runs out`() {
        assertTrue(CaptureRules.RECORDING_LIMIT_MS < CaptureRules.WAKE_LOCK_TIMEOUT_MS)
        assertEquals(60L * 60L * 1000L, CaptureRules.WAKE_LOCK_TIMEOUT_MS)
    }

    @Test
    fun `elapsed time and chronometer base follow upstream's recording clock`() {
        val running = CaptureState.Recording(CaptureMode.NOTE, startedAtMs = 10_000L, accumulatedMs = 4_000L, paused = false, startedAtWallMillis = 0L)
        assertEquals(9_000L, running.elapsedMs(15_000L))
        assertEquals(6_000L, running.chronometerBaseMs)
        val paused = running.copy(paused = true)
        assertEquals(4_000L, paused.elapsedMs(15_000L))
    }
}
