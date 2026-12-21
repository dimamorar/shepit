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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The six states of docs/shepit/ui.md, from the capture service's state and the queue's. */
class ShepitStatusMapperTest {

    private val now = 1_000_000L

    private fun item(id: Long, state: VoiceNoteState, error: String? = null, fileName: String? = null) = VoiceNoteItem(
        id = id,
        audioPath = "/q/$id.wav",
        capturedAtMillis = id,
        zoneId = "UTC",
        state = state,
        transcript = if (state == VoiceNoteState.PENDING_WRITE || state == VoiceNoteState.DONE) "text" else null,
        fileName = fileName,
        lastError = error,
    )

    private fun map(
        capture: CaptureState = CaptureState.Idle,
        queue: List<VoiceNoteItem> = emptyList(),
        network: Boolean = true,
        folder: Boolean = true,
        saved: SavedNote? = null,
    ) = ShepitStatusMapper.map(capture, queue, network, folder, saved, now)

    @Test
    fun `nothing going on is ready`() {
        val status = map()
        assertEquals(ShepitState.READY, status.state)
        assertEquals(0, status.queuedCount)
        assertNull(status.mode)
    }

    @Test
    fun `a running recording is recording, with its clock`() {
        val rec = CaptureState.Recording(CaptureMode.NOTE, startedAtMs = now - 42_000L, accumulatedMs = 0L, paused = false, startedAtWallMillis = 5L)
        val status = map(capture = rec, queue = listOf(item(1, VoiceNoteState.PENDING_TRANSCRIPTION)), network = false)
        assertEquals(ShepitState.RECORDING, status.state)
        assertEquals(CaptureMode.NOTE, status.mode)
        assertEquals(42_000L, status.recordingElapsedMs)
        assertEquals(now - 42_000L, status.chronometerBaseMs)
        // The queue is still counted while recording.
        assertEquals(1, status.waitingForNetworkCount)
    }

    @Test
    fun `a paused recording has no running clock`() {
        val rec = CaptureState.Recording(CaptureMode.FIELD, startedAtMs = now - 1_000L, accumulatedMs = 7_000L, paused = true, startedAtWallMillis = 5L)
        val status = map(capture = rec)
        assertEquals(ShepitState.RECORDING, status.state)
        assertEquals(true, status.paused)
        assertNull(status.chronometerBaseMs)
        assertEquals(7_000L, status.recordingElapsedMs)
    }

    @Test
    fun `a starting recording already reads as recording, and an expired start does not`() {
        assertEquals(ShepitState.RECORDING, map(capture = CaptureState.Starting(CaptureMode.FIELD, now - 100L)).state)
        assertNull(map(capture = CaptureState.Starting(CaptureMode.FIELD, now - 100L)).chronometerBaseMs)
        assertTrue(map(capture = CaptureState.Starting(CaptureMode.FIELD, now - 100L)).starting)
        assertFalse(map(capture = CaptureState.Starting(CaptureMode.FIELD, now - CaptureRules.START_TIMEOUT_MS)).starting)
        assertEquals(
            ShepitState.READY,
            map(capture = CaptureState.Starting(CaptureMode.FIELD, now - CaptureRules.START_TIMEOUT_MS)).state,
        )
    }

    @Test
    fun `transcription in progress is transcribing`() {
        assertEquals(ShepitState.TRANSCRIBING, map(queue = listOf(item(1, VoiceNoteState.TRANSCRIBING))).state)
        // About to be sent: the network is up and nothing failed.
        assertEquals(ShepitState.TRANSCRIBING, map(queue = listOf(item(1, VoiceNoteState.PENDING_TRANSCRIPTION))).state)
        // Being written to a reachable folder.
        assertEquals(ShepitState.TRANSCRIBING, map(queue = listOf(item(1, VoiceNoteState.PENDING_WRITE))).state)
    }

    @Test
    fun `a note just written is saved, for a few seconds`() {
        val saved = SavedNote("2026-12-20-144200.md", now - 1_000L)
        val status = map(queue = listOf(item(1, VoiceNoteState.DONE, fileName = saved.fileName)), saved = saved)
        assertEquals(ShepitState.SAVED, status.state)
        assertEquals("2026-12-20-144200.md", status.savedFileName)
        assertEquals(now - 1_000L, status.savedAtMs)
        val old = SavedNote("a.md", now - ShepitStatusMapper.SAVED_SHOWN_MS)
        assertEquals(ShepitState.READY, map(saved = old).state)
    }

    @Test
    fun `no network with recordings waiting is waiting for network`() {
        val status = map(
            queue = listOf(item(1, VoiceNoteState.PENDING_TRANSCRIPTION), item(2, VoiceNoteState.PENDING_TRANSCRIPTION, error = "offline")),
            network = false,
        )
        assertEquals(ShepitState.WAITING_FOR_NETWORK, status.state)
        assertEquals(2, status.waitingForNetworkCount)
    }

    @Test
    fun `a transcript the folder cannot take is folder unavailable`() {
        val noFolder = map(queue = listOf(item(1, VoiceNoteState.PENDING_WRITE)), folder = false)
        assertEquals(ShepitState.FOLDER_UNAVAILABLE, noFolder.state)
        assertEquals(1, noFolder.waitingForFolderCount)
        val failedWrite = map(queue = listOf(item(1, VoiceNoteState.PENDING_WRITE, error = "gone")))
        assertEquals(ShepitState.FOLDER_UNAVAILABLE, failedWrite.state)
    }

    @Test
    fun `a provider error with the network up is none of the six`() {
        val status = map(queue = listOf(item(1, VoiceNoteState.PENDING_TRANSCRIPTION, error = "401")))
        assertEquals(ShepitState.READY, status.state)
        assertEquals(0, status.queuedCount)
    }

    @Test
    fun `failed items are counted but change no state`() {
        val status = map(queue = listOf(item(1, VoiceNoteState.FAILED, error = "format")))
        assertEquals(ShepitState.READY, status.state)
        assertEquals(1, status.failedCount)
    }

    @Test
    fun `priority is recording, transcribing, saved, folder, network`() {
        val rec = CaptureState.Recording(CaptureMode.NOTE, now, 0L, false, 0L)
        val busyQueue = listOf(
            item(1, VoiceNoteState.TRANSCRIBING),
            item(2, VoiceNoteState.PENDING_WRITE, error = "gone"),
            item(3, VoiceNoteState.PENDING_TRANSCRIPTION),
        )
        val saved = SavedNote("x.md", now)
        assertEquals(ShepitState.RECORDING, map(capture = rec, queue = busyQueue, saved = saved).state)
        assertEquals(ShepitState.TRANSCRIBING, map(queue = busyQueue, saved = saved).state)
        val noWork = listOf(item(2, VoiceNoteState.PENDING_WRITE, error = "gone"), item(3, VoiceNoteState.PENDING_TRANSCRIPTION))
        assertEquals(ShepitState.SAVED, map(queue = noWork, network = false, saved = saved).state)
        assertEquals(ShepitState.FOLDER_UNAVAILABLE, map(queue = noWork, network = false).state)
        assertEquals(
            ShepitState.WAITING_FOR_NETWORK,
            map(queue = listOf(item(3, VoiceNoteState.PENDING_TRANSCRIPTION)), network = false).state,
        )
    }

    @Test
    fun `every one of the six states is reachable`() {
        val reached = setOf(
            map().state,
            map(capture = CaptureState.Recording(CaptureMode.NOTE, now, 0L, false, 0L)).state,
            map(queue = listOf(item(1, VoiceNoteState.TRANSCRIBING))).state,
            map(saved = SavedNote("a.md", now)).state,
            map(queue = listOf(item(1, VoiceNoteState.PENDING_TRANSCRIPTION)), network = false).state,
            map(queue = listOf(item(1, VoiceNoteState.PENDING_WRITE)), folder = false).state,
        )
        assertEquals(ShepitState.entries.toSet(), reached)
    }
}
