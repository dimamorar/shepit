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

import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState.DONE
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState.FAILED
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState.PENDING_TRANSCRIPTION
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState.PENDING_WRITE
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState.TRANSCRIBING
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe

class QueueReconcilerTest : FunSpec({

    val dir = "/data/files/voice_queue"

    fun file(name: String, length: Long = 1000L, modified: Long = CAPTURED_MILLIS) =
        QueuedFile("$dir/$name", name, length, modified)

    fun item(id: Long, name: String, state: VoiceNoteState = PENDING_TRANSCRIPTION) =
        VoiceNoteItem(id = id, audioPath = "$dir/$name", capturedAtMillis = CAPTURED_MILLIS, zoneId = ZONE, state = state)

    context("plan") {
        test("audio no item points at is registered, oldest first; tracked audio is left alone") {
            val plan = QueueFolderPlan.plan(
                files = listOf(
                    file("b.wav", modified = CAPTURED_MILLIS + 2000),
                    file("tracked.wav"),
                    file("a.m4a", modified = CAPTURED_MILLIS + 1000),
                ),
                trackedPaths = listOf("$dir/tracked.wav"),
            )
            plan.register.map { it.name } shouldContainExactly listOf("a.m4a", "b.wav")
            plan.delete.shouldBeEmpty()
        }

        test("a dead partial copy and an empty file are removed, never registered") {
            val plan = QueueFolderPlan.plan(
                files = listOf(file("x.wav.part"), file("empty.wav", length = 0L), file("tracked.wav.part")),
                trackedPaths = listOf("$dir/tracked.wav"),
            )
            plan.register.shouldBeEmpty()
            plan.delete.map { it.name } shouldContainExactly listOf("x.wav.part", "empty.wav", "tracked.wav.part")
        }

        test("an item tracks its audio by file name, whatever directory its saved path names") {
            val plan = QueueFolderPlan.plan(
                files = listOf(file("moved.wav")),
                trackedPaths = listOf("/data/user/0/dev.morar.shepit/files/voice_queue/moved.wav"),
            )
            plan.register.shouldBeEmpty()
            plan.delete.shouldBeEmpty()
        }

        test("an empty folder needs nothing") {
            QueueFolderPlan.plan(emptyList(), listOf("$dir/gone.wav")) shouldBe QueueFolderPlan.Plan(emptyList(), emptyList())
        }
    }

    context("reconcile") {
        test("a recording moved into the folder by a process that died before saving its item gets an item") {
            val queue = MemoryQueue(item(1, "known.wav"))
            val folder = MemoryQueueFolder(
                file("known.wav"),
                file("orphan.wav", modified = CAPTURED_MILLIS + 5000),
                file("dead-copy.wav.part"),
            )
            val reconciler = QueueReconciler(queue, folder, zoneId = { "Asia/Tbilisi" })

            val ids = reconciler.reconcile()

            ids shouldContainExactly listOf(2L)
            val registered = queue[2L]
            registered.audioPath shouldBe "$dir/orphan.wav"
            registered.state shouldBe PENDING_TRANSCRIPTION
            registered.capturedAtMillis shouldBe CAPTURED_MILLIS + 5000
            registered.zoneId shouldBe "Asia/Tbilisi"
            folder.files.keys shouldBe setOf("$dir/known.wav", "$dir/orphan.wav")
            queue.items.size shouldBe 2
        }

        test("reconciling twice registers nothing the second time") {
            val queue = MemoryQueue()
            val reconciler = QueueReconciler(queue, MemoryQueueFolder(file("orphan.wav")), zoneId = { ZONE })
            reconciler.reconcile() shouldContainExactly listOf(1L)
            reconciler.reconcile().shouldBeEmpty()
            queue.items.size shouldBe 1
        }

        test("audio of a finished or failed item is not registered again") {
            val queue = MemoryQueue(item(1, "done.wav", DONE), item(2, "failed.wav", FAILED), item(3, "write.wav", PENDING_WRITE))
            val folder = MemoryQueueFolder(file("done.wav"), file("failed.wav"), file("write.wav"))
            QueueReconciler(queue, folder, zoneId = { ZONE }).reconcile().shouldBeEmpty()
        }

        test("a file without a modification time is dated now") {
            val queue = MemoryQueue()
            QueueReconciler(queue, MemoryQueueFolder(file("orphan.wav", modified = 0L)), zoneId = { ZONE }, now = { 42L })
                .reconcile()
            queue[1L].capturedAtMillis shouldBe 42L
        }

        test("an item whose audio is gone is left to the processor, which fails it without calling the provider") {
            val queue = MemoryQueue(item(1, "gone.wav"))
            QueueReconciler(queue, MemoryQueueFolder(), zoneId = { ZONE }).reconcile().shouldBeEmpty()
            queue[1L].state shouldBe PENDING_TRANSCRIPTION

            val transcriber = ScriptedTranscriber()
            val processor = VoiceNoteProcessor(queue, transcriber, NoteWriter { MemoryNoteFolder() }, MemoryAudio(), RecentNotes(MemoryRecentTable()))
            processor.runOnce()
            queue[1L].state shouldBe FAILED
            transcriber.calls shouldBe 0
        }

        test("a registered orphan goes all the way to a note") {
            val queue = MemoryQueue()
            val orphan = file("orphan.wav", modified = CAPTURED_MILLIS)
            QueueReconciler(queue, MemoryQueueFolder(orphan), zoneId = { ZONE }).reconcile()
            val notes = MemoryNoteFolder()
            val audio = MemoryAudio(orphan.path)
            val processor = VoiceNoteProcessor(
                queue, ScriptedTranscriber(TranscriptionOutcome.Text("saved by the reconciler")),
                NoteWriter { notes }, audio, RecentNotes(MemoryRecentTable()),
            )
            processor.runOnce().outcomes shouldBe mapOf(1L to VoiceNoteProcessor.Outcome.WRITTEN)
            notes.text("2026-12-21-093005.md") shouldBe NoteContent.render("saved by the reconciler", queue[1L].capturedAt)
            audio.present.shouldBeEmpty()
        }
    }

    context("passes needed") {
        test("nothing actionable needs no run") {
            QueuePass.neededFor(emptyList()).shouldBeEmpty()
            QueuePass.neededFor(listOf(item(1, "a", DONE), item(2, "b", FAILED))).shouldBeEmpty()
        }

        test("audio to transcribe needs the full run, which waits for a connection") {
            QueuePass.neededFor(listOf(item(1, "a", PENDING_TRANSCRIPTION))) shouldBe setOf(QueuePass.FULL)
            QueuePass.neededFor(listOf(item(1, "a", TRANSCRIBING))) shouldBe setOf(QueuePass.FULL)
        }

        test("text waiting for the folder needs the writes run, which needs no connection") {
            QueuePass.neededFor(listOf(item(1, "a", PENDING_WRITE))) shouldBe setOf(QueuePass.WRITES)
            QueuePass.neededFor(listOf(item(1, "a", PENDING_WRITE), item(2, "b"))) shouldBe setOf(QueuePass.FULL, QueuePass.WRITES)
        }

        test("the writes run takes only PENDING_WRITE; the full run takes every actionable state") {
            VoiceNoteState.entries.filter { QueuePass.WRITES.takes(it) } shouldContainExactly listOf(PENDING_WRITE)
            VoiceNoteState.entries.filter { QueuePass.FULL.takes(it) } shouldContainExactly
                listOf(PENDING_TRANSCRIPTION, TRANSCRIBING, PENDING_WRITE)
        }
    }
})
