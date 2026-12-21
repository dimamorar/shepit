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
 * A recording whose process died mid-way (spec, "No audio is lost").
 *
 * Upstream's recorder streams PCM into a WAV file behind a 44-byte placeholder header that it patches with
 * the real sizes only when it stops. A process that dies first leaves a file whose audio is all there but
 * whose header is zeros. Rewriting the header from the file's length makes it a valid WAV again; that is the
 * whole repair, and it is cheap, so the recording is kept and queued as a note.
 */
object PartialRecording {

    /** Upstream's `AudioWav.HEADER_SIZE`. */
    const val HEADER_BYTES = 44L

    /** Allowance between the session marker's clock and the file's last-modified time. */
    const val CLOCK_SLACK_MS = 5_000L

    /** The largest data length a WAV header can state. */
    private const val MAX_DATA_BYTES = Int.MAX_VALUE.toLong() - 36L

    /**
     * Whether the recorder's file is the audio of the session that was running when the process died:
     * there was such a session ([sessionStartedAtWallMillis] is its marker), the file was written after it
     * started, and it holds at least one second of audio past the header.
     */
    fun isLeftOver(sessionStartedAtWallMillis: Long?, fileLength: Long, fileLastModifiedMillis: Long): Boolean {
        if (sessionStartedAtWallMillis == null) return false
        if (fileLastModifiedMillis + CLOCK_SLACK_MS < sessionStartedAtWallMillis) return false
        val data = dataLength(fileLength) ?: return false
        return !CaptureRules.isTooShort(data)
    }

    /**
     * The data length the repaired header states: everything after the header, in whole 16-bit samples, at
     * most what a WAV header can hold. Null when there is no audio at all.
     */
    fun dataLength(fileLength: Long): Long? {
        val data = fileLength - HEADER_BYTES
        if (data <= 0L) return null
        val whole = data - data % 2L
        return whole.coerceAtMost(MAX_DATA_BYTES - MAX_DATA_BYTES % 2L).takeIf { it > 0L }
    }

    /** Whether a file that starts with [firstBytes] still lacks its header: upstream writes zeros there first. */
    fun needsHeader(firstBytes: ByteArray): Boolean {
        if (firstBytes.size < 4) return true
        return !(firstBytes[0] == 'R'.code.toByte() && firstBytes[1] == 'I'.code.toByte() &&
            firstBytes[2] == 'F'.code.toByte() && firstBytes[3] == 'F'.code.toByte())
    }
}

/**
 * The staging folder between upstream's recorder and the queue (`filesDir/shepit_capture/`). A recording is
 * moved there with a rename; only when a rename is impossible is it copied, into a [TEMP_SUFFIX] file that is
 * renamed once complete. So a crash in the middle of a copy leaves a temporary file, never a short `.wav`
 * that looks finished.
 */
object StagedRecordings {

    const val TEMP_SUFFIX = ".part"

    enum class Recovery {
        /** A finished recording: queue it. */
        QUEUE,

        /** A dead copy, or under a second of audio (spec, edge case 3): remove it. */
        DELETE,
    }

    /** What recovery does with a staged file named [name] of [length] bytes, after its header is repaired. */
    fun recovery(name: String, length: Long): Recovery = when {
        name.endsWith(TEMP_SUFFIX) -> Recovery.DELETE
        CaptureRules.isTooShort(length - PartialRecording.HEADER_BYTES) -> Recovery.DELETE
        else -> Recovery.QUEUE
    }
}
