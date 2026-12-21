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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class QueueEventsTest {

    private fun item(id: Long, state: VoiceNoteState, transcript: String? = null, fileName: String? = null) =
        VoiceNoteItem(id, "/q/$id.wav", id, "UTC", state, transcript, fileName)

    @Test
    fun `the first emission is history, not news`() {
        val result = QueueEvents.diff(null, listOf(item(1, VoiceNoteState.DONE, "t", "a.md")))
        assertTrue(result.events.isEmpty())
        assertEquals(setOf(1L), result.knownDone)
    }

    @Test
    fun `an item that turned done with a file is saved`() {
        val result = QueueEvents.diff(emptySet(), listOf(item(2, VoiceNoteState.DONE, "t", "b.md"), item(3, VoiceNoteState.TRANSCRIBING)))
        assertEquals(listOf<QueueEvent>(QueueEvent.Saved("b.md")), result.events)
        assertEquals(setOf(2L), result.knownDone)
    }

    @Test
    fun `an item done without words is not saved`() {
        val result = QueueEvents.diff(emptySet(), listOf(item(4, VoiceNoteState.DONE, "")))
        assertEquals(listOf<QueueEvent>(QueueEvent.NothingSaid), result.events)
    }

    @Test
    fun `an item already known done says nothing again`() {
        val result = QueueEvents.diff(setOf(5L), listOf(item(5, VoiceNoteState.DONE, "t", "c.md")))
        assertTrue(result.events.isEmpty())
    }
}
