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
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteTransitions as T
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class VoiceNoteTransitionsTest : FunSpec({

    test("the happy path: pending → transcribing → pending write → done") {
        val pending = queued(1)
        val transcribing = T.startTranscription(pending)
        transcribing.state shouldBe TRANSCRIBING
        transcribing.transcriptionAttempts shouldBe 1

        val transcribed = T.transcribed(transcribing, "text")
        transcribed.state shouldBe PENDING_WRITE
        transcribed.transcript shouldBe "text"

        val done = T.written(transcribed, "2026-12-21-093005.md")
        done.state shouldBe DONE
        done.fileName shouldBe "2026-12-21-093005.md"
        done.transcript shouldBe "text"
    }

    test("a retryable transcription error goes back to pending and keeps the error verbatim") {
        val failed = T.transcriptionFailed(T.startTranscription(queued(1)), "HTTP 503: upstream overloaded", permanent = false)
        failed.state shouldBe PENDING_TRANSCRIPTION
        failed.lastError shouldBe "HTTP 503: upstream overloaded"
        failed.transcript shouldBe null
    }

    test("a permanent transcription error is FAILED") {
        val failed = T.transcriptionFailed(T.startTranscription(queued(1)), "Unsupported format", permanent = true)
        failed.state shouldBe FAILED
        failed.lastError shouldBe "Unsupported format"
    }

    test("a failed write stays in PENDING_WRITE with its text and the folder's error") {
        val pendingWrite = T.transcribed(T.startTranscription(queued(1)), "keep me")
        val failed = T.writeFailed(pendingWrite, "Permission Denial")
        failed.state shouldBe PENDING_WRITE
        failed.transcript shouldBe "keep me"
        failed.lastError shouldBe "Permission Denial"
        T.written(failed, "x.md").lastError shouldBe null
    }

    test("an empty transcript finishes the item without a file") {
        val done = T.nothingSaid(T.startTranscription(queued(1)))
        done.state shouldBe DONE
        done.transcript shouldBe ""
        done.fileName shouldBe null
    }

    test("a TRANSCRIBING item left by a dead run can be started again, and counts the attempt") {
        val stale = T.startTranscription(queued(1))
        T.startTranscription(stale).transcriptionAttempts shouldBe 2
        T.interrupted(stale).state shouldBe PENDING_TRANSCRIPTION
    }

    test("missing audio is FAILED") {
        T.audioMissing(queued(1), "gone").state shouldBe FAILED
    }

    test("retry sends a failed item back to the step it failed at") {
        val noText = T.transcriptionFailed(T.startTranscription(queued(1)), "bad", permanent = true)
        T.retry(noText).state shouldBe PENDING_TRANSCRIPTION
        T.retry(noText.copy(transcript = "text")).state shouldBe PENDING_WRITE
        T.retry(queued(2, state = PENDING_WRITE)).state shouldBe PENDING_WRITE
        T.retry(queued(3, state = DONE)).state shouldBe DONE
    }

    test("steps out of order are refused") {
        shouldThrow<IllegalStateException> { T.transcribed(queued(1), "skipped transcribing") }
        shouldThrow<IllegalStateException> { T.written(queued(1), "x.md") }
        shouldThrow<IllegalStateException> { T.written(T.startTranscription(queued(1)), "x.md") }
        shouldThrow<IllegalStateException> { T.writeFailed(queued(1), "e") }
        shouldThrow<IllegalStateException> { T.startTranscription(queued(1, state = PENDING_WRITE)) }
        shouldThrow<IllegalStateException> { T.startTranscription(queued(1, state = DONE)) }
        shouldThrow<IllegalStateException> { T.startTranscription(queued(1, state = FAILED)) }
        shouldThrow<IllegalStateException> { T.audioMissing(queued(1, state = PENDING_WRITE), "e") }
        shouldThrow<IllegalStateException> { T.nothingSaid(queued(1)) }
    }

    test("only pending and in-flight states are actionable") {
        VoiceNoteState.entries.filter { it.isActionable } shouldBe listOf(PENDING_TRANSCRIPTION, TRANSCRIBING, PENDING_WRITE)
    }
})
