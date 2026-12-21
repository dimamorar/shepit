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

import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules.FieldCheck
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules.KeyboardStart
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules.RecorderClient
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules.SetupNeed
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules.StartCheck
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules.StopRoute
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules.TrampolineAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
    fun `a note start needs the microphone and a saved folder`() {
        assertEquals(emptySet<SetupNeed>(), CaptureRules.setupNeeds(CaptureMode.NOTE, hasMicrophone = true, folderChosen = true))
        assertEquals(setOf(SetupNeed.MICROPHONE), CaptureRules.setupNeeds(CaptureMode.NOTE, hasMicrophone = false, folderChosen = true))
        assertEquals(setOf(SetupNeed.FOLDER), CaptureRules.setupNeeds(CaptureMode.NOTE, hasMicrophone = true, folderChosen = false))
        assertEquals(
            setOf(SetupNeed.MICROPHONE, SetupNeed.FOLDER),
            CaptureRules.setupNeeds(CaptureMode.NOTE, hasMicrophone = false, folderChosen = false),
        )
    }

    @Test
    fun `the keyboard's field start keeps slice 2's behaviour and needs no setup`() {
        assertEquals(emptySet<SetupNeed>(), CaptureRules.setupNeeds(CaptureMode.FIELD, hasMicrophone = false, folderChosen = false))
    }

    @Test
    fun `a start that needs setup opens setup instead of the service`() {
        val needs = setOf(SetupNeed.FOLDER)
        assertEquals(TrampolineAction.SETUP, CaptureRules.onTrampoline(CaptureState.Idle, now, dictationCanStart = true, setup = needs))
        assertEquals(TrampolineAction.SETUP, CaptureRules.onTrampoline(staleStart, now, dictationCanStart = true, setup = needs))
    }

    @Test
    fun `a running recording is stopped and saved whatever setup says`() {
        val needs = setOf(SetupNeed.MICROPHONE, SetupNeed.FOLDER)
        assertEquals(TrampolineAction.STOP, CaptureRules.onTrampoline(recording, now, dictationCanStart = false, setup = needs))
        assertEquals(TrampolineAction.IGNORE, CaptureRules.onTrampoline(starting, now, dictationCanStart = true, setup = needs))
        assertEquals(TrampolineAction.BUSY, CaptureRules.onTrampoline(CaptureState.Idle, now, dictationCanStart = false, setup = needs))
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

    // --- A start request that reaches the service late ------------------------------------------------

    @Test
    fun `pending start begins`() {
        assertEquals(CaptureRules.ServiceStart.BEGIN, CaptureRules.onServiceStart(starting, now))
        assertEquals(CaptureRules.ServiceStart.BEGIN, CaptureRules.onServiceStart(starting.copy(mode = CaptureMode.FIELD), now))
    }

    @Test
    fun `cancelled start, then the service begins`() {
        // The cancel ended the session before the service ran: the late start must not record.
        assertEquals(CaptureRules.ServiceStart.REFUSE, CaptureRules.onServiceStart(CaptureState.Idle, now))
    }

    @Test
    fun `expired start, then the service begins`() {
        assertEquals(CaptureRules.ServiceStart.EXPIRED, CaptureRules.onServiceStart(staleStart, now))
    }

    @Test
    fun `a start request while the session already records is no second start`() {
        assertEquals(CaptureRules.ServiceStart.REFUSE, CaptureRules.onServiceStart(recording, now))
    }

    // --- A stop while the session is still starting (review finding 4) ------------------------------

    @Test
    fun `a stop belongs to the session while it starts as well as while it records`() {
        assertEquals(CaptureMode.NOTE, CaptureRules.sessionMode(starting, now))
        assertEquals(CaptureMode.FIELD, CaptureRules.sessionMode(recording, now))
        assertNull(CaptureRules.sessionMode(CaptureState.Idle, now))
        assertNull(CaptureRules.sessionMode(staleStart, now))
    }

    @Test
    fun `a note-mode stop in the starting window goes to the queue, never into the field`() {
        val mode = CaptureRules.sessionMode(starting, now)!!
        assertEquals(StopRoute.NOTE, CaptureRules.route(mode, keyboardOnField = true, forceNote = false))
        val fieldStart = starting.copy(mode = CaptureMode.FIELD)
        assertEquals(
            StopRoute.FIELD,
            CaptureRules.route(CaptureRules.sessionMode(fieldStart, now)!!, keyboardOnField = true, forceNote = false),
        )
    }

    @Test
    fun `the start check waits, hands over to the recording, and errs only on a real failure`() {
        assertEquals(StartCheck.WAIT, CaptureRules.checkStart(false, upstreamCanStart = false, recorderOpened = false, expired = false))
        assertEquals(StartCheck.RECORDING, CaptureRules.checkStart(true, upstreamCanStart = false, recorderOpened = true, expired = false))
        // Recording wins over the timeout: a running recorder is never cancelled for being slow to start.
        assertEquals(StartCheck.RECORDING, CaptureRules.checkStart(true, upstreamCanStart = false, recorderOpened = true, expired = true))
        // Recorded, then stopped or cancelled before the session saw it: no false error.
        assertEquals(StartCheck.ENDED, CaptureRules.checkStart(false, upstreamCanStart = true, recorderOpened = true, expired = false))
        assertEquals(StartCheck.GAVE_UP, CaptureRules.checkStart(false, upstreamCanStart = true, recorderOpened = false, expired = false))
        assertEquals(StartCheck.EXPIRED, CaptureRules.checkStart(false, upstreamCanStart = false, recorderOpened = false, expired = true))
    }

    // --- The trampoline waits for the foreground (review finding 1) ----------------------------------

    @Test
    fun `the trampoline finishes only once the service has reported`() {
        assertFalse(CaptureRules.trampolineMayFinish(ForegroundStart.PENDING))
        assertTrue(CaptureRules.trampolineMayFinish(ForegroundStart.FOREGROUND))
        assertTrue(CaptureRules.trampolineMayFinish(ForegroundStart.REFUSED))
        assertTrue(CaptureRules.trampolineMayFinish(ForegroundStart.NONE))
        assertTrue(CaptureRules.TRAMPOLINE_WAIT_MS in 1_000L..10_000L)
    }

    // --- Into the field only when the user can see it (review finding 5) -----------------------------

    private val visibleField = FieldCheck(
        interactive = true,
        keyguardLocked = false,
        keyboardShown = true,
        inputConnection = true,
        textEditor = true,
    )

    @Test
    fun `the keyboard is on a field only when the phone is on, unlocked and the keyboard shows an editor`() {
        assertTrue(CaptureRules.keyboardOnField(visibleField))
        assertFalse(CaptureRules.keyboardOnField(visibleField.copy(interactive = false)))
        assertFalse(CaptureRules.keyboardOnField(visibleField.copy(keyguardLocked = true)))
        assertFalse(CaptureRules.keyboardOnField(visibleField.copy(keyboardShown = false)))
        assertFalse(CaptureRules.keyboardOnField(visibleField.copy(inputConnection = false)))
        assertFalse(CaptureRules.keyboardOnField(visibleField.copy(textEditor = false)))
    }

    @Test
    fun `a stale keyboard with the screen off makes a field recording a note`() {
        val stale = visibleField.copy(interactive = false, keyguardLocked = true)
        assertEquals(StopRoute.NOTE, CaptureRules.route(CaptureMode.FIELD, CaptureRules.keyboardOnField(stale), forceNote = false))
    }

    // --- The keyboard's debounce (review finding 11) ---------------------------------------------------

    @Test
    fun `a retry after the trampoline refused a start is not swallowed`() {
        val launch = KeyboardLaunch()
        assertEquals(
            KeyboardStart.LAUNCH_TRAMPOLINE,
            CaptureRules.onKeyboardStart(true, false, false, CaptureState.Idle, now, launch.pendingAtMs),
        )
        launch.launched(now)
        // A second tap while the first is on its way through the trampoline.
        assertEquals(
            KeyboardStart.SWALLOW,
            CaptureRules.onKeyboardStart(true, false, false, CaptureState.Idle, now + 300L, launch.pendingAtMs),
        )
        // The trampoline ran and refused (busy, no microphone, a failed start): the session stayed idle.
        launch.handled()
        assertEquals(
            KeyboardStart.LAUNCH_TRAMPOLINE,
            CaptureRules.onKeyboardStart(true, false, false, CaptureState.Idle, now + 600L, launch.pendingAtMs),
        )
    }

    @Test
    fun `a launch the trampoline never handled stops swallowing after the window`() {
        val launch = KeyboardLaunch().apply { launched(now) }
        assertEquals(
            KeyboardStart.LAUNCH_TRAMPOLINE,
            CaptureRules.onKeyboardStart(true, false, false, CaptureState.Idle, now + CaptureRules.KEYBOARD_DEBOUNCE_MS, launch.pendingAtMs),
        )
    }

    // --- Audio focus, the safety limit, silencing (review findings 2, 7, 13) -------------------------

    @Test
    fun `only a permanent focus loss ends the session's recording`() {
        assertTrue(CaptureRules.endsOnFocusChange(ownsDictation = true, permanentLoss = true))
        assertFalse(CaptureRules.endsOnFocusChange(ownsDictation = true, permanentLoss = false))
        // Upstream's own recording keeps upstream's behaviour.
        assertFalse(CaptureRules.endsOnFocusChange(ownsDictation = false, permanentLoss = true))
    }

    @Test
    fun `the safety limit counts from the wake lock and leaves a margin before its timeout`() {
        val acquired = 1_000L
        assertFalse(CaptureRules.limitReached(null, acquired + CaptureRules.WAKE_LOCK_TIMEOUT_MS))
        assertFalse(CaptureRules.limitReached(acquired, acquired + CaptureRules.RECORDING_LIMIT_MS - 1L))
        assertTrue(CaptureRules.limitReached(acquired, acquired + CaptureRules.RECORDING_LIMIT_MS))
        assertTrue(CaptureRules.WAKE_LOCK_TIMEOUT_MS - CaptureRules.RECORDING_LIMIT_MS >= 30_000L)
    }

    @Test
    fun `only this app's silenced recorder ends the recording`() {
        val others = listOf(RecorderClient(audioSessionId = 7, silenced = true), RecorderClient(audioSessionId = 9, silenced = false))
        assertFalse(CaptureRules.ownRecorderSilenced(ownSessionId = 9, clients = others))
        assertTrue(CaptureRules.ownRecorderSilenced(ownSessionId = 7, clients = others))
        // An unknown session matches nothing, not every silenced client.
        assertFalse(CaptureRules.ownRecorderSilenced(ownSessionId = 0, clients = listOf(RecorderClient(0, silenced = true))))
        assertFalse(CaptureRules.ownRecorderSilenced(ownSessionId = 7, clients = emptyList()))
    }
}
