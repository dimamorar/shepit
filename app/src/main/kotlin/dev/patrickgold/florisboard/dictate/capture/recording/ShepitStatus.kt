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

import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteItem
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitState

/** A note that was just written: its file name, and the `elapsedRealtime` it was seen at. */
data class SavedNote(val fileName: String, val atMs: Long)

/**
 * Everything a surface (the notification, and later the tile, the widget and the home screen) needs to
 * tell where Shepit is: one of the six [ShepitState]s and the numbers that go with it.
 */
data class ShepitStatus(
    val state: ShepitState,
    /** The mode of the running recording; null outside [ShepitState.RECORDING]. */
    val mode: CaptureMode? = null,
    /** Elapsed recording time; 0 outside [ShepitState.RECORDING]. */
    val recordingElapsedMs: Long = 0L,
    /**
     * The `elapsedRealtime` base for a system chronometer showing the recording time. Null while the
     * recording is starting or paused, when the clock must not run.
     */
    val chronometerBaseMs: Long? = null,
    val paused: Boolean = false,
    /**
     * The recording was asked for and the microphone is not open yet ([CaptureState.Starting]). [state] is
     * already [ShepitState.RECORDING], but nothing is captured: a stop now has nothing to save.
     */
    val starting: Boolean = false,
    /** Recordings being transcribed or written now, or about to be. */
    val transcribingCount: Int = 0,
    /** Recordings waiting for a network connection to be transcribed. */
    val waitingForNetworkCount: Int = 0,
    /** Transcripts waiting for the notes folder. */
    val waitingForFolderCount: Int = 0,
    /** Items that need the user: the provider refused the audio, or the audio is missing. */
    val failedCount: Int = 0,
    /** The file name of the note just written, in [ShepitState.SAVED]. */
    val savedFileName: String? = null,
    /** The `elapsedRealtime` the note in [savedFileName] was seen written at; "saved" ends [ShepitStatusMapper.SAVED_SHOWN_MS] after it. */
    val savedAtMs: Long? = null,
) {
    /** Every recording still on its way to a note. */
    val queuedCount: Int
        get() = transcribingCount + waitingForNetworkCount + waitingForFolderCount
}

/**
 * The one mapping from the capture service's state and the queue's to the six states of docs/shepit/ui.md.
 * Every surface uses it, so they all say the same thing at the same time.
 *
 * Priority, highest first: a live recording; work in progress; a note just written (for [SAVED_SHOWN_MS]);
 * a folder that needs the user; a queue waiting for the network; ready.
 *
 * A recording that waits with a provider error while the network is up (a wrong key, an exhausted quota)
 * is none of the six: it counts nowhere here and the queue screen shows its error. Repeating it in a
 * notification would nag about something only the settings can fix.
 */
object ShepitStatusMapper {

    /** How long a written note keeps the state at [ShepitState.SAVED]. The notice removes itself after it. */
    const val SAVED_SHOWN_MS = 5_000L

    fun map(
        capture: CaptureState,
        queue: List<VoiceNoteItem>,
        networkAvailable: Boolean,
        folderAvailable: Boolean,
        lastSaved: SavedNote?,
        nowMs: Long,
    ): ShepitStatus {
        var transcribing = 0
        var waitingForNetwork = 0
        var waitingForFolder = 0
        var failed = 0
        for (item in queue) {
            when (item.state) {
                VoiceNoteState.TRANSCRIBING -> transcribing++
                VoiceNoteState.PENDING_TRANSCRIPTION -> when {
                    !networkAvailable -> waitingForNetwork++
                    item.lastError == null -> transcribing++
                    else -> Unit // waits out a provider error; see the class comment
                }
                VoiceNoteState.PENDING_WRITE ->
                    if (!folderAvailable || item.lastError != null) waitingForFolder++ else transcribing++
                VoiceNoteState.FAILED -> failed++
                VoiceNoteState.DONE -> Unit
            }
        }
        val base = ShepitStatus(
            state = ShepitState.READY,
            transcribingCount = transcribing,
            waitingForNetworkCount = waitingForNetwork,
            waitingForFolderCount = waitingForFolder,
            failedCount = failed,
        )
        if (CaptureRules.isActive(capture, nowMs)) {
            return when (capture) {
                is CaptureState.Recording -> base.copy(
                    state = ShepitState.RECORDING,
                    mode = capture.mode,
                    recordingElapsedMs = capture.elapsedMs(nowMs),
                    chronometerBaseMs = if (capture.paused) null else capture.chronometerBaseMs,
                    paused = capture.paused,
                )
                is CaptureState.Starting -> base.copy(state = ShepitState.RECORDING, mode = capture.mode, starting = true)
                CaptureState.Idle -> base // not reached: Idle is never active
            }
        }
        val savedNow = lastSaved?.takeIf { nowMs - it.atMs in 0L until SAVED_SHOWN_MS }
        return when {
            transcribing > 0 -> base.copy(state = ShepitState.TRANSCRIBING)
            savedNow != null -> base.copy(state = ShepitState.SAVED, savedFileName = savedNow.fileName, savedAtMs = savedNow.atMs)
            waitingForFolder > 0 -> base.copy(state = ShepitState.FOLDER_UNAVAILABLE)
            waitingForNetwork > 0 -> base.copy(state = ShepitState.WAITING_FOR_NETWORK)
            else -> base
        }
    }
}
