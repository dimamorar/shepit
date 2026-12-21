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
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class NoteFileNameTest : FunSpec({

    val instant = Instant.ofEpochMilli(CAPTURED_MILLIS)

    test("the name is the local date and time, to the second, with .md") {
        val at = ZonedDateTime.of(2026, 12, 21, 9, 30, 5, 999_000_000, ZoneId.of("Europe/Moscow"))
        NoteFileName.pick(at) { false } shouldBe "2026-12-21-093005.md"
    }

    test("the name follows the zone the note was captured in, not UTC") {
        NoteFileName.base(instant.atZone(ZoneId.of("Europe/Moscow"))) shouldBe "2026-12-21-093005"
        NoteFileName.base(instant.atZone(ZoneId.of("UTC"))) shouldBe "2026-12-21-063005"
        NoteFileName.base(instant.atZone(ZoneId.of("America/Los_Angeles"))) shouldBe "2026-12-20-223005"
    }

    test("hours are 24-hour and every field is zero-padded") {
        val at = ZonedDateTime.of(2027, 1, 2, 23, 4, 9, 0, ZoneId.of("UTC"))
        NoteFileName.base(at) shouldBe "2027-01-02-230409"
    }

    test("a taken name gets -2, then -3, and so on") {
        val at = instant.atZone(ZoneId.of("Europe/Moscow"))
        val taken = mutableSetOf<String>()
        repeat(4) { taken += NoteFileName.pick(at) { it in taken } }
        taken.toList() shouldBe listOf(
            "2026-12-21-093005.md",
            "2026-12-21-093005-2.md",
            "2026-12-21-093005-3.md",
            "2026-12-21-093005-4.md",
        )
    }

    test("a gap in the taken names is filled from the lowest free suffix") {
        val at = instant.atZone(ZoneId.of("Europe/Moscow"))
        val taken = setOf("2026-12-21-093005.md", "2026-12-21-093005-3.md")
        NoteFileName.pick(at) { it in taken } shouldBe "2026-12-21-093005-2.md"
    }
})
