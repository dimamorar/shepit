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

/**
 * The text of a written note, kept in the app's own storage for the home screen and the widget
 * (spec, Module D "Recent notes"). The app never reads the notes folder back.
 */
data class RecentNote(
    val id: Long = 0L,
    val queueItemId: Long,
    val fileName: String,
    val text: String,
    val capturedAtMillis: Long,
    val zoneId: String,
)

/** Where recent notes are kept. */
interface RecentNotesStore {
    suspend fun add(note: RecentNote)
}

/** The table under [RecentNotes]: the Room DAO on the device, a list in tests. */
interface RecentNotesTable {
    suspend fun insert(note: RecentNote)

    /** Ids ordered newest note first. */
    suspend fun idsNewestFirst(): List<Long>

    suspend fun delete(ids: List<Long>)
}

/** Keeps the newest [max] notes and drops the rest on every add. */
class RecentNotes(
    private val table: RecentNotesTable,
    private val max: Int = MAX,
) : RecentNotesStore {

    override suspend fun add(note: RecentNote) {
        table.insert(note)
        val overflow = table.idsNewestFirst().drop(max)
        if (overflow.isNotEmpty()) table.delete(overflow)
    }

    companion object {
        const val MAX = 20
    }
}
