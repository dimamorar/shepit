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

import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteProcessor.Outcome
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState.DONE
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState.FAILED
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState.PENDING_TRANSCRIPTION
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState.PENDING_WRITE
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState.TRANSCRIBING
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException
import java.io.IOException

class VoiceNoteProcessorTest : FunSpec({

    class Rig(
        transcriber: VoiceNoteTranscriber,
        vararg items: VoiceNoteItem,
    ) {
        val queue = MemoryQueue(*items)
        val audio = MemoryAudio(*items.map { it.audioPath }.toTypedArray())
        val folder = MemoryNoteFolder()
        var folderChosen = true
        val recent = MemoryRecentTable()
        val transactor = MemoryTransactor(queue, recent)
        val processor = VoiceNoteProcessor(
            queue = queue,
            transcriber = transcriber,
            writer = NoteWriter { if (folderChosen) folder else null },
            audio = audio,
            recentNotes = RecentNotes(recent),
            transactor = transactor,
        )
    }

    test("a recording becomes a note, a recent note, and only then loses its audio") {
        val item = queued(1, millis = CAPTURED_MILLIS)
        val order = mutableListOf<String>()
        val folder = object : NoteFolder {
            val inner = MemoryNoteFolder()
            override fun names() = inner.names()
            override fun createNew(name: String, bytes: ByteArray): String {
                order += "write"
                return inner.createNew(name, bytes)
            }
        }
        val audio = object : AudioFiles {
            val inner = MemoryAudio(item.audioPath)
            override fun exists(path: String) = inner.exists(path)
            override fun delete(path: String) {
                order += "delete audio"
                inner.delete(path)
            }
        }
        val queue = MemoryQueue(item)
        val recent = MemoryRecentTable()
        val processor = VoiceNoteProcessor(
            queue, ScriptedTranscriber(TranscriptionOutcome.Text("  Привет, world  ")), NoteWriter { folder }, audio, RecentNotes(recent),
        )

        processor.runOnce().outcomes shouldBe mapOf(1L to Outcome.WRITTEN)

        queue.history.getValue(1L) shouldContainExactly listOf(TRANSCRIBING, PENDING_WRITE, DONE)
        queue[1L].fileName shouldBe "2026-12-21-093005.md"
        queue[1L].transcript shouldBe "Привет, world"
        folder.inner.text("2026-12-21-093005.md") shouldBe NoteContent.render("Привет, world", item.capturedAt)
        order shouldContainExactly listOf("write", "delete audio")
        recent.rows.map { it.text } shouldContainExactly listOf("Привет, world")
        recent.rows.single().fileName shouldBe "2026-12-21-093005.md"
    }

    test("a write that fails keeps the text in PENDING_WRITE, and the retry writes it without transcribing again") {
        val transcriber = ScriptedTranscriber(TranscriptionOutcome.Text("paid for once"))
        val rig = Rig(transcriber, queued(1, millis = CAPTURED_MILLIS))
        rig.folder.failWith = SecurityException("Permission Denial: the folder was revoked")

        val first = rig.processor.runOnce()
        first.outcomes shouldBe mapOf(1L to Outcome.RETRY)
        first.needsRetry shouldBe true
        rig.queue[1L].state shouldBe PENDING_WRITE
        rig.queue[1L].transcript shouldBe "paid for once"
        rig.queue[1L].lastError shouldBe "Permission Denial: the folder was revoked"
        rig.audio.present shouldBe setOf("/queue/1.wav") // the audio stays until the note is written
        rig.recent.rows.shouldBeEmpty()
        transcriber.calls shouldBe 1

        rig.folder.failWith = null
        val second = rig.processor.runOnce()
        second.outcomes shouldBe mapOf(1L to Outcome.WRITTEN)
        second.needsRetry shouldBe false
        transcriber.calls shouldBe 1 // the provider was not asked again
        rig.queue[1L].state shouldBe DONE
        rig.queue[1L].lastError shouldBe null
        rig.folder.text("2026-12-21-093005.md") shouldBe NoteContent.render("paid for once", rig.queue[1L].capturedAt)
        rig.audio.present.shouldBeEmpty()
    }

    test("no folder chosen yet is a write failure the queue waits out") {
        val transcriber = ScriptedTranscriber(TranscriptionOutcome.Text("waits for a folder"))
        val rig = Rig(transcriber, queued(1)).apply { folderChosen = false }
        rig.processor.runOnce().needsRetry shouldBe true
        rig.queue[1L].state shouldBe PENDING_WRITE
        rig.queue[1L].lastError shouldBe NoteWriter.NO_FOLDER

        rig.folderChosen = true
        rig.processor.runOnce().outcomes shouldBe mapOf(1L to Outcome.WRITTEN)
        transcriber.calls shouldBe 1
    }

    test("a provider error leaves the audio queued for a retry and records the error as it came") {
        val transcriber = ScriptedTranscriber(
            TranscriptionOutcome.Failed("Unable to resolve host \"openrouter.ai\""),
            TranscriptionOutcome.Text("second time lucky"),
        )
        val rig = Rig(transcriber, queued(1))

        rig.processor.runOnce().needsRetry shouldBe true
        rig.queue[1L].state shouldBe PENDING_TRANSCRIPTION
        rig.queue[1L].lastError shouldBe "Unable to resolve host \"openrouter.ai\""
        rig.audio.present shouldBe setOf("/queue/1.wav")
        rig.folder.files.size shouldBe 0

        rig.processor.runOnce().outcomes shouldBe mapOf(1L to Outcome.WRITTEN)
        rig.queue[1L].transcriptionAttempts shouldBe 2
        rig.audio.present.shouldBeEmpty()
    }

    test("an exception from the transcriber counts as a retryable failure") {
        val rig = Rig({ throw IOException("timeout") }, queued(1))
        rig.processor.runOnce().outcomes shouldBe mapOf(1L to Outcome.RETRY)
        rig.queue[1L].state shouldBe PENDING_TRANSCRIPTION
        rig.queue[1L].lastError shouldBe "timeout"
    }

    test("a permanent refusal is FAILED, keeps the audio and is not retried") {
        val rig = Rig(ScriptedTranscriber(TranscriptionOutcome.Failed("Invalid file format", permanent = true)), queued(1))
        val result = rig.processor.runOnce()
        result.outcomes shouldBe mapOf(1L to Outcome.FAILED)
        result.needsRetry shouldBe false
        rig.queue[1L].state shouldBe FAILED
        rig.queue[1L].lastError shouldBe "Invalid file format"
        rig.audio.present shouldBe setOf("/queue/1.wav")
    }

    test("nothing said: no file, and the audio goes") {
        for (answer in listOf(TranscriptionOutcome.NothingSaid, TranscriptionOutcome.Text("  \n "))) {
            val rig = Rig(ScriptedTranscriber(answer), queued(1))
            rig.processor.runOnce().outcomes shouldBe mapOf(1L to Outcome.NOTHING_SAID)
            rig.queue[1L].state shouldBe DONE
            rig.folder.files.size shouldBe 0
            rig.audio.present.shouldBeEmpty()
            rig.recent.rows.shouldBeEmpty()
        }
    }

    test("missing audio is FAILED without calling the provider") {
        val transcriber = ScriptedTranscriber()
        val rig = Rig(transcriber, queued(1))
        rig.audio.present.clear()
        rig.processor.runOnce().outcomes shouldBe mapOf(1L to Outcome.FAILED)
        rig.queue[1L].state shouldBe FAILED
        rig.queue[1L].lastError shouldBe VoiceNoteProcessor.AUDIO_MISSING
        transcriber.calls shouldBe 0
    }

    test("an item left TRANSCRIBING by a dead run is transcribed again") {
        val rig = Rig(ScriptedTranscriber(TranscriptionOutcome.Text("recovered")), queued(1, state = TRANSCRIBING))
        rig.processor.runOnce().outcomes shouldBe mapOf(1L to Outcome.WRITTEN)
    }

    test("a run that is cancelled mid-request puts the item back to pending") {
        val rig = Rig({ throw CancellationException("worker stopped") }, queued(1))
        (runCatching { rig.processor.runOnce() }.exceptionOrNull() is CancellationException) shouldBe true
        rig.queue[1L].state shouldBe PENDING_TRANSCRIPTION
        rig.audio.present shouldBe setOf("/queue/1.wav")
    }

    test("items go oldest first, finished and failed ones are left alone") {
        val calls = mutableListOf<String>()
        val transcriber = VoiceNoteTranscriber { path ->
            calls += path
            TranscriptionOutcome.Text("text of $path")
        }
        val rig = Rig(
            transcriber,
            queued(3, millis = CAPTURED_MILLIS + 3000),
            queued(1, millis = CAPTURED_MILLIS + 1000),
            queued(2, millis = CAPTURED_MILLIS + 2000, state = FAILED),
            queued(4, millis = CAPTURED_MILLIS + 4000, state = DONE),
        )
        rig.processor.runOnce().outcomes shouldBe mapOf(1L to Outcome.WRITTEN, 3L to Outcome.WRITTEN)
        calls shouldContainExactly listOf("/queue/1.wav", "/queue/3.wav")
        rig.queue[2L].state shouldBe FAILED
        rig.audio.present shouldBe setOf("/queue/2.wav") // the failed item keeps its audio; done ones lose theirs
    }

    test("an item queued while a run is going is picked up by the same run") {
        lateinit var rig: Rig
        val transcriber = VoiceNoteTranscriber { path ->
            if (path == "/queue/1.wav") {
                rig.queue.add(queued(2))
                rig.audio.present += "/queue/2.wav"
            }
            TranscriptionOutcome.Text(path)
        }
        rig = Rig(transcriber, queued(1))
        rig.processor.runOnce().outcomes shouldBe mapOf(1L to Outcome.WRITTEN, 2L to Outcome.WRITTEN)
    }

    test("two notes from the same second get distinct files") {
        val rig = Rig(
            ScriptedTranscriber(TranscriptionOutcome.Text("a"), TranscriptionOutcome.Text("b")),
            queued(1, millis = CAPTURED_MILLIS),
            queued(2, millis = CAPTURED_MILLIS + 400),
        )
        rig.processor.runOnce()
        rig.folder.files.keys.toList() shouldContainExactly listOf("2026-12-21-093005.md", "2026-12-21-093005-2.md")
    }

    test("only the newest finished items are kept in the queue") {
        val items = (1L..25L).map { queued(it, state = DONE) }
        val rig = Rig(ScriptedTranscriber(), *items.toTypedArray())
        rig.processor.runOnce()
        rig.queue.items.keys shouldBe (6L..25L).toSet()
        rig.audio.present.shouldBeEmpty()
    }

    test("only the newest finished items are kept, except one whose audio could not be deleted") {
        val items = (1L..25L).map { queued(it, state = DONE) }
        val rig = Rig(ScriptedTranscriber(), *items.toTypedArray())
        rig.audio.undeletable += "/queue/1.wav"
        rig.processor.runOnce()
        // Forgotten, item 1's audio would look untracked to the reconciler and be transcribed again.
        rig.queue.items.keys shouldBe (setOf(1L) + (6L..25L))
        rig.audio.present shouldBe setOf("/queue/1.wav")
    }

    test("the writes run writes waiting text and never calls the provider") {
        val transcriber = ScriptedTranscriber()
        val waiting = queued(1, millis = CAPTURED_MILLIS).copy(state = PENDING_WRITE, transcript = "written offline")
        val rig = Rig(transcriber, waiting, queued(2), queued(3, state = TRANSCRIBING))

        val result = rig.processor.runOnce(QueuePass.WRITES)

        result.outcomes shouldBe mapOf(1L to Outcome.WRITTEN)
        result.needsRetry shouldBe false
        transcriber.calls shouldBe 0
        rig.queue[1L].state shouldBe DONE
        rig.queue[2L].state shouldBe PENDING_TRANSCRIPTION
        rig.queue[3L].state shouldBe TRANSCRIBING
        rig.folder.text("2026-12-21-093005.md") shouldBe NoteContent.render("written offline", rig.queue[1L].capturedAt)
        rig.audio.present shouldBe setOf("/queue/2.wav", "/queue/3.wav")
    }

    test("a write that fails in the writes run is retried later, still without the provider") {
        val transcriber = ScriptedTranscriber()
        val waiting = queued(1).copy(state = PENDING_WRITE, transcript = "text")
        val rig = Rig(transcriber, waiting).apply { folderChosen = false }
        rig.processor.runOnce(QueuePass.WRITES).outcomes shouldBe mapOf(1L to Outcome.RETRY)
        rig.queue[1L].state shouldBe PENDING_WRITE
        rig.folderChosen = true
        rig.processor.runOnce(QueuePass.WRITES).outcomes shouldBe mapOf(1L to Outcome.WRITTEN)
        transcriber.calls shouldBe 0
    }

    test("DONE, the recent note and the pruning are one transaction") {
        val rig = Rig(ScriptedTranscriber(TranscriptionOutcome.Text("one too many")), queued(1, millis = CAPTURED_MILLIS + 100_000))
        repeat(RecentNotes.MAX) { n ->
            rig.recent.insert(RecentNote(queueItemId = 100L + n, fileName = "old-$n.md", text = "old", capturedAtMillis = CAPTURED_MILLIS + n, zoneId = ZONE))
        }
        rig.recent.failDeleteWith = IOException("disk full")

        (runCatching { rig.processor.runOnce() }.exceptionOrNull() is IOException) shouldBe true

        // The pruning failed after DONE and the recent note were saved: all of it is rolled back.
        rig.queue[1L].state shouldBe PENDING_WRITE
        rig.recent.rows.size shouldBe RecentNotes.MAX
        rig.recent.rows.none { it.queueItemId == 1L } shouldBe true
        rig.audio.present shouldBe setOf("/queue/1.wav")
        rig.transactor.commits shouldBe 0

        // Accepted: the note reached the folder before the crash, so the retry writes a second copy beside
        // it rather than over it.
        rig.recent.failDeleteWith = null
        rig.processor.runOnce().outcomes shouldBe mapOf(1L to Outcome.WRITTEN)
        rig.folder.files.keys.toList() shouldContainExactly listOf("2026-12-21-093145.md", "2026-12-21-093145-2.md")
        rig.queue[1L].state shouldBe DONE
        rig.queue[1L].fileName shouldBe "2026-12-21-093145-2.md"
        rig.recent.rows.size shouldBe RecentNotes.MAX
        rig.recent.rows.single { it.queueItemId == 1L }.fileName shouldBe "2026-12-21-093145-2.md"
        rig.transactor.commits shouldBe 1
    }
})
