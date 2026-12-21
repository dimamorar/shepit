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
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe

class RecentNotesTest : FunSpec({

    fun note(n: Int) = RecentNote(
        queueItemId = n.toLong(),
        fileName = "note-$n.md",
        text = "text $n",
        capturedAtMillis = CAPTURED_MILLIS + n * 1000L,
        zoneId = ZONE,
    )

    test("at most 20 recent notes are kept, the newest ones") {
        val table = MemoryRecentTable()
        val recent = RecentNotes(table)
        for (n in 1..25) recent.add(note(n))
        table.rows.size shouldBe RecentNotes.MAX
        RecentNotes.MAX shouldBe 20
        table.rows.map { it.text }.toSet() shouldBe (6..25).map { "text $it" }.toSet()
    }

    test("fewer than 20 are all kept") {
        val table = MemoryRecentTable()
        val recent = RecentNotes(table)
        for (n in 1..3) recent.add(note(n))
        table.rows.map { it.fileName } shouldContainExactly listOf("note-1.md", "note-2.md", "note-3.md")
    }

    test("a note written late but captured early is the one that goes when the list is full") {
        val table = MemoryRecentTable()
        val recent = RecentNotes(table)
        for (n in 2..21) recent.add(note(n))
        recent.add(note(1)) // queued offline for a long time
        table.rows.size shouldBe 20
        table.rows.none { it.fileName == "note-1.md" } shouldBe true
    }

    test("the processor keeps at most 20 recent notes across many written notes") {
        val items = (1L..30L).map { queued(it) }
        val queue = MemoryQueue(*items.toTypedArray())
        val table = MemoryRecentTable()
        val processor = VoiceNoteProcessor(
            queue = queue,
            transcriber = { path -> TranscriptionOutcome.Text("text of $path") },
            writer = NoteWriter { MemoryNoteFolder() },
            audio = MemoryAudio(*items.map { it.audioPath }.toTypedArray()),
            recentNotes = RecentNotes(table),
        )
        processor.runOnce()
        table.rows.size shouldBe 20
        table.rows.map { it.queueItemId }.toSet() shouldBe (11L..30L).toSet()
    }
})
