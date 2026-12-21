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
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/**
 * The folder notes go into, as the writer needs it. The Android implementation goes through the Storage
 * Access Framework; tests use an in-memory one.
 *
 * The folder is append-only: an implementation creates new files and never opens, replaces or edits one
 * that exists.
 */
interface NoteFolder {

    /** The names of the files in the folder. Throws when the folder cannot be listed. */
    fun names(): Set<String>

    /**
     * Creates a new file called [name] holding [bytes], and returns only after the bytes are written,
     * flushed and the file closed. Returns the name the folder actually gave the file. Throws when the
     * file cannot be created or written; never replaces a file that exists.
     */
    fun createNew(name: String, bytes: ByteArray): String
}

/** Thrown by a [NoteFolder] with a message fit for the queue's "last error". */
class NoteFolderException(message: String, cause: Throwable? = null) : Exception(message, cause)

sealed interface NoteWriteResult {
    data class Written(val fileName: String) : NoteWriteResult
    data class Failed(val error: String) : NoteWriteResult
}

/** Writes one transcript as a new note. The queue processor depends on this, not on [NoteWriter]. */
fun interface TranscriptWriter {
    suspend fun write(transcript: String, capturedAt: ZonedDateTime): NoteWriteResult
}

/**
 * Names the note, renders it and hands it to the folder. [folder] returns null while no folder is chosen.
 */
class NoteWriter(private val folder: () -> NoteFolder?) : TranscriptWriter {

    override suspend fun write(transcript: String, capturedAt: ZonedDateTime): NoteWriteResult {
        val chosen: NoteFolder? = try {
            folder()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return NoteWriteResult.Failed(errorText(e))
        }
        val target = chosen ?: return NoteWriteResult.Failed(NO_FOLDER)
        return try {
            // Compared without case: the shared storage most vaults live on does not tell `.md` from `.MD`.
            val taken = target.names().mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
            val name = NoteFileName.pick(capturedAt) { it.lowercase(Locale.ROOT) in taken }
            NoteWriteResult.Written(target.createNew(name, NoteContent.bytes(transcript, capturedAt)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            NoteWriteResult.Failed(errorText(e))
        }
    }

    companion object {
        const val NO_FOLDER = "No notes folder is chosen"

        fun errorText(e: Throwable): String = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.name
    }
}
