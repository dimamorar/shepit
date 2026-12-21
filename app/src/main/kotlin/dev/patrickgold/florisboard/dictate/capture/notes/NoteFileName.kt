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
 * The name of a voice note: `YYYY-MM-DD-HHmmss.md` in the local time the note was captured, with `-2`,
 * `-3` and so on appended when that name is already taken (spec, Module C).
 */
object NoteFileName {

    const val EXTENSION = ".md"

    private val BASE = DateTimeFormatter.ofPattern("uuuu-MM-dd-HHmmss", Locale.ROOT)

    /** The name without a collision suffix or extension, such as `2026-12-21-093005`. */
    fun base(capturedAt: ZonedDateTime): String = BASE.format(capturedAt)

    /** The [attempt]th candidate: the plain name first, then `-2`, `-3`, and so on. */
    fun candidate(capturedAt: ZonedDateTime, attempt: Int): String {
        require(attempt >= 1) { "attempt starts at 1" }
        val suffix = if (attempt == 1) "" else "-$attempt"
        return base(capturedAt) + suffix + EXTENSION
    }

    /** The first candidate [isTaken] says is free. */
    fun pick(capturedAt: ZonedDateTime, isTaken: (String) -> Boolean): String {
        var attempt = 1
        while (true) {
            val name = candidate(capturedAt, attempt)
            if (!isTaken(name)) return name
            attempt++
        }
    }
}
