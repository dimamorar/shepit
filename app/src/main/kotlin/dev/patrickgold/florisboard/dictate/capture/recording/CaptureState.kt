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

/** Where a background recording is meant to go when it stops (spec, Module A, "Routing on stop"). */
enum class CaptureMode {
    /** Into the focused text field, as upstream's dictation does; a note when no field is focused at stop. */
    FIELD,

    /** Always a note, whatever is focused. The tile, the widget and the home screen start in this mode. */
    NOTE,
}

/** Where the capture service's start into the foreground stands; the trampoline waits on it. */
enum class ForegroundStart {
    /** No start is on its way. */
    NONE,

    /** The service was asked to start and has not reported yet. */
    PENDING,

    /** The service is in the foreground with the microphone type. */
    FOREGROUND,

    /** The platform refused the start. */
    REFUSED,
}

/**
 * The capture service's own state: what `VoiceNoteCaptureService.state` publishes.
 *
 * Times are `SystemClock.elapsedRealtime()` values except [Recording.startedAtWallMillis], which is the wall
 * clock the note is named by. The service never holds a transcription: once a recording is handed on (to
 * the field or to the queue) the service is [Idle] again, and the queue tells the rest.
 */
sealed interface CaptureState {

    /** Nothing is recording through the service. */
    data object Idle : CaptureState

    /**
     * The service was asked to start and the recorder is not running yet: audio focus, Bluetooth and the
     * microphone are still being opened. Expires after [CaptureRules.START_TIMEOUT_MS].
     */
    data class Starting(val mode: CaptureMode, val requestedAtMs: Long) : CaptureState

    /**
     * A recording is running. [startedAtMs] and [accumulatedMs] follow upstream's `UiState.Recording`: the
     * elapsed time is `accumulatedMs + (now - startedAtMs)` while not [paused], and `accumulatedMs` while paused.
     */
    data class Recording(
        val mode: CaptureMode,
        val startedAtMs: Long,
        val accumulatedMs: Long,
        val paused: Boolean,
        val startedAtWallMillis: Long,
    ) : CaptureState {
        fun elapsedMs(nowMs: Long): Long =
            if (paused) accumulatedMs else accumulatedMs + (nowMs - startedAtMs).coerceAtLeast(0L)

        /**
         * The base for a system chronometer that shows [elapsedMs]: the `elapsedRealtime` at which a clock
         * started from zero would show the same time now.
         */
        val chronometerBaseMs: Long
            get() = startedAtMs - accumulatedMs
    }
}
