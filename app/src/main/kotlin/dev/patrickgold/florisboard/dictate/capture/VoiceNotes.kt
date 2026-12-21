/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture

import android.content.Context
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import dev.patrickgold.florisboard.dictate.capture.notes.AudioFiles
import dev.patrickgold.florisboard.dictate.capture.notes.NoteFolderException
import dev.patrickgold.florisboard.dictate.capture.notes.NoteWriter
import dev.patrickgold.florisboard.dictate.capture.notes.RecentNote
import dev.patrickgold.florisboard.dictate.capture.notes.RecentNotes
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteItem
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteProcessor
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteTransitions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * The voice-note queue and the notes folder, as the rest of the app uses them.
 *
 * - The capture service hands a finished recording to [enqueueRecording].
 * - The settings screens read [observeQueue], call [retryNow] and [testWrite], and set the folder through
 *   [chooseFolder] and [resetFolder].
 * - The home screen and the widget read [observeRecentNotes].
 *
 * Processing runs in [VoiceNoteWorker] and nowhere else, one run at a time.
 */
object VoiceNotes {

    /** Queued recordings live here, under `filesDir`, until their note is written. */
    const val QUEUE_DIR = "voice_queue"

    private const val WORK_NAME = "shepit-voice-notes"
    private const val BACKOFF_SECONDS = 30L

    private val runLock = Mutex()
    private val activeRuns = AtomicInteger(0)

    fun queueDir(context: Context): File = File(context.applicationContext.filesDir, QUEUE_DIR)

    fun settings(context: Context): VoiceNotesSettings = VoiceNotesSettings(context)

    /**
     * Moves [recording] into the queue folder, registers it as [VoiceNoteState.PENDING_TRANSCRIPTION] and
     * schedules processing. [capturedAt] and [zone] date and name the note. Returns the queue item's id.
     *
     * The caller's file is gone afterwards: renamed when it is on the same storage, copied and deleted
     * otherwise.
     */
    suspend fun enqueueRecording(
        context: Context,
        recording: File,
        capturedAt: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long = withContext(Dispatchers.IO) {
        val dir = queueDir(context).apply { mkdirs() }
        val extension = recording.extension.ifEmpty { "wav" }
        val target = File(dir, "${UUID.randomUUID()}.$extension")
        if (!recording.renameTo(target)) {
            val partial = File(dir, target.name + ".part")
            recording.inputStream().use { input ->
                FileOutputStream(partial).use { out ->
                    input.copyTo(out)
                    out.flush()
                    out.fd.sync()
                }
            }
            check(partial.renameTo(target)) { "Cannot move the recording into the queue" }
            recording.delete()
        }
        val id = queueStore(context).insert(
            VoiceNoteItem(
                id = 0L,
                audioPath = target.absolutePath,
                capturedAtMillis = capturedAt.toEpochMilli(),
                zoneId = zone.id,
            )
        )
        schedule(context)
        id
    }

    /** Every queue item, oldest first, finished ones included (the newest of them only). */
    fun observeQueue(context: Context): Flow<List<VoiceNoteItem>> = queueStore(context).observe()

    /** The last [RecentNotes.MAX] notes written, newest first. */
    fun observeRecentNotes(context: Context): Flow<List<RecentNote>> = recentTable(context).observe()

    /** Sends failed items back to the step they failed at and runs the queue now. */
    suspend fun retryNow(context: Context) {
        val store = queueStore(context)
        for (item in store.all()) {
            if (item.state == VoiceNoteState.FAILED) store.update(VoiceNoteTransitions.retry(item))
        }
        schedule(context)
    }

    /**
     * Takes the folder picked with `OpenDocumentTree`, persists access to it, and runs the queue so notes
     * that waited for a folder are written.
     */
    fun chooseFolder(context: Context, treeUri: Uri) {
        settings(context).chooseFolder(treeUri)
        schedule(context)
    }

    fun resetFolder(context: Context) = settings(context).resetFolder()

    /** "Test write": creates and removes a probe file in the chosen folder. */
    suspend fun testWrite(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val folder = folder(context) ?: throw NoteFolderException(NoteWriter.NO_FOLDER)
            folder.probe()
        }
    }

    /**
     * Starts a queue run. While a run is going, the new one is appended after it instead of replacing it,
     * so a request that is already out is never cancelled and paid for twice. Otherwise the new run replaces
     * one that is waiting out a backoff, so fresh work does not wait for it.
     */
    fun schedule(context: Context) {
        val request = OneTimeWorkRequest.Builder(VoiceNoteWorker::class.java)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        val policy = if (activeRuns.get() > 0) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(WORK_NAME, policy, request)
    }

    /** One pass over the queue. Called by [VoiceNoteWorker]; runs are serialised. */
    internal suspend fun runQueue(context: Context): VoiceNoteProcessor.RunResult {
        activeRuns.incrementAndGet()
        try {
            return runLock.withLock {
                withContext(Dispatchers.IO) { processor(context).runOnce() }
            }
        } finally {
            activeRuns.decrementAndGet()
        }
    }

    private fun processor(context: Context): VoiceNoteProcessor {
        val appContext = context.applicationContext
        return VoiceNoteProcessor(
            queue = queueStore(appContext),
            transcriber = ProviderVoiceNoteTranscriber(appContext),
            writer = NoteWriter { folder(appContext) },
            audio = DiskAudioFiles,
            recentNotes = RecentNotes(recentTable(appContext)),
        )
    }

    private fun folder(context: Context): SafNoteFolder? {
        val uri = settings(context).notesFolder ?: return null
        return SafNoteFolder(context.applicationContext.contentResolver, uri)
    }

    private fun queueStore(context: Context) = RoomVoiceNoteQueueStore(VoiceNotesDatabase.get(context).queue())

    private fun recentTable(context: Context) = RoomRecentNotesTable(VoiceNotesDatabase.get(context).recent())

    private object DiskAudioFiles : AudioFiles {
        override fun exists(path: String): Boolean = File(path).let { it.isFile && it.length() > 0L }
        override fun delete(path: String) {
            File(path).delete()
        }
    }
}
