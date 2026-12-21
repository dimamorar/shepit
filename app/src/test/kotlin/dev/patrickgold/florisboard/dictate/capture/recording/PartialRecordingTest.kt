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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PartialRecordingTest {

    private val second = CaptureRules.PCM_BYTES_PER_SECOND

    @Test
    fun `the data length is everything after the header, in whole samples`() {
        assertNull(PartialRecording.dataLength(0L))
        assertNull(PartialRecording.dataLength(44L))
        assertEquals(2L, PartialRecording.dataLength(46L))
        assertEquals(2L, PartialRecording.dataLength(47L))
        assertEquals(second, PartialRecording.dataLength(44L + second))
    }

    @Test
    fun `a file is the dead session's audio only with a marker, a later write and a second of audio`() {
        val start = 1_000_000L
        assertTrue(PartialRecording.isLeftOver(start, 44L + second, start + 60_000L))
        assertFalse(PartialRecording.isLeftOver(null, 44L + second, start + 60_000L))
        // Written well before the session started: an older dictation's file.
        assertFalse(PartialRecording.isLeftOver(start, 44L + second, start - 60_000L))
        // Within the clock slack still counts.
        assertTrue(PartialRecording.isLeftOver(start, 44L + second, start - 1_000L))
        assertFalse(PartialRecording.isLeftOver(start, 44L + second - 2L, start + 1L))
    }

    @Test
    fun `a zero header needs writing, a RIFF header does not`() {
        assertTrue(PartialRecording.needsHeader(ByteArray(4)))
        assertTrue(PartialRecording.needsHeader(ByteArray(0)))
        assertFalse(PartialRecording.needsHeader("RIFF".toByteArray(Charsets.US_ASCII)))
    }

    // --- Staged files (review finding 10) -----------------------------------------------------------

    @Test
    fun `recovery removes a dead temporary copy whatever its size`() {
        assertEquals(StagedRecordings.Recovery.DELETE, StagedRecordings.recovery("a.wav.part", 10_000_000L))
    }

    @Test
    fun `recovery applies the too-short rule and keeps a real recording`() {
        val oneSecond = PartialRecording.HEADER_BYTES + CaptureRules.PCM_BYTES_PER_SECOND
        assertEquals(StagedRecordings.Recovery.DELETE, StagedRecordings.recovery("a.wav", oneSecond - 2L))
        assertEquals(StagedRecordings.Recovery.DELETE, StagedRecordings.recovery("a.wav", 0L))
        assertEquals(StagedRecordings.Recovery.QUEUE, StagedRecordings.recovery("a.wav", oneSecond))
        // An interrupted recording, claimed with a rename, keeps its .wav name and is queued.
        assertEquals(StagedRecordings.Recovery.QUEUE, StagedRecordings.recovery("3f2a.wav", 5L * oneSecond))
    }
}
