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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class NoteContentTest : FunSpec({

    val moscow = Instant.ofEpochMilli(CAPTURED_MILLIS).atZone(ZoneId.of("Europe/Moscow"))

    test("the file is the front matter, a blank line, the transcript and a final line break") {
        NoteContent.render("Купить молоко, then call Anna.", moscow) shouldBe
            "---\n" +
            "origin: voice\n" +
            "captured: 2026-12-21\n" +
            "created_at: 2026-12-21T09:30:05+03:00\n" +
            "---\n" +
            "\n" +
            "Купить молоко, then call Anna.\n"
    }

    test("UTC is written as +00:00, not Z") {
        val utc = Instant.ofEpochMilli(CAPTURED_MILLIS).atZone(ZoneId.of("UTC"))
        NoteContent.frontMatter(utc) shouldBe
            "---\norigin: voice\ncaptured: 2026-12-21\ncreated_at: 2026-12-21T06:30:05+00:00\n---\n"
    }

    test("a negative offset and a date that differs from UTC's") {
        val la = Instant.ofEpochMilli(CAPTURED_MILLIS).atZone(ZoneId.of("America/Los_Angeles"))
        NoteContent.frontMatter(la) shouldBe
            "---\norigin: voice\ncaptured: 2026-12-20\ncreated_at: 2026-12-20T22:30:05-08:00\n---\n"
    }

    test("a half-hour offset and fractions of a second") {
        val at = ZonedDateTime.of(2026, 7, 1, 8, 5, 3, 750_000_000, ZoneId.of("Asia/Kolkata"))
        NoteContent.frontMatter(at) shouldBe
            "---\norigin: voice\ncaptured: 2026-07-01\ncreated_at: 2026-07-01T08:05:03+05:30\n---\n"
    }

    test("line endings are LF only and surrounding space is trimmed") {
        val text = NoteContent.render("  first\r\nsecond\rthird\n\n", moscow)
        text shouldNotContain "\r"
        text.substringAfter("---\n\n") shouldBe "first\nsecond\nthird\n"
    }

    test("the bytes are UTF-8 with no byte order mark") {
        val bytes = NoteContent.bytes("ё", moscow)
        bytes[0] shouldBe '-'.code.toByte()
        bytes.toString(Charsets.UTF_8).endsWith("ё\n") shouldBe true
        bytes.size shouldBe NoteContent.render("ё", moscow).length + 1 // ё takes two bytes
    }
})
