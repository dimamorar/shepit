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

class NoteWriterTest : FunSpec({

    val at = Instant.ofEpochMilli(CAPTURED_MILLIS).atZone(ZoneId.of("Europe/Moscow"))

    test("a note is created under its own name with the rendered content") {
        val folder = MemoryNoteFolder()
        NoteWriter { folder }.write("Hello", at) shouldBe NoteWriteResult.Written("2026-12-21-093005.md")
        folder.text("2026-12-21-093005.md") shouldBe NoteContent.render("Hello", at)
    }

    test("an existing file is never overwritten: the note takes the next free name and the old file stays as it was") {
        val folder = MemoryNoteFolder(
            mapOf(
                "2026-12-21-093005.md" to "the owner's own note",
                "2026-12-21-093005-2.MD" to "another one, upper-case extension",
            )
        )
        NoteWriter { folder }.write("New", at) shouldBe NoteWriteResult.Written("2026-12-21-093005-3.md")
        folder.text("2026-12-21-093005.md") shouldBe "the owner's own note"
        folder.text("2026-12-21-093005-2.MD") shouldBe "another one, upper-case extension"
        folder.files.size shouldBe 3
    }

    test("two notes in the same second both land") {
        val folder = MemoryNoteFolder()
        val writer = NoteWriter { folder }
        writer.write("one", at) shouldBe NoteWriteResult.Written("2026-12-21-093005.md")
        writer.write("two", at) shouldBe NoteWriteResult.Written("2026-12-21-093005-2.md")
        folder.text("2026-12-21-093005.md") shouldBe NoteContent.render("one", at)
    }

    test("no folder chosen is a failure, not a crash") {
        NoteWriter { null }.write("Hello", at) shouldBe NoteWriteResult.Failed(NoteWriter.NO_FOLDER)
    }

    test("a folder error comes back verbatim") {
        val folder = MemoryNoteFolder().apply { failWith = SecurityException("Permission Denial: no access to tree") }
        NoteWriter { folder }.write("Hello", at) shouldBe
            NoteWriteResult.Failed("Permission Denial: no access to tree")
    }

    test("a folder that cannot be opened at all is a failure too") {
        NoteWriter { throw IllegalArgumentException("Invalid URI") }.write("Hello", at) shouldBe
            NoteWriteResult.Failed("Invalid URI")
    }
})
