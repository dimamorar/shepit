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
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.withTransaction
import dev.patrickgold.florisboard.dictate.capture.notes.RecentNote
import dev.patrickgold.florisboard.dictate.capture.notes.RecentNotesTable
import dev.patrickgold.florisboard.dictate.capture.notes.Transactor
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteItem
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteQueueStore
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val QUEUE_TABLE = "voice_note_queue"
private const val RECENT_TABLE = "recent_notes"

@Entity(tableName = QUEUE_TABLE)
data class VoiceNoteQueueEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val audioPath: String,
    val capturedAtMillis: Long,
    val zoneId: String,
    /** A [VoiceNoteState] name. */
    val state: String,
    val transcript: String?,
    val fileName: String?,
    val lastError: String?,
    val transcriptionAttempts: Int,
    val updatedAtMillis: Long,
) {
    fun toItem(): VoiceNoteItem = VoiceNoteItem(
        id = id,
        audioPath = audioPath,
        capturedAtMillis = capturedAtMillis,
        zoneId = zoneId,
        // An unknown name can only come from a newer version's database; it is left for the user to see.
        state = VoiceNoteState.entries.firstOrNull { it.name == state } ?: VoiceNoteState.FAILED,
        transcript = transcript,
        fileName = fileName,
        lastError = lastError,
        transcriptionAttempts = transcriptionAttempts,
    )

    companion object {
        fun of(item: VoiceNoteItem, updatedAtMillis: Long) = VoiceNoteQueueEntity(
            id = item.id,
            audioPath = item.audioPath,
            capturedAtMillis = item.capturedAtMillis,
            zoneId = item.zoneId,
            state = item.state.name,
            transcript = item.transcript,
            fileName = item.fileName,
            lastError = item.lastError,
            transcriptionAttempts = item.transcriptionAttempts,
            updatedAtMillis = updatedAtMillis,
        )
    }
}

@Entity(tableName = RECENT_TABLE)
data class RecentNoteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val queueItemId: Long,
    val fileName: String,
    val text: String,
    val capturedAtMillis: Long,
    val zoneId: String,
) {
    fun toNote() = RecentNote(id, queueItemId, fileName, text, capturedAtMillis, zoneId)

    companion object {
        fun of(note: RecentNote) = RecentNoteEntity(
            id = note.id,
            queueItemId = note.queueItemId,
            fileName = note.fileName,
            text = note.text,
            capturedAtMillis = note.capturedAtMillis,
            zoneId = note.zoneId,
        )
    }
}

@Dao
interface VoiceNoteQueueDao {
    @Query("SELECT * FROM $QUEUE_TABLE ORDER BY capturedAtMillis ASC, id ASC")
    suspend fun all(): List<VoiceNoteQueueEntity>

    @Query("SELECT * FROM $QUEUE_TABLE ORDER BY capturedAtMillis ASC, id ASC")
    fun observeAll(): Flow<List<VoiceNoteQueueEntity>>

    @Insert
    suspend fun insert(entity: VoiceNoteQueueEntity): Long

    @Update
    suspend fun update(entity: VoiceNoteQueueEntity)

    @Query("DELETE FROM $QUEUE_TABLE WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>)
}

@Dao
interface RecentNoteDao {
    @Insert
    suspend fun insert(entity: RecentNoteEntity): Long

    @Query("SELECT id FROM $RECENT_TABLE ORDER BY capturedAtMillis DESC, id DESC")
    suspend fun idsNewestFirst(): List<Long>

    @Query("DELETE FROM $RECENT_TABLE WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>)

    @Query("SELECT * FROM $RECENT_TABLE ORDER BY capturedAtMillis DESC, id DESC")
    fun observeNewestFirst(): Flow<List<RecentNoteEntity>>
}

/**
 * Shepit's own database for the voice-note queue and the recent notes, apart from upstream's databases so
 * their schemas and migrations stay untouched.
 *
 * Schema export is off: version 1 has no history to diff against. Turn it on with the first migration.
 */
@Database(entities = [VoiceNoteQueueEntity::class, RecentNoteEntity::class], version = 1, exportSchema = false)
abstract class VoiceNotesDatabase : RoomDatabase() {
    abstract fun queue(): VoiceNoteQueueDao
    abstract fun recent(): RecentNoteDao

    /** Runs a block of DAO calls on this database as one transaction. */
    fun transactor(): Transactor = Transactor { block -> withTransaction { block() } }

    companion object {
        private const val NAME = "shepit_voice_notes"

        @Volatile
        private var instance: VoiceNotesDatabase? = null

        fun get(context: Context): VoiceNotesDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context.applicationContext, VoiceNotesDatabase::class.java, NAME)
                    .build()
                    .also { instance = it }
            }
    }
}

/** The queue on top of Room. */
class RoomVoiceNoteQueueStore(
    private val dao: VoiceNoteQueueDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : VoiceNoteQueueStore {

    override suspend fun all(): List<VoiceNoteItem> = dao.all().map { it.toItem() }

    override suspend fun update(item: VoiceNoteItem) = dao.update(VoiceNoteQueueEntity.of(item, clock()))

    override suspend fun delete(ids: List<Long>) = dao.delete(ids)

    override suspend fun insert(item: VoiceNoteItem): Long = dao.insert(VoiceNoteQueueEntity.of(item.copy(id = 0L), clock()))

    fun observe(): Flow<List<VoiceNoteItem>> = dao.observeAll().map { rows -> rows.map { it.toItem() } }
}

/** The recent-notes table on top of Room. */
class RoomRecentNotesTable(private val dao: RecentNoteDao) : RecentNotesTable {

    override suspend fun insert(note: RecentNote) {
        dao.insert(RecentNoteEntity.of(note.copy(id = 0L)))
    }

    override suspend fun idsNewestFirst(): List<Long> = dao.idsNewestFirst()

    override suspend fun delete(ids: List<Long>) = dao.delete(ids)

    fun observe(): Flow<List<RecentNote>> = dao.observeNewestFirst().map { rows -> rows.map { it.toNote() } }
}
