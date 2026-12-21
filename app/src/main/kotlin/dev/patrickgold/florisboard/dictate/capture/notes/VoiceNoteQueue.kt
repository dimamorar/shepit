/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.notes

import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Where a queued recording is on its way to a note (spec, Module C):
 * [PENDING_TRANSCRIPTION] → [TRANSCRIBING] → [PENDING_WRITE] → [DONE], or [FAILED].
 */
enum class VoiceNoteState {
    /** The audio is stored and waits for the provider. Also where a failed attempt that may be retried goes back to. */
    PENDING_TRANSCRIPTION,

    /** A request is out. Found at the start of a run, it is left over from a run that died, and is redone. */
    TRANSCRIBING,

    /** The text is in and waits for the folder. A retry writes it without asking the provider again. */
    PENDING_WRITE,

    /** The note is written, or nothing was said. The audio is gone. */
    DONE,

    /** Needs the user: the audio is missing, or the provider refuses this audio for good. The audio stays. */
    FAILED;

    /** Whether a queue run has work to do on an item in this state. */
    val isActionable: Boolean
        get() = this == PENDING_TRANSCRIPTION || this == TRANSCRIBING || this == PENDING_WRITE
}

/**
 * One queued recording.
 *
 * [capturedAtMillis] and [zoneId] together are the local time the note is named and dated by, kept as
 * they were when the recording was made, so a note written later in another time zone keeps its own.
 */
data class VoiceNoteItem(
    val id: Long,
    val audioPath: String,
    val capturedAtMillis: Long,
    val zoneId: String,
    val state: VoiceNoteState = VoiceNoteState.PENDING_TRANSCRIPTION,
    /** The transcript, from [VoiceNoteState.PENDING_WRITE] on. Empty for a recording in which nothing was said. */
    val transcript: String? = null,
    /** The name of the written note, once [VoiceNoteState.DONE]. */
    val fileName: String? = null,
    /** The last error, verbatim as the provider or the folder gave it. */
    val lastError: String? = null,
    /** How many times the provider was asked. */
    val transcriptionAttempts: Int = 0,
) {
    val capturedAt: ZonedDateTime
        get() = Instant.ofEpochMilli(capturedAtMillis).atZone(zone())

    private fun zone(): ZoneId = try {
        ZoneId.of(zoneId)
    } catch (e: DateTimeException) {
        ZoneId.systemDefault()
    }
}

/**
 * Every legal step of a [VoiceNoteItem]. Each function checks the state it starts from and throws
 * [IllegalStateException] on a step the queue does not allow.
 */
object VoiceNoteTransitions {

    fun startTranscription(item: VoiceNoteItem): VoiceNoteItem {
        check(item.state == VoiceNoteState.PENDING_TRANSCRIPTION || item.state == VoiceNoteState.TRANSCRIBING) {
            "Cannot transcribe an item in ${item.state}"
        }
        return item.copy(state = VoiceNoteState.TRANSCRIBING, transcriptionAttempts = item.transcriptionAttempts + 1)
    }

    fun transcribed(item: VoiceNoteItem, text: String): VoiceNoteItem {
        requireState(item, VoiceNoteState.TRANSCRIBING)
        return item.copy(state = VoiceNoteState.PENDING_WRITE, transcript = text, lastError = null)
    }

    /** An empty transcript: no file, and the audio may go (spec, edge case 3). */
    fun nothingSaid(item: VoiceNoteItem): VoiceNoteItem {
        requireState(item, VoiceNoteState.TRANSCRIBING)
        return item.copy(state = VoiceNoteState.DONE, transcript = "", lastError = null)
    }

    /**
     * A failed request. A [permanent] failure needs the user and goes to [VoiceNoteState.FAILED]; any
     * other goes back to wait for the next retry.
     */
    fun transcriptionFailed(item: VoiceNoteItem, error: String, permanent: Boolean): VoiceNoteItem {
        requireState(item, VoiceNoteState.TRANSCRIBING)
        val next = if (permanent) VoiceNoteState.FAILED else VoiceNoteState.PENDING_TRANSCRIPTION
        return item.copy(state = next, lastError = error)
    }

    /** The run was stopped while the request was out: the item waits again, nothing is lost. */
    fun interrupted(item: VoiceNoteItem): VoiceNoteItem {
        requireState(item, VoiceNoteState.TRANSCRIBING)
        return item.copy(state = VoiceNoteState.PENDING_TRANSCRIPTION)
    }

    fun audioMissing(item: VoiceNoteItem, error: String): VoiceNoteItem {
        check(item.state == VoiceNoteState.PENDING_TRANSCRIPTION || item.state == VoiceNoteState.TRANSCRIBING) {
            "Audio is only needed before transcription, not in ${item.state}"
        }
        return item.copy(state = VoiceNoteState.FAILED, lastError = error)
    }

    fun written(item: VoiceNoteItem, fileName: String): VoiceNoteItem {
        requireState(item, VoiceNoteState.PENDING_WRITE)
        return item.copy(state = VoiceNoteState.DONE, fileName = fileName, lastError = null)
    }

    /** The folder could not take the note: the text stays, so the retry does not pay for it again. */
    fun writeFailed(item: VoiceNoteItem, error: String): VoiceNoteItem {
        requireState(item, VoiceNoteState.PENDING_WRITE)
        return item.copy(lastError = error)
    }

    /**
     * "Retry now" on a failed item: back to the step it failed at. A transcript, if there is one, is kept.
     * Any other state is returned unchanged.
     */
    fun retry(item: VoiceNoteItem): VoiceNoteItem {
        if (item.state != VoiceNoteState.FAILED) return item
        val next = if (item.transcript != null) VoiceNoteState.PENDING_WRITE else VoiceNoteState.PENDING_TRANSCRIPTION
        return item.copy(state = next)
    }

    private fun requireState(item: VoiceNoteItem, expected: VoiceNoteState) {
        check(item.state == expected) { "Expected ${expected}, the item is in ${item.state}" }
    }
}
