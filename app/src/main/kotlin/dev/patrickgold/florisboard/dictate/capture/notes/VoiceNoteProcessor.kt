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

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/** The persistent queue, as the processor needs it. */
interface VoiceNoteQueueStore {
    suspend fun all(): List<VoiceNoteItem>

    /** Saves a new item and returns its id; the id of [item] is ignored. */
    suspend fun insert(item: VoiceNoteItem): Long

    suspend fun update(item: VoiceNoteItem)
    suspend fun delete(ids: List<Long>)
}

/** The queued audio files. */
interface AudioFiles {
    fun exists(path: String): Boolean
    fun delete(path: String)
}

sealed interface TranscriptionOutcome {
    data class Text(val text: String) : TranscriptionOutcome

    /** The provider heard no speech. */
    data object NothingSaid : TranscriptionOutcome

    /**
     * [error] is the provider's own words. A [permanent] failure is one a retry of the same audio cannot
     * fix; anything else (no network, a timeout, a server error, a key the user has yet to fix) is retried.
     */
    data class Failed(val error: String, val permanent: Boolean = false) : TranscriptionOutcome
}

/**
 * Runs the block given to [inTransaction] as one database transaction: every write in it is saved, or
 * none is. The device implementation is Room's `withTransaction`; tests roll their in-memory tables back.
 */
fun interface Transactor {
    suspend fun inTransaction(block: suspend () -> Unit)

    companion object {
        /** No transaction at all, for callers that do not need one. */
        val NONE = Transactor { block -> block() }
    }
}

/** Audio file in, text out. The device implementation calls the configured provider. */
fun interface VoiceNoteTranscriber {
    suspend fun transcribe(audioPath: String): TranscriptionOutcome
}

/**
 * Takes queued recordings to written notes.
 *
 * The order of the steps is what keeps the invariants: the queue state is saved before each step that
 * may fail, the transcript is saved before the write is tried, and the audio is deleted only after the
 * note is written and the item is saved as [VoiceNoteState.DONE].
 */
class VoiceNoteProcessor(
    private val queue: VoiceNoteQueueStore,
    private val transcriber: VoiceNoteTranscriber,
    private val writer: TranscriptWriter,
    private val audio: AudioFiles,
    private val recentNotes: RecentNotesStore,
    private val transactor: Transactor = Transactor.NONE,
) {

    enum class Outcome { WRITTEN, NOTHING_SAID, RETRY, FAILED, SKIPPED }

    data class RunResult(val outcomes: Map<Long, Outcome>) {
        /** Something is left that a later run may finish. */
        val needsRetry: Boolean get() = outcomes.values.any { it == Outcome.RETRY }
    }

    /**
     * Works through every item [pass] takes once, oldest first. Items queued while the run is going are
     * picked up by the same run.
     */
    suspend fun runOnce(pass: QueuePass = QueuePass.FULL): RunResult {
        cleanUp()
        val seen = HashSet<Long>()
        val outcomes = LinkedHashMap<Long, Outcome>()
        while (true) {
            val next = queue.all()
                .filter { pass.takes(it.state) && it.id !in seen }
                .minWithOrNull(compareBy<VoiceNoteItem>({ it.capturedAtMillis }, { it.id }))
                ?: break
            seen += next.id
            outcomes[next.id] = process(next)
        }
        cleanUp()
        return RunResult(outcomes)
    }

    /** One item, as far as it can go now. */
    suspend fun process(item: VoiceNoteItem): Outcome {
        var current = item
        if (current.state == VoiceNoteState.PENDING_TRANSCRIPTION || current.state == VoiceNoteState.TRANSCRIBING) {
            if (!audio.exists(current.audioPath)) {
                queue.update(VoiceNoteTransitions.audioMissing(current, AUDIO_MISSING))
                return Outcome.FAILED
            }
            current = VoiceNoteTransitions.startTranscription(current)
            queue.update(current)
            val result = try {
                transcriber.transcribe(current.audioPath)
            } catch (e: CancellationException) {
                val interrupted = VoiceNoteTransitions.interrupted(current)
                withContext(NonCancellable) { queue.update(interrupted) }
                throw e
            } catch (e: Exception) {
                TranscriptionOutcome.Failed(NoteWriter.errorText(e))
            }
            when (result) {
                is TranscriptionOutcome.Text -> {
                    val text = NoteContent.normalize(result.text)
                    if (text.isEmpty()) return nothingSaid(current)
                    current = VoiceNoteTransitions.transcribed(current, text)
                    queue.update(current)
                }
                TranscriptionOutcome.NothingSaid -> return nothingSaid(current)
                is TranscriptionOutcome.Failed -> {
                    val failed = VoiceNoteTransitions.transcriptionFailed(current, result.error, result.permanent)
                    queue.update(failed)
                    return if (failed.state == VoiceNoteState.FAILED) Outcome.FAILED else Outcome.RETRY
                }
            }
        }
        if (current.state != VoiceNoteState.PENDING_WRITE) return Outcome.SKIPPED

        val transcript = current.transcript.orEmpty()
        return when (val written = writer.write(transcript, current.capturedAt)) {
            is NoteWriteResult.Written -> {
                val done = VoiceNoteTransitions.written(current, written.fileName)
                // DONE, the recent note and the pruning of recent notes are one transaction, so a crash cannot
                // leave a written note out of the recent notes or leave more than RecentNotes.MAX of them. It is
                // not cancellable: the note is in the folder already, and only a saved DONE keeps it from
                // being written again.
                //
                // Accepted (review of shepit-cf8.1): a process that dies after the folder took the note and
                // before this transaction commits leaves the item in PENDING_WRITE, and the retry writes a
                // second copy under the next free `-N` name. Nothing is lost and no file is overwritten.
                withContext(NonCancellable) {
                    transactor.inTransaction {
                        queue.update(done)
                        recentNotes.add(
                            RecentNote(
                                queueItemId = done.id,
                                fileName = written.fileName,
                                text = transcript,
                                capturedAtMillis = done.capturedAtMillis,
                                zoneId = done.zoneId,
                            )
                        )
                    }
                }
                audio.delete(done.audioPath)
                Outcome.WRITTEN
            }
            is NoteWriteResult.Failed -> {
                queue.update(VoiceNoteTransitions.writeFailed(current, written.error))
                Outcome.RETRY
            }
        }
    }

    private suspend fun nothingSaid(item: VoiceNoteItem): Outcome {
        val done = VoiceNoteTransitions.nothingSaid(item)
        queue.update(done)
        audio.delete(done.audioPath)
        return Outcome.NOTHING_SAID
    }

    /**
     * Deletes audio a finished item still has (left by a run that died between saving DONE and deleting
     * the file) and forgets finished items beyond the newest [KEEP_DONE].
     *
     * An item whose audio could not be deleted is kept: forgotten, its audio would look untracked to
     * [QueueReconciler] and be transcribed a second time.
     */
    private suspend fun cleanUp() {
        val done = queue.all().filter { it.state == VoiceNoteState.DONE }
        for (item in done) if (audio.exists(item.audioPath)) audio.delete(item.audioPath)
        val old = done
            .sortedWith(compareByDescending<VoiceNoteItem> { it.capturedAtMillis }.thenByDescending { it.id })
            .drop(KEEP_DONE)
            .filterNot { audio.exists(it.audioPath) }
        if (old.isNotEmpty()) queue.delete(old.map { it.id })
    }

    companion object {
        const val AUDIO_MISSING = "The recording is missing from the queue folder"
        const val KEEP_DONE = 20
    }
}
