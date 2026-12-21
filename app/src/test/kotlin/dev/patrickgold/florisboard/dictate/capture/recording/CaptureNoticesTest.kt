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

import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What each notification offers, per the mockup's section 08. */
class CaptureNoticesTest {

    @Test
    fun `the recording notice is ongoing, silent, timed, with save and cancel`() {
        val spec = CaptureNotices.recording(
            ShepitStatus(ShepitState.RECORDING, mode = CaptureMode.NOTE, chronometerBaseMs = 123L),
        )
        assertEquals(NoticeKind.RECORDING, spec.kind)
        assertEquals(CaptureChannel.RECORDING, spec.channel)
        assertEquals(listOf(NoticeAction.SAVE, NoticeAction.CANCEL), spec.actions)
        assertTrue(spec.ongoing)
        assertEquals(123L, spec.chronometerBaseMs)
        assertEquals(CaptureMode.NOTE, spec.mode)
        assertNull(spec.timeoutMs)
    }

    @Test
    fun `a paused or starting recording shows no running clock but keeps its actions`() {
        val spec = CaptureNotices.recording(ShepitStatus(ShepitState.RECORDING, mode = CaptureMode.FIELD, paused = true))
        assertNull(spec.chronometerBaseMs)
        assertTrue(spec.paused)
        assertEquals(listOf(NoticeAction.SAVE, NoticeAction.CANCEL), spec.actions)
    }

    @Test
    fun `transcribing is a bar without actions`() {
        val spec = CaptureNotices.status(ShepitStatus(ShepitState.TRANSCRIBING, transcribingCount = 1), lastRecordingMs = 42_000L)!!
        assertEquals(NoticeKind.TRANSCRIBING, spec.kind)
        assertEquals(CaptureChannel.PROGRESS, spec.channel)
        assertTrue(spec.indeterminateProgress)
        assertTrue(spec.actions.isEmpty())
        assertEquals(42_000L, spec.durationMs)
        // With several recordings, one recording's length would be wrong.
        assertNull(CaptureNotices.status(ShepitStatus(ShepitState.TRANSCRIBING, transcribingCount = 2), 42_000L)!!.durationMs)
    }

    @Test
    fun `waiting for the network is quiet and offers retry`() {
        val spec = CaptureNotices.status(ShepitStatus(ShepitState.WAITING_FOR_NETWORK, waitingForNetworkCount = 2), null)!!
        assertEquals(CaptureChannel.PROGRESS, spec.channel)
        assertEquals(listOf(NoticeAction.RETRY), spec.actions)
        assertEquals(2, spec.count)
    }

    @Test
    fun `folder unavailable is the one with sound and leads to the folder`() {
        val spec = CaptureNotices.status(ShepitStatus(ShepitState.FOLDER_UNAVAILABLE, waitingForFolderCount = 1), null)!!
        assertEquals(CaptureChannel.ATTENTION, spec.channel)
        assertEquals(listOf(NoticeAction.CHOOSE_FOLDER), spec.actions)
        assertEquals(1, spec.count)
    }

    @Test
    fun `ready, recording and saved have no status notice`() {
        assertNull(CaptureNotices.status(ShepitStatus(ShepitState.READY), null))
        assertNull(CaptureNotices.status(ShepitStatus(ShepitState.RECORDING), null))
        assertNull(CaptureNotices.status(ShepitStatus(ShepitState.SAVED, savedFileName = "a.md"), null))
    }

    @Test
    fun `saved and not saved remove themselves`() {
        val saved = CaptureNotices.saved("2026-12-20-144200.md")
        assertEquals(CaptureChannel.RESULT, saved.channel)
        assertEquals(CaptureNotices.RESULT_TIMEOUT_MS, saved.timeoutMs)
        assertEquals("2026-12-20-144200.md", saved.fileName)
        val notSaved = CaptureNotices.notSaved()
        assertEquals(NoticeKind.NOT_SAVED, notSaved.kind)
        assertEquals(CaptureNotices.RESULT_TIMEOUT_MS, notSaved.timeoutMs)
    }

    @Test
    fun `only the recording notice is ongoing`() {
        val statuses = listOf(
            ShepitStatus(ShepitState.TRANSCRIBING, transcribingCount = 1),
            ShepitStatus(ShepitState.WAITING_FOR_NETWORK, waitingForNetworkCount = 1),
            ShepitStatus(ShepitState.FOLDER_UNAVAILABLE, waitingForFolderCount = 1),
        )
        statuses.forEach { assertEquals(false, CaptureNotices.status(it, null)!!.ongoing) }
    }
}
