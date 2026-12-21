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

import java.io.IOException

/** A notes folder in memory that refuses, loudly, to touch a file that exists. */
class MemoryNoteFolder(initial: Map<String, String> = emptyMap()) : NoteFolder {
    val files = LinkedHashMap<String, ByteArray>().apply {
        initial.forEach { (name, text) -> put(name, text.toByteArray(Charsets.UTF_8)) }
    }
    var failWith: Exception? = null

    override fun names(): Set<String> {
        failWith?.let { throw it }
        return files.keys.toSet()
    }

    override fun createNew(name: String, bytes: ByteArray): String {
        failWith?.let { throw it }
        if (files.keys.any { it.equals(name, ignoreCase = true) }) {
            throw AssertionError("Tried to overwrite $name")
        }
        files[name] = bytes.copyOf()
        return name
    }

    fun text(name: String): String = files.getValue(name).toString(Charsets.UTF_8)
}

class MemoryQueue(vararg items: VoiceNoteItem) : VoiceNoteQueueStore {
    val items = LinkedHashMap<Long, VoiceNoteItem>().apply { items.forEach { put(it.id, it) } }

    /** Every state each item was saved in, in order. */
    val history = HashMap<Long, MutableList<VoiceNoteState>>()

    fun add(item: VoiceNoteItem) {
        items[item.id] = item
    }

    operator fun get(id: Long): VoiceNoteItem = items.getValue(id)

    override suspend fun all(): List<VoiceNoteItem> = items.values.toList()

    override suspend fun update(item: VoiceNoteItem) {
        check(item.id in items) { "Unknown item ${item.id}" }
        items[item.id] = item
        history.getOrPut(item.id) { mutableListOf() }.add(item.state)
    }

    override suspend fun delete(ids: List<Long>) {
        ids.forEach { items.remove(it) }
    }

    override suspend fun insert(item: VoiceNoteItem): Long {
        val id = (items.keys.maxOrNull() ?: 0L) + 1L
        items[id] = item.copy(id = id)
        return id
    }
}

class MemoryAudio(vararg paths: String) : AudioFiles {
    val present = paths.toMutableSet()
    val deleted = mutableListOf<String>()

    /** Paths whose delete fails silently, as `File.delete()` does. */
    val undeletable = mutableSetOf<String>()

    override fun exists(path: String): Boolean = path in present

    override fun delete(path: String) {
        if (path in undeletable) return
        if (present.remove(path)) deleted += path
    }
}

/** A queue folder in memory, keyed by path. */
class MemoryQueueFolder(vararg files: QueuedFile) : QueueFolder {
    val files = LinkedHashMap<String, QueuedFile>().apply { files.forEach { put(it.path, it) } }

    override fun files(): List<QueuedFile> = files.values.toList()

    override fun delete(path: String) {
        files.remove(path)
    }
}

/**
 * A database transaction over the in-memory queue and recent notes: a block that throws leaves both
 * tables as they were before it.
 */
class MemoryTransactor(private val queue: MemoryQueue, private val recent: MemoryRecentTable) : Transactor {
    var commits = 0
        private set

    override suspend fun inTransaction(block: suspend () -> Unit) {
        val items = LinkedHashMap(queue.items)
        val rows = recent.rows.toList()
        try {
            block()
            commits++
        } catch (e: Throwable) {
            queue.items.clear()
            queue.items.putAll(items)
            recent.rows.clear()
            recent.rows.addAll(rows)
            throw e
        }
    }
}

/** Answers from a script, one answer per call; counts the calls. */
class ScriptedTranscriber(vararg answers: TranscriptionOutcome) : VoiceNoteTranscriber {
    private val script = ArrayDeque(answers.toList())
    var calls = 0
        private set

    override suspend fun transcribe(audioPath: String): TranscriptionOutcome {
        calls++
        return script.removeFirstOrNull() ?: throw IOException("No scripted answer left")
    }
}

class MemoryRecentTable : RecentNotesTable {
    private var nextId = 1L
    val rows = mutableListOf<RecentNote>()

    /** Thrown by the next delete, the pruning step of [RecentNotes.add]. */
    var failDeleteWith: Exception? = null

    override suspend fun insert(note: RecentNote) {
        rows += note.copy(id = nextId++)
    }

    override suspend fun idsNewestFirst(): List<Long> =
        rows.sortedWith(compareByDescending<RecentNote> { it.capturedAtMillis }.thenByDescending { it.id }).map { it.id }

    override suspend fun delete(ids: List<Long>) {
        failDeleteWith?.let { throw it }
        rows.removeAll { it.id in ids }
    }
}

/** 2026-12-21T09:30:05+03:00 */
const val CAPTURED_MILLIS = 1_797_834_605_000L
const val ZONE = "Europe/Moscow"

fun queued(id: Long, millis: Long = CAPTURED_MILLIS + id * 1000L, state: VoiceNoteState = VoiceNoteState.PENDING_TRANSCRIPTION) =
    VoiceNoteItem(id = id, audioPath = "/queue/$id.wav", capturedAtMillis = millis, zoneId = ZONE, state = state)
