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

/**
 * The decisions of the one recording coordinator, as plain Kotlin: who may start, what a second tap does,
 * where a stopped recording goes, and when a recording is too short to keep.
 *
 * The rule that only one recorder exists is upstream's own: every recording, the capture service's
 * included, runs through `DictateController`, which refuses a second start (`canStartRecording`,
 * `RecognitionStart.BUSY`). These rules decide what the capture service asks of it.
 */
object CaptureRules {

    /** A start that has not produced a running recorder after this long is given up. */
    const val START_TIMEOUT_MS = 10_000L

    /**
     * A second tap on the keyboard's record button inside this window, while its first tap is still on its
     * way through the trampoline, is swallowed rather than taken for a second start.
     */
    const val KEYBOARD_DEBOUNCE_MS = 2_000L

    /** The partial wake lock's own timeout: the safety net if every other stop path failed (spec, Module A). */
    const val WAKE_LOCK_TIMEOUT_MS = 60L * 60L * 1000L

    /**
     * A recording still running this long after it started is stopped and saved, half a minute before the
     * wake lock runs out, so the timeout ends a recording by saving it and never by dropping it.
     */
    const val RECORDING_LIMIT_MS = WAKE_LOCK_TIMEOUT_MS - 30_000L

    /** Upstream's recorder writes 16 kHz mono 16-bit PCM: this many bytes is one second of audio. */
    const val PCM_BYTES_PER_SECOND = 16_000L * 2L

    /** Whether a recording through the service is starting or running at [nowMs]. */
    fun isActive(state: CaptureState, nowMs: Long): Boolean = when (state) {
        CaptureState.Idle -> false
        is CaptureState.Starting -> !startExpired(state, nowMs)
        is CaptureState.Recording -> true
    }

    fun startExpired(state: CaptureState.Starting, nowMs: Long): Boolean =
        nowMs - state.requestedAtMs >= START_TIMEOUT_MS

    /** What the trampoline does when it is opened. */
    enum class TrampolineAction {
        /** Start the capture service. */
        START,

        /** A recording through the service is running: stop it and save it (spec, edge case 2). */
        STOP,

        /** A start is already on its way; a second one would only race it. */
        IGNORE,

        /** Another dictation (the floating button, voice input, a push-to-talk hold) owns the microphone. */
        BUSY,
    }

    /**
     * [dictationCanStart] is upstream's `DictateController.canStartRecording()`: false while any dictation
     * records, starts, transcribes or rewords.
     */
    fun onTrampoline(state: CaptureState, nowMs: Long, dictationCanStart: Boolean): TrampolineAction = when {
        state is CaptureState.Recording -> TrampolineAction.STOP
        isActive(state, nowMs) -> TrampolineAction.IGNORE
        dictationCanStart -> TrampolineAction.START
        else -> TrampolineAction.BUSY
    }

    /** What a tap on the keyboard's record button does when upstream would start a recording. */
    enum class KeyboardStart {
        /** Upstream records by itself, as it always has. */
        UPSTREAM,

        /** The recording starts through the trampoline and the capture service. */
        LAUNCH_TRAMPOLINE,

        /** A start through the service is already under way; this tap is a repeat of it. */
        SWALLOW,
    }

    /**
     * - [settingOn]: the "Background recording" setting. Off, nothing changes.
     * - [instantRecordingOn]: upstream's instant recording starts a recording on every keyboard open. Moved
     *   into the background, each of those would keep the microphone open after the keyboard closes, so
     *   with instant recording on the keyboard keeps upstream's behaviour.
     * - [serviceDriving]: the call is the capture service starting its own recording through upstream.
     */
    fun onKeyboardStart(
        settingOn: Boolean,
        instantRecordingOn: Boolean,
        serviceDriving: Boolean,
        state: CaptureState,
        nowMs: Long,
        lastLaunchAtMs: Long?,
    ): KeyboardStart = when {
        !settingOn || instantRecordingOn || serviceDriving -> KeyboardStart.UPSTREAM
        isActive(state, nowMs) -> KeyboardStart.SWALLOW
        lastLaunchAtMs != null && nowMs - lastLaunchAtMs in 0L until KEYBOARD_DEBOUNCE_MS -> KeyboardStart.SWALLOW
        else -> KeyboardStart.LAUNCH_TRAMPOLINE
    }

    /** Where a stopped recording goes. */
    enum class StopRoute {
        /** Upstream transcribes it into the focused field: rewording, prompts and history as upstream. */
        FIELD,

        /** It is queued as a voice note. */
        NOTE,
    }

    /**
     * [keyboardOnField]: the keyboard is shown on a text field at the moment of the stop. [forceNote]: the
     * recording was ended by something other than the user (a call, the lost microphone), so it is queued
     * whatever is focused (spec, edge case 1).
     */
    fun route(mode: CaptureMode, keyboardOnField: Boolean, forceNote: Boolean): StopRoute = when {
        forceNote -> StopRoute.NOTE
        mode == CaptureMode.NOTE -> StopRoute.NOTE
        keyboardOnField -> StopRoute.FIELD
        else -> StopRoute.NOTE
    }

    /** Under one second of audio: no note, a short notice, and the audio is removed (spec, edge case 3). */
    fun isTooShort(pcmBytes: Long): Boolean = pcmBytes < PCM_BYTES_PER_SECOND

    /**
     * Whether a call has started since the recording did. A recording started during a call is not ended
     * by that same call; [callAtStart] and [callNow] say whether the audio mode was a call mode.
     */
    fun isCallInterruption(callAtStart: Boolean, callNow: Boolean): Boolean = callNow && !callAtStart
}
