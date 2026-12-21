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
import kotlin.test.assertFalse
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

    // --- Slots, alerts, timestamps and taps (review findings 6, 7, 9) ---------------------------------

    @Test
    fun `folder unavailable has a slot of its own, apart from the quiet status notices`() {
        assertEquals(NoticeSlot.STATUS, CaptureNotices.slot(NoticeKind.TRANSCRIBING))
        assertEquals(NoticeSlot.STATUS, CaptureNotices.slot(NoticeKind.WAITING_FOR_NETWORK))
        assertEquals(NoticeSlot.ATTENTION, CaptureNotices.slot(NoticeKind.FOLDER_UNAVAILABLE))
        assertEquals(NoticeSlot.RESULT, CaptureNotices.slot(NoticeKind.SAVED))
        assertEquals(NoticeSlot.LIMIT, CaptureNotices.slot(NoticeKind.LIMIT_REACHED))
        assertEquals(NoticeSlot.RECORDING, CaptureNotices.slot(NoticeKind.RECORDING))
    }

    @Test
    fun `moving from transcribing to folder unavailable posts a new notification and clears the old one`() {
        val transcribing = CaptureNotices.status(ShepitStatus(ShepitState.TRANSCRIBING, transcribingCount = 1), null)
        val folder = CaptureNotices.status(ShepitStatus(ShepitState.FOLDER_UNAVAILABLE, waitingForFolderCount = 1), null)
        val update = CaptureNotices.statusUpdate(transcribing, folder)!!
        assertEquals(NoticeSlot.STATUS, update.cancel)
        assertEquals(folder, update.post)
    }

    @Test
    fun `a refresh of folder unavailable is an update in place, and the same state is nothing`() {
        val one = CaptureNotices.status(ShepitStatus(ShepitState.FOLDER_UNAVAILABLE, waitingForFolderCount = 1), null)
        val two = CaptureNotices.status(ShepitStatus(ShepitState.FOLDER_UNAVAILABLE, waitingForFolderCount = 2), null)
        val update = CaptureNotices.statusUpdate(one, two)!!
        assertNull(update.cancel)
        assertEquals(two, update.post)
        assertNull(CaptureNotices.statusUpdate(two, two))
    }

    @Test
    fun `a status that ends clears its slot and posts nothing`() {
        val network = CaptureNotices.status(ShepitStatus(ShepitState.WAITING_FOR_NETWORK, waitingForNetworkCount = 1), null)
        val update = CaptureNotices.statusUpdate(network, null)!!
        assertEquals(NoticeSlot.STATUS, update.cancel)
        assertNull(update.post)
        // A first status from nothing: a fresh post, nothing to clear.
        val first = CaptureNotices.statusUpdate(null, network)!!
        assertNull(first.cancel)
        assertEquals(network, first.post)
        // Nothing before and nothing now: no update, so a user with an empty queue sees nothing.
        assertNull(CaptureNotices.statusUpdate(null, null))
    }

    @Test
    fun `every notice but the recording shows the system timestamp`() {
        assertFalse(CaptureNotices.showsTime(CaptureNotices.recording(ShepitStatus(ShepitState.RECORDING))))
        assertTrue(CaptureNotices.showsTime(CaptureNotices.saved("a.md")))
        assertTrue(CaptureNotices.showsTime(CaptureNotices.notSaved()))
        assertTrue(CaptureNotices.showsTime(CaptureNotices.limitReached()))
        assertTrue(CaptureNotices.showsTime(CaptureNotices.status(ShepitStatus(ShepitState.TRANSCRIBING, transcribingCount = 1), null)!!))
    }

    @Test
    fun `queue notices open the queue and folder unavailable opens the section`() {
        assertEquals(NoticeTarget.QUEUE, CaptureNotices.status(ShepitStatus(ShepitState.TRANSCRIBING, transcribingCount = 1), null)!!.opens)
        assertEquals(NoticeTarget.QUEUE, CaptureNotices.status(ShepitStatus(ShepitState.WAITING_FOR_NETWORK, waitingForNetworkCount = 1), null)!!.opens)
        assertEquals(NoticeTarget.SECTION, CaptureNotices.status(ShepitStatus(ShepitState.FOLDER_UNAVAILABLE, waitingForFolderCount = 1), null)!!.opens)
        assertNull(CaptureNotices.recording(ShepitStatus(ShepitState.RECORDING)).opens)
    }

    @Test
    fun `the safety limit leaves a silent notice that stays until it is opened`() {
        val spec = CaptureNotices.limitReached()
        assertEquals(NoticeKind.LIMIT_REACHED, spec.kind)
        assertEquals(CaptureChannel.RESULT, spec.channel)
        assertNull(spec.timeoutMs)
        assertFalse(spec.ongoing)
        assertEquals(NoticeTarget.QUEUE, spec.opens)
    }
}
