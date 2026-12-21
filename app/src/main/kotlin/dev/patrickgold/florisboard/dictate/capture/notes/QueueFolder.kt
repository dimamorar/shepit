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

/** A file in the queue folder, as the reconciler sees it. */
data class QueuedFile(
    val path: String,
    val name: String,
    val length: Long,
    val lastModifiedMillis: Long,
)

/** The folder queued recordings live in: `filesDir/voice_queue/` on the device, a map in tests. */
interface QueueFolder {
    fun files(): List<QueuedFile>
    fun delete(path: String)
}

/**
 * What to do with the files of the queue folder, given the paths the queue already tracks.
 *
 * Only valid while nothing is being moved into the folder: the caller holds the same lock as
 * `VoiceNotes.enqueueRecording`, so a `.part` file found here is a copy that died, not one in progress.
 */
object QueueFolderPlan {

    /** The suffix of a copy into the queue folder that has not been renamed to its final name yet. */
    const val PARTIAL_SUFFIX = ".part"

    data class Plan(
        /** Audio no queue item points at: registered as new items, oldest first. */
        val register: List<QueuedFile>,
        /** Files that hold no audio worth keeping: dead partial copies and empty files. */
        val delete: List<QueuedFile>,
    )

    fun plan(files: List<QueuedFile>, trackedPaths: Collection<String>): Plan {
        // Compared by file name, which is a fresh UUID per recording: the absolute path of filesDir is not
        // guaranteed to stay the same across app updates or storage moves.
        val tracked = trackedPaths.mapTo(HashSet()) { nameOf(it) }
        val register = ArrayList<QueuedFile>()
        val delete = ArrayList<QueuedFile>()
        for (file in files) {
            when {
                // The source of a copy is deleted only after its queue item exists, so a dead partial copy
                // is a duplicate of a file that is still there, never the only copy.
                file.name.endsWith(PARTIAL_SUFFIX) -> delete += file
                file.name in tracked -> Unit
                file.length <= 0L -> delete += file
                else -> register += file
            }
        }
        register.sortWith(compareBy<QueuedFile>({ it.lastModifiedMillis }, { it.name }))
        return Plan(register, delete)
    }

    private fun nameOf(path: String): String = path.substringAfterLast('/')
}

/**
 * Finds audio in the queue folder that no queue item points at and registers it, so that no ordering of
 * crashes leaves a recording unprocessed (spec, "No audio is lost").
 *
 * Such audio is left by a process that died after `VoiceNotes.enqueueRecording` moved the recording into
 * the folder and before the item was saved. It is dated by the file's last-modified time, which is when
 * the recording was finished, in the zone the device is in now: the time it was captured at was never
 * saved.
 */
class QueueReconciler(
    private val queue: VoiceNoteQueueStore,
    private val folder: QueueFolder,
    private val zoneId: () -> String,
    private val now: () -> Long = System::currentTimeMillis,
) {

    /** Returns the ids of the items it registered. */
    suspend fun reconcile(): List<Long> {
        // The items are read before the folder is listed. Items are only added under the caller's lock, and
        // an item is never deleted while its audio is still there, so a file the listing shows is either
        // tracked by this snapshot or not tracked at all; never one whose item went away in between.
        val tracked = queue.all().map { it.audioPath }
        val plan = QueueFolderPlan.plan(folder.files(), tracked)
        for (file in plan.delete) folder.delete(file.path)
        return plan.register.map { file ->
            val captured = file.lastModifiedMillis.takeIf { it > 0L } ?: now()
            queue.insert(
                VoiceNoteItem(
                    id = 0L,
                    audioPath = file.path,
                    capturedAtMillis = captured,
                    zoneId = zoneId(),
                )
            )
        }
    }
}

/** The two kinds of queue run. */
enum class QueuePass {
    /** Every actionable item. It may call the provider, so it waits for a network connection. */
    FULL,

    /** Only items waiting for the folder. It never calls the provider, so it runs without a connection. */
    WRITES;

    /** Whether a run of this kind works on an item in [state]. */
    fun takes(state: VoiceNoteState): Boolean = when (this) {
        FULL -> state.isActionable
        WRITES -> state == VoiceNoteState.PENDING_WRITE
    }

    companion object {
        /** The runs [items] need: none when nothing is actionable. */
        fun neededFor(items: List<VoiceNoteItem>): Set<QueuePass> = buildSet {
            if (items.any { it.state == VoiceNoteState.PENDING_TRANSCRIPTION || it.state == VoiceNoteState.TRANSCRIBING }) {
                add(FULL)
            }
            if (items.any { it.state == VoiceNoteState.PENDING_WRITE }) add(WRITES)
        }
    }
}
