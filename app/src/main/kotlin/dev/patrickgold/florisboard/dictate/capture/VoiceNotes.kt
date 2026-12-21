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
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import dev.patrickgold.florisboard.dictate.capture.notes.AudioFiles
import dev.patrickgold.florisboard.dictate.capture.notes.NoteFolderException
import dev.patrickgold.florisboard.dictate.capture.notes.NoteWriter
import dev.patrickgold.florisboard.dictate.capture.notes.QueueFolder
import dev.patrickgold.florisboard.dictate.capture.notes.QueueFolderPlan
import dev.patrickgold.florisboard.dictate.capture.notes.QueuePass
import dev.patrickgold.florisboard.dictate.capture.notes.QueueReconciler
import dev.patrickgold.florisboard.dictate.capture.notes.QueuedFile
import dev.patrickgold.florisboard.dictate.capture.notes.RecentNote
import dev.patrickgold.florisboard.dictate.capture.notes.RecentNotes
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteItem
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteProcessor
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteTransitions
import dev.patrickgold.florisboard.dictate.capture.widget.CaptureWidgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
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
 * - `FlorisApplication.init()` calls [onAppStart].
 *
 * Processing runs in [VoiceNoteWorker] and nowhere else, one run at a time.
 */
object VoiceNotes {

    /** Queued recordings live here, under `filesDir`, until their note is written. */
    const val QUEUE_DIR = "voice_queue"

    private const val TAG = "VoiceNotes"
    private const val BACKOFF_SECONDS = 30L

    /** Serialises queue runs, so two runs never work on the same item at once. */
    private val runLock = Mutex()
    private val activeRuns = AtomicInteger(0)

    /**
     * Held while a recording is moved into the queue folder and its item saved, and while the folder is
     * reconciled with the queue, so reconciling never sees a recording halfway through being queued.
     */
    private val queueDirLock = Mutex()

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun queueDir(context: Context): File = File(context.applicationContext.filesDir, QUEUE_DIR)

    fun settings(context: Context): VoiceNotesSettings = VoiceNotesSettings(context)

    /**
     * Moves [recording] into the queue folder, registers it as [VoiceNoteState.PENDING_TRANSCRIPTION] and
     * schedules processing. [capturedAt] and [zone] date and name the note. Returns the queue item's id.
     *
     * The caller's file is gone afterwards: renamed when it is on the same storage, copied and deleted
     * otherwise.
     *
     * Crash-safe in every order: a process that dies after the move and before the item is saved leaves
     * audio that [reconcile] registers at the next run or app start; a copy that dies leaves a `.part` file
     * that [reconcile] removes, and the caller's file, which is deleted only once the item is saved; an item
     * saved without its run scheduled is scheduled by [onAppStart].
     */
    suspend fun enqueueRecording(
        context: Context,
        recording: File,
        capturedAt: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long = withContext(Dispatchers.IO) {
        val id = queueDirLock.withLock {
            val dir = queueDir(context).apply { mkdirs() }
            val extension = recording.extension.ifEmpty { "wav" }
            val target = File(dir, "${UUID.randomUUID()}.$extension")
            val renamed = recording.renameTo(target)
            if (!renamed) copyInto(recording, target)
            val id = queueStore(context).insert(
                VoiceNoteItem(
                    id = 0L,
                    audioPath = target.absolutePath,
                    capturedAtMillis = capturedAt.toEpochMilli(),
                    zoneId = zone.id,
                )
            )
            if (!renamed) recording.delete()
            id
        }
        schedule(context, QueuePass.FULL)
        id
    }

    /**
     * Copies [source] to [target] through a `.part` file that is synced and then renamed, so [target]
     * either holds the whole recording or does not exist. A copy that fails removes its `.part` file.
     */
    private fun copyInto(source: File, target: File) {
        val partial = File(target.parentFile, target.name + QueueFolderPlan.PARTIAL_SUFFIX)
        try {
            source.inputStream().use { input ->
                FileOutputStream(partial).use { out ->
                    input.copyTo(out)
                    out.flush()
                    out.fd.sync()
                }
            }
            check(partial.renameTo(target)) { "Cannot move the recording into the queue" }
        } catch (e: Throwable) {
            partial.delete()
            throw e
        }
    }

    /**
     * Called once per process start, from `FlorisApplication.init()`: registers audio a crash left in
     * the queue folder and schedules the runs the queue needs. Without it, an item saved by a process
     * that died before scheduling its run would wait for the next recording.
     */
    fun onAppStart(context: Context) {
        val appContext = context.applicationContext
        // Before anything in this process can record: hands recordings a dead process left to the queue,
        // and starts the status notifications of the capture service (shepit-cf8.2).
        CaptureRecovery.onAppStart(appContext)
        CaptureStatusNotifier.start(appContext)
        // Keeps the home-screen widgets in step with the status, the last note and the folder (shepit-cf8.4).
        CaptureWidgets.start(appContext)
        appScope.launch {
            try {
                reconcile(appContext)
                // KEEP: a run that is already waiting or running is left alone, so nothing that is out is
                // cancelled; only a queue nobody is working on gets a new run.
                for (pass in QueuePass.neededFor(queueStore(appContext).all())) {
                    schedule(appContext, pass, ExistingWorkPolicy.KEEP)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Cannot check the voice-note queue at start", e)
            }
        }
    }

    /** Registers untracked audio in the queue folder and removes dead partial copies. */
    private suspend fun reconcile(context: Context) {
        queueDirLock.withLock {
            val registered = QueueReconciler(
                queue = queueStore(context),
                folder = DiskQueueFolder(queueDir(context)),
                zoneId = { ZoneId.systemDefault().id },
            ).reconcile()
            if (registered.isNotEmpty()) Log.i(TAG, "Registered ${registered.size} recording(s) left by a crash")
        }
    }

    /** Every queue item, oldest first, finished ones included (the newest of them only). */
    fun observeQueue(context: Context): Flow<List<VoiceNoteItem>> = queueStore(context).observe()

    /** The last [RecentNotes.MAX] notes written, newest first. */
    fun observeRecentNotes(context: Context): Flow<List<RecentNote>> = recentTable(context).observe()

    /**
     * Sends failed items back to the step they failed at and runs the queue now. Notes waiting for the
     * folder are written at once, with or without a connection.
     */
    suspend fun retryNow(context: Context) {
        val store = queueStore(context)
        for (item in store.all()) {
            if (item.state == VoiceNoteState.FAILED) store.update(VoiceNoteTransitions.retry(item))
        }
        for (pass in QueuePass.neededFor(store.all())) schedule(context, pass)
    }

    /**
     * Takes the folder picked with `OpenDocumentTree`, persists access to it, and writes the notes that
     * waited for a folder at once, with or without a connection.
     */
    fun chooseFolder(context: Context, treeUri: Uri) {
        settings(context).chooseFolder(treeUri)
        schedule(context, QueuePass.WRITES)
    }

    fun resetFolder(context: Context) = settings(context).resetFolder()

    /** "Test write": creates and removes a probe file in the chosen folder. */
    suspend fun testWrite(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val folder = folder(context) ?: throw NoteFolderException(NoteWriter.NO_FOLDER)
            folder.probe()
        }
    }

    /** Starts every kind of queue run: transcription when connected, and the folder writes at once. */
    fun schedule(context: Context) {
        for (pass in QueuePass.entries) schedule(context, pass)
    }

    /**
     * Starts a queue run of kind [pass], each kind under its own unique work name.
     *
     * - [QueuePass.FULL] waits for a connection: it may call the provider. [QueuePass.WRITES] has no
     *   constraint: writing through the Storage Access Framework needs no network.
     * - While a run of either kind is going, the new one is appended after its own kind instead of
     *   replacing it, so a request that is already out is never cancelled and paid for twice (a WRITES run
     *   never sends one). Otherwise the new run replaces one that is waiting out a backoff, so fresh work
     *   does not wait for it.
     * - Both kinds go through [runQueue], whose lock keeps two runs off the same item.
     */
    private fun schedule(context: Context, pass: QueuePass, policy: ExistingWorkPolicy? = null) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (pass == QueuePass.FULL) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED)
            .build()
        val request = OneTimeWorkRequest.Builder(VoiceNoteWorker::class.java)
            .setConstraints(constraints)
            .setInputData(Data.Builder().putString(VoiceNoteWorker.KEY_PASS, pass.name).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        val chosen = policy
            ?: if (activeRuns.get() > 0) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(workName(pass), chosen, request)
    }

    private fun workName(pass: QueuePass): String = when (pass) {
        QueuePass.FULL -> "shepit-voice-notes"
        QueuePass.WRITES -> "shepit-voice-notes-write"
    }

    /**
     * One pass over the queue. Called by [VoiceNoteWorker]; runs are serialised. Each run first reconciles
     * the queue folder, so audio a crash left untracked is picked up by the next run of either kind.
     */
    internal suspend fun runQueue(context: Context, pass: QueuePass): VoiceNoteProcessor.RunResult {
        activeRuns.incrementAndGet()
        try {
            return runLock.withLock {
                withContext(Dispatchers.IO) {
                    reconcile(context)
                    processor(context).runOnce(pass)
                }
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
            transactor = VoiceNotesDatabase.get(appContext).transactor(),
        )
    }

    private fun folder(context: Context): SafNoteFolder? {
        val uri = settings(context).notesFolder ?: return null
        return SafNoteFolder(context.applicationContext.contentResolver, uri)
    }

    private fun queueStore(context: Context) = RoomVoiceNoteQueueStore(VoiceNotesDatabase.get(context).queue())

    private fun recentTable(context: Context) = RoomRecentNotesTable(VoiceNotesDatabase.get(context).recent())

    private class DiskQueueFolder(private val dir: File) : QueueFolder {
        override fun files(): List<QueuedFile> =
            dir.listFiles().orEmpty()
                .filter { it.isFile }
                .map { QueuedFile(it.absolutePath, it.name, it.length(), it.lastModified()) }

        override fun delete(path: String) {
            File(path).delete()
        }
    }

    private object DiskAudioFiles : AudioFiles {
        override fun exists(path: String): Boolean = File(path).let { it.isFile && it.length() > 0L }
        override fun delete(path: String) {
            File(path).delete()
        }
    }
}
