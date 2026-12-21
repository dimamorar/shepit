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

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The text of a voice note file, exactly as spec.md "Module C" shows it: YAML front matter, a blank
 * line, the transcript, and a final line break. UTF-8, LF line endings only.
 */
object NoteContent {

    private val DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT)

    // `xxx` writes the offset as +HH:MM, and +00:00 rather than Z for UTC, as the spec asks.
    private val TIMESTAMP = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssxxx", Locale.ROOT)

    fun frontMatter(capturedAt: ZonedDateTime): String = buildString {
        append("---\n")
        append("origin: voice\n")
        append("captured: ").append(DATE.format(capturedAt)).append('\n')
        append("created_at: ").append(TIMESTAMP.format(capturedAt)).append('\n')
        append("---\n")
    }

    /** The whole file as text. */
    fun render(transcript: String, capturedAt: ZonedDateTime): String =
        frontMatter(capturedAt) + "\n" + normalize(transcript) + "\n"

    /** The whole file as the bytes that go to disk. */
    fun bytes(transcript: String, capturedAt: ZonedDateTime): ByteArray =
        render(transcript, capturedAt).toByteArray(Charsets.UTF_8)

    /** CR LF and lone CR become LF; surrounding blank space goes. */
    fun normalize(transcript: String): String =
        transcript.replace("\r\n", "\n").replace('\r', '\n').trim()
}
