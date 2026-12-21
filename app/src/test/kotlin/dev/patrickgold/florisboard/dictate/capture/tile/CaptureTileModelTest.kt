/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.tile

import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode
import dev.patrickgold.florisboard.dictate.capture.recording.ShepitStatus
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class CaptureTileModelTest {

    private val now = 1_000_000L

    private fun inputs(
        status: ShepitStatus = ShepitStatus(ShepitState.READY),
        folderChosen: Boolean = true,
        hasMicrophone: Boolean = true,
        inCall: Boolean = false,
        otherDictation: Boolean = false,
    ) = TileInputs(status, folderChosen, hasMicrophone, inCall, otherDictation)

    private fun recording(elapsedMs: Long, paused: Boolean = false) = ShepitStatus(
        state = ShepitState.RECORDING,
        mode = CaptureMode.NOTE,
        recordingElapsedMs = elapsedMs,
        chronometerBaseMs = if (paused) null else now - elapsedMs,
        paused = paused,
    )

    private fun map(inputs: TileInputs) = CaptureTileModel.map(inputs, now)

    // Mockup 06, one test per tile cell.

    @Test
    fun `ready - inactive, still mark, New note`() {
        assertEquals(TileModel(TileState.INACTIVE, TileIcon.MARK, TileSubtitle.NewNote), map(inputs()))
    }

    @Test
    fun `recording - active, live mark, whole minutes`() {
        assertEquals(
            TileModel(TileState.ACTIVE, TileIcon.MARK_RECORDING, TileSubtitle.Recording(0)),
            map(inputs(recording(elapsedMs = 59_999L))),
        )
        assertEquals(TileSubtitle.Recording(1), map(inputs(recording(elapsedMs = 60_000L))).subtitle)
        assertEquals(TileSubtitle.Recording(1), map(inputs(recording(elapsedMs = 119_999L))).subtitle)
        assertEquals(TileSubtitle.Recording(12), map(inputs(recording(elapsedMs = 12 * 60_000L + 5_000L))).subtitle)
    }

    @Test
    fun `a starting recording is active with no time yet`() {
        val starting = ShepitStatus(state = ShepitState.RECORDING, mode = CaptureMode.NOTE)
        assertEquals(TileModel(TileState.ACTIVE, TileIcon.MARK_RECORDING, TileSubtitle.Recording(0)), map(inputs(starting)))
    }

    @Test
    fun `a paused recording keeps its minutes and says paused`() {
        val model = map(inputs(recording(elapsedMs = 3 * 60_000L, paused = true)))
        assertEquals(TileModel(TileState.ACTIVE, TileIcon.MARK_RECORDING, TileSubtitle.Paused(3)), model)
    }

    @Test
    fun `a recording wins over setup and a busy microphone, so a tap always stops it`() {
        val model = map(inputs(recording(60_000L), folderChosen = false, hasMicrophone = false, inCall = true, otherDictation = true))
        assertEquals(TileState.ACTIVE, model.state)
    }

    @Test
    fun `transcribing - inactive again, a new recording can start`() {
        val status = ShepitStatus(ShepitState.TRANSCRIBING, transcribingCount = 1)
        assertEquals(TileModel(TileState.INACTIVE, TileIcon.MARK, TileSubtitle.Transcribing), map(inputs(status)))
    }

    @Test
    fun `saved - inactive, Saved`() {
        val status = ShepitStatus(ShepitState.SAVED, savedFileName = "2026-12-20-101548.md")
        assertEquals(TileModel(TileState.INACTIVE, TileIcon.MARK, TileSubtitle.Saved), map(inputs(status)))
    }

    @Test
    fun `waiting for the network - inactive, the queue count`() {
        val status = ShepitStatus(ShepitState.WAITING_FOR_NETWORK, waitingForNetworkCount = 2)
        assertEquals(TileModel(TileState.INACTIVE, TileIcon.MARK, TileSubtitle.Queued(2)), map(inputs(status)))
    }

    @Test
    fun `folder unavailable - stays tappable, Folder needed`() {
        val status = ShepitStatus(ShepitState.FOLDER_UNAVAILABLE, waitingForFolderCount = 1)
        assertEquals(TileModel(TileState.INACTIVE, TileIcon.MARK, TileSubtitle.FolderNeeded), map(inputs(status)))
    }

    @Test
    fun `no folder saved - Folder needed, whatever the queue says`() {
        val status = ShepitStatus(ShepitState.WAITING_FOR_NETWORK, waitingForNetworkCount = 2)
        assertEquals(TileModel(TileState.INACTIVE, TileIcon.MARK, TileSubtitle.FolderNeeded), map(inputs(status, folderChosen = false)))
        assertEquals(TileSubtitle.FolderNeeded, map(inputs(folderChosen = false, hasMicrophone = false)).subtitle)
    }

    @Test
    fun `no microphone permission - Microphone needed`() {
        assertEquals(TileModel(TileState.INACTIVE, TileIcon.MARK, TileSubtitle.MicrophoneNeeded), map(inputs(hasMicrophone = false)))
    }

    @Test
    fun `unavailable - only while the microphone is held elsewhere`() {
        val busy = TileModel(TileState.UNAVAILABLE, TileIcon.MARK, TileSubtitle.MicrophoneBusy)
        assertEquals(busy, map(inputs(inCall = true)))
        assertEquals(busy, map(inputs(otherDictation = true)))
        assertEquals(busy, map(inputs(ShepitStatus(ShepitState.TRANSCRIBING, transcribingCount = 1), folderChosen = false, inCall = true)))
    }

    @Test
    fun `the elapsed time comes from the chronometer base while the clock runs`() {
        val status = recording(elapsedMs = 30_000L)
        assertEquals(30_000L, CaptureTileModel.elapsedMs(status, now))
        assertEquals(90_000L, CaptureTileModel.elapsedMs(status, now + 60_000L))
        assertEquals(TileSubtitle.Recording(1), CaptureTileModel.map(inputs(status), now + 60_000L).subtitle)
    }

    @Test
    fun `the tile is redrawn at the next whole minute, never per second`() {
        assertEquals(30_000L, CaptureTileModel.nextRefreshMs(recording(elapsedMs = 30_000L), now))
        assertEquals(60_000L, CaptureTileModel.nextRefreshMs(recording(elapsedMs = 60_000L), now))
        assertEquals(1L, CaptureTileModel.nextRefreshMs(recording(elapsedMs = 119_999L), now))
    }

    @Test
    fun `nothing to redraw when no clock runs`() {
        assertNull(CaptureTileModel.nextRefreshMs(ShepitStatus(ShepitState.READY), now))
        assertNull(CaptureTileModel.nextRefreshMs(recording(elapsedMs = 30_000L, paused = true), now))
        assertNull(CaptureTileModel.nextRefreshMs(ShepitStatus(state = ShepitState.RECORDING, mode = CaptureMode.NOTE), now))
    }

    @Test
    fun `the refresh key ignores the running minute but not the state, the queue or the folder`() {
        val key = CaptureTileModel.refreshKey(recording(10_000L), folderChosen = true)
        assertEquals(key, CaptureTileModel.refreshKey(recording(70_000L), folderChosen = true))
        assertNotEquals(key, CaptureTileModel.refreshKey(recording(10_000L, paused = true), folderChosen = true))
        assertNotEquals(key, CaptureTileModel.refreshKey(recording(10_000L), folderChosen = false))
        val queued = ShepitStatus(ShepitState.WAITING_FOR_NETWORK, waitingForNetworkCount = 1)
        assertNotEquals(
            CaptureTileModel.refreshKey(queued, folderChosen = true),
            CaptureTileModel.refreshKey(queued.copy(waitingForNetworkCount = 2), folderChosen = true),
        )
        assertNotEquals(key, CaptureTileModel.refreshKey(ShepitStatus(ShepitState.READY), folderChosen = true))
    }
}

class TileRowModelTest {

    @Test
    fun `the microphone comes first`() {
        val model = TileRowModel.of(hasMicrophone = false, tileAdded = true, canRequestAdd = true)
        assertEquals(TileRowModel(TileRowModel.Subtitle.MICROPHONE, TileRowModel.Action.ALLOW_MICROPHONE, needsAction = true), model)
    }

    @Test
    fun `an added tile shows the chip`() {
        assertEquals(
            TileRowModel(TileRowModel.Subtitle.LOCK_SCREEN, TileRowModel.Action.ADDED, needsAction = false),
            TileRowModel.of(hasMicrophone = true, tileAdded = true, canRequestAdd = false),
        )
    }

    @Test
    fun `Add opens the system dialog where it exists`() {
        assertEquals(
            TileRowModel(TileRowModel.Subtitle.LOCK_SCREEN, TileRowModel.Action.ADD, needsAction = false),
            TileRowModel.of(hasMicrophone = true, tileAdded = false, canRequestAdd = true),
        )
    }

    @Test
    fun `before API 33 the row says how to add it by hand`() {
        assertEquals(
            TileRowModel(TileRowModel.Subtitle.HOW_TO_ADD, TileRowModel.Action.NONE, needsAction = false),
            TileRowModel.of(hasMicrophone = true, tileAdded = false, canRequestAdd = false),
        )
    }
}
