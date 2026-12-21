/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui.notes

import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteItem
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteProcessor
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTone
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/*
 * What the voice-notes section and its queue screen show, as plain Kotlin: which text, icon and tone each
 * state gets is decided here and tested; the screens only resolve the string ids and draw.
 */

/** The icons the section uses; the screens map each to a Lucide drawable. */
enum class NotesIcon {
    FOLDER_CHECK,
    FOLDER_X,
    LOADER,
    CLOUD_OFF,
    AUDIO_LINES,
    REFRESH,
    FILE_TEXT,
    TRIANGLE_ALERT,
    CHECK,
    CHECK_CHECK,
    BATTERY,
    MOON,
    PANEL_TOP,
    LAYOUT_GRID,
}

/** A moment as the screens say it: "Today, 14:52", "Yesterday, 22:10" or "20 Dec, 9:15". */
data class NotesMoment(val day: Day, val date: LocalDate, val time: LocalTime) {
    enum class Day { TODAY, YESTERDAY, EARLIER }

    companion object {
        /** [at] said relative to [now], both read in the time zone of [at]: a note keeps its own clock. */
        fun of(at: ZonedDateTime, now: ZonedDateTime): NotesMoment {
            val date = at.toLocalDate()
            val today = now.withZoneSameInstant(at.zone).toLocalDate()
            val day = when (date) {
                today -> Day.TODAY
                today.minusDays(1) -> Day.YESTERDAY
                else -> Day.EARLIER
            }
            return NotesMoment(day, date, at.toLocalTime().withSecond(0).withNano(0))
        }

        /**
         * A clock or time-zone change shows in "today" at the latest this long after it happens, while a
         * screen stays open; leaving and coming back shows it at once.
         */
        const val MAX_DAY_CHECK_MS = 15L * 60L * 1000L

        /**
         * How long a screen waits before it reads the clock again for "today": a second past the next local
         * midnight of [now], or [MAX_DAY_CHECK_MS] if that is sooner. The screen reads the clock and zone
         * again after each wait and waits again, so a wait that ends on the same day is no dead end.
         */
        fun nextDayCheckMs(now: ZonedDateTime): Long {
            val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            val untilMidnight = Duration.between(now, midnight).toMillis().coerceAtLeast(0L) + 1_000L
            return untilMidnight.coerceAtMost(MAX_DAY_CHECK_MS)
        }
    }
}

// --- Queue items --------------------------------------------------------------------------------------

/** What one queue item says. Each status has one text on the screen. */
enum class QueueItemStatus(val icon: NotesIcon, val tone: ShepitTone, val needsUser: Boolean = false) {
    /** Waiting for its turn; the device is online. */
    QUEUED(NotesIcon.AUDIO_LINES, ShepitTone.NEUTRAL),

    /** Waiting for a connection: the queue retries by itself, so it stays neutral. */
    WAITING_FOR_NETWORK(NotesIcon.CLOUD_OFF, ShepitTone.NEUTRAL),

    /** An earlier attempt failed in a way a retry may fix; the queue retries with a backoff. */
    RETRY_PENDING(NotesIcon.REFRESH, ShepitTone.NEUTRAL),

    TRANSCRIBING(NotesIcon.LOADER, ShepitTone.TRANSCRIBING),

    /** The text is in and the note is about to be written. */
    WRITING(NotesIcon.FILE_TEXT, ShepitTone.NEUTRAL),

    /** The text is in and the folder refused it: the user has to look at the folder. */
    WAITING_FOR_FOLDER(NotesIcon.FOLDER_X, ShepitTone.NEEDS_ACTION, needsUser = true),

    /** The audio is gone from the queue folder. */
    AUDIO_MISSING(NotesIcon.TRIANGLE_ALERT, ShepitTone.NEEDS_ACTION, needsUser = true),

    /** The provider refused this audio for good. */
    REFUSED(NotesIcon.TRIANGLE_ALERT, ShepitTone.NEEDS_ACTION, needsUser = true),

    SAVED(NotesIcon.CHECK, ShepitTone.SAVED);

    /** The string this status shows as. */
    val textRes: Int
        get() = when (this) {
            QUEUED -> R.string.shepit_notes_status_queued
            WAITING_FOR_NETWORK -> R.string.shepit_notes_status_waiting_network
            RETRY_PENDING -> R.string.shepit_notes_status_retry_pending
            TRANSCRIBING -> R.string.shepit_notes_status_transcribing
            WRITING -> R.string.shepit_notes_status_writing
            WAITING_FOR_FOLDER -> R.string.shepit_notes_status_waiting_folder
            AUDIO_MISSING -> R.string.shepit_notes_status_audio_missing
            REFUSED -> R.string.shepit_notes_status_refused
            SAVED -> R.string.shepit_notes_status_saved
        }

    companion object {
        /**
         * The status of [item]. [online] is whether the device has a usable network, or null when that is
         * not known (then it is taken as online, which is what the queue assumes too).
         */
        fun of(item: VoiceNoteItem, online: Boolean?): QueueItemStatus = when (item.state) {
            VoiceNoteState.PENDING_TRANSCRIPTION -> when {
                online == false -> WAITING_FOR_NETWORK
                item.transcriptionAttempts > 0 && item.lastError != null -> RETRY_PENDING
                else -> QUEUED
            }
            VoiceNoteState.TRANSCRIBING -> TRANSCRIBING
            VoiceNoteState.PENDING_WRITE -> if (item.lastError == null) WRITING else WAITING_FOR_FOLDER
            VoiceNoteState.DONE -> SAVED
            VoiceNoteState.FAILED ->
                if (item.lastError == VoiceNoteProcessor.AUDIO_MISSING) AUDIO_MISSING else REFUSED
        }
    }
}

/**
 * One row of the queue screen. [attempts] is shown after the status text while the item still waits for
 * the provider and has been tried before.
 */
data class QueueRowModel(
    val id: Long,
    val moment: NotesMoment,
    val status: QueueItemStatus,
    val attempts: Int,
) {
    val showAttempts: Boolean
        get() = attempts > 0 && (status == QueueItemStatus.WAITING_FOR_NETWORK || status == QueueItemStatus.RETRY_PENDING)
}

/** A line of the error box: when, and the error verbatim as the provider or the folder gave it. */
data class ErrorLine(val moment: NotesMoment, val text: String)

/**
 * What a "Share" hands to another app: the transcripts that are in, and the audio of the rest.
 *
 * Text up to [INLINE_TEXT_LIMIT] characters travels inline as the share's text; longer text goes as a
 * `.txt` file ([textAsFile]), because an intent's extras pass through a Binder transaction whose buffer
 * (1 MB, shared by the whole process) a long queue would overflow. The limit is 32 000 characters, about
 * 64 KB in a Parcel (two bytes a character): a page of chat apps' own limits, and far under the buffer.
 */
data class SharePlan(val text: String?, val audioPaths: List<String>) {
    val isEmpty: Boolean get() = text == null && audioPaths.isEmpty()

    /** Whether [text] goes as a `.txt` file rather than inline. */
    val textAsFile: Boolean get() = text != null && text.length > INLINE_TEXT_LIMIT

    companion object {
        const val INLINE_TEXT_LIMIT = 32_000
    }
}

/** The queue screen. */
data class QueueScreenModel(
    /** Unfinished items, newest first. */
    val rows: List<QueueRowModel>,
    val errors: List<ErrorLine>,
    val share: SharePlan,
) {
    val waiting: Int get() = rows.size
    val canRetry: Boolean get() = rows.isNotEmpty()
    val canShare: Boolean get() = !share.isEmpty

    companion object {
        /**
         * [audioPresent] says whether a queued audio file is still there to share; items whose audio is
         * gone are left out of "Share".
         */
        fun of(
            items: List<VoiceNoteItem>,
            online: Boolean?,
            now: ZonedDateTime,
            audioPresent: (String) -> Boolean = { true },
        ): QueueScreenModel {
            val open = unfinished(items).sortedWith(compareByDescending<VoiceNoteItem> { it.capturedAtMillis }.thenByDescending { it.id })
            val rows = open.map {
                QueueRowModel(it.id, NotesMoment.of(it.capturedAt, now), QueueItemStatus.of(it, online), it.transcriptionAttempts)
            }
            val errors = open.mapNotNull { item ->
                item.lastError?.takeIf { it.isNotBlank() }?.let { ErrorLine(NotesMoment.of(item.capturedAt, now), it) }
            }
            return QueueScreenModel(rows, errors, sharePlan(items, audioPresent))
        }
    }
}

/** Items the queue still works on or that need the user: everything but [VoiceNoteState.DONE]. */
fun unfinished(items: List<VoiceNoteItem>): List<VoiceNoteItem> = items.filter { it.state != VoiceNoteState.DONE }

/**
 * What "Share" sends for a folder that cannot be reached: of the unfinished items, oldest first, the
 * transcript where there is one (separated by a blank line) and the audio file where there is none yet.
 * Audio that [audioPresent] says is gone is skipped: there is nothing left of that recording to send.
 */
fun sharePlan(items: List<VoiceNoteItem>, audioPresent: (String) -> Boolean = { true }): SharePlan {
    val open = unfinished(items).sortedWith(compareBy<VoiceNoteItem> { it.capturedAtMillis }.thenBy { it.id })
    val texts = open.mapNotNull { it.transcript?.trim()?.takeIf(String::isNotEmpty) }
    val audio = open.filter { it.transcript.isNullOrBlank() }.map { it.audioPath }.filter(audioPresent)
    return SharePlan(texts.takeIf { it.isNotEmpty() }?.joinToString("\n\n"), audio)
}

// --- The section's cards ------------------------------------------------------------------------------

/** The queue card of the section: one row that leads to the queue screen. */
data class QueueCardModel(val status: Status, val waiting: Int, val lastNote: NotesMoment?) {
    /** What the line under the count says. */
    enum class Subtitle { NEEDS_USER, LAST_NOTE, NO_NOTES_YET }

    val subtitle: Subtitle
        get() = when {
            status == Status.NEEDS_USER -> Subtitle.NEEDS_USER
            lastNote != null -> Subtitle.LAST_NOTE
            else -> Subtitle.NO_NOTES_YET
        }

    enum class Status(val icon: NotesIcon, val tone: ShepitTone) {
        EMPTY(NotesIcon.CHECK_CHECK, ShepitTone.NEUTRAL),
        WAITING(NotesIcon.AUDIO_LINES, ShepitTone.NEUTRAL),
        WAITING_FOR_NETWORK(NotesIcon.CLOUD_OFF, ShepitTone.NEUTRAL),
        TRANSCRIBING(NotesIcon.LOADER, ShepitTone.TRANSCRIBING),
        NEEDS_USER(NotesIcon.TRIANGLE_ALERT, ShepitTone.NEEDS_ACTION),
    }

    companion object {
        /**
         * The card for [items], with [lastNoteAt] the capture time of the newest written note, if any.
         * What needs the user wins over a running transcription, which wins over plain waiting.
         */
        fun of(items: List<VoiceNoteItem>, lastNoteAt: ZonedDateTime?, online: Boolean?, now: ZonedDateTime): QueueCardModel {
            val statuses = unfinished(items).map { QueueItemStatus.of(it, online) }
            val status = when {
                statuses.isEmpty() -> Status.EMPTY
                statuses.any { it.needsUser } -> Status.NEEDS_USER
                statuses.any { it == QueueItemStatus.TRANSCRIBING } -> Status.TRANSCRIBING
                statuses.any { it == QueueItemStatus.WAITING_FOR_NETWORK } -> Status.WAITING_FOR_NETWORK
                else -> Status.WAITING
            }
            return QueueCardModel(status, statuses.size, lastNoteAt?.let { NotesMoment.of(it, now) })
        }
    }
}

/** Whether the chosen folder can take notes, as far as it can be told without writing. */
enum class FolderAccess {
    WRITABLE,

    /** The persisted permission is gone: revoked, or never taken. */
    NO_PERMISSION,

    /** The folder does not answer: deleted, moved, or on storage that is not mounted. */
    UNREACHABLE,

    /** The folder answers but does not allow new files. */
    READ_ONLY,
}

/** The last "Test write" since the folder was chosen. */
sealed interface TestWrite {
    data object NotRun : TestWrite
    data object Running : TestWrite
    data object Passed : TestWrite
    data class Failed(val error: String) : TestWrite
}

/**
 * The last test write and the [access] the folder had when it started. The folder is looked at again
 * whenever the screen comes back; a different answer than at the start of the test makes its result stale.
 */
data class FolderTest(val result: TestWrite = TestWrite.NotRun, val access: FolderAccess? = null) {
    fun started(access: FolderAccess): FolderTest = FolderTest(TestWrite.Running, access)

    fun finished(result: TestWrite): FolderTest = copy(result = result)

    /** After the folder was looked at again and found [now]: the old result goes if the folder changed. */
    fun recheck(now: FolderAccess): FolderTest = when {
        result == TestWrite.Running || access == null || access == now -> this
        else -> FolderTest()
    }
}

/** The folder card: the readable path and one line of state. */
data class FolderCardModel(val label: FolderLabel, val status: Status, val error: String? = null) {
    enum class Status(val icon: NotesIcon, val tone: ShepitTone) {
        WRITABLE(NotesIcon.FOLDER_CHECK, ShepitTone.SAVED),
        TESTING(NotesIcon.LOADER, ShepitTone.NEUTRAL),
        TEST_PASSED(NotesIcon.FOLDER_CHECK, ShepitTone.SAVED),
        TEST_FAILED(NotesIcon.FOLDER_X, ShepitTone.NEEDS_ACTION),
        NO_PERMISSION(NotesIcon.FOLDER_X, ShepitTone.NEEDS_ACTION),
        UNREACHABLE(NotesIcon.FOLDER_X, ShepitTone.NEEDS_ACTION),
        READ_ONLY(NotesIcon.FOLDER_X, ShepitTone.NEEDS_ACTION);

        /** The string this status shows as. */
        val textRes: Int
            get() = when (this) {
                WRITABLE -> R.string.shepit_notes_folder_writable
                TESTING -> R.string.shepit_notes_folder_testing
                TEST_PASSED -> R.string.shepit_notes_folder_test_passed
                TEST_FAILED -> R.string.shepit_notes_folder_test_failed
                NO_PERMISSION -> R.string.shepit_notes_folder_no_permission
                UNREACHABLE -> R.string.shepit_notes_folder_unreachable
                READ_ONLY -> R.string.shepit_notes_folder_read_only
            }
    }

    companion object {
        /**
         * The current [access] decides while the folder cannot take notes: a test that passed earlier says
         * nothing about a folder deleted or a permission revoked since. While the folder is writable, a test
         * write says more than the check without writing, so its result wins. A failed test keeps its error
         * on the card either way.
         */
        fun of(label: FolderLabel, access: FolderAccess, test: TestWrite): FolderCardModel {
            val error = (test as? TestWrite.Failed)?.error
            return when {
                test == TestWrite.Running -> FolderCardModel(label, Status.TESTING)
                access == FolderAccess.NO_PERMISSION -> FolderCardModel(label, Status.NO_PERMISSION, error)
                access == FolderAccess.UNREACHABLE -> FolderCardModel(label, Status.UNREACHABLE, error)
                access == FolderAccess.READ_ONLY -> FolderCardModel(label, Status.READ_ONLY, error)
                test == TestWrite.Passed -> FolderCardModel(label, Status.TEST_PASSED)
                test is TestWrite.Failed -> FolderCardModel(label, Status.TEST_FAILED, error)
                else -> FolderCardModel(label, Status.WRITABLE)
            }
        }
    }
}

/** The folder as the user knows it, from the tree URI the system picker returned. */
sealed interface FolderLabel {
    /** A folder on device storage: its path from the root of the volume. */
    data class Path(val segments: List<String>) : FolderLabel {
        /** The last [keep] segments joined with " / ", after "… / " when some are left out. */
        fun display(keep: Int = 2): String {
            val shown = segments.takeLast(keep).joinToString(" / ")
            return if (segments.size > keep) "… / $shown" else shown
        }
    }

    /** The root of a storage volume: [primary] is the device's own storage, otherwise a card or a stick. */
    data class VolumeRoot(val primary: Boolean) : FolderLabel

    /** Any other provider: the folder's display name. */
    data class Name(val name: String) : FolderLabel

    companion object {
        const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

        /**
         * [authority] and [treeDocumentId] are the tree URI's authority and its decoded tree document id
         * (`primary:Documents/Obsidian/Inbox` on device storage); [displayName] is the folder's display
         * name, when the provider gives one.
         */
        fun of(authority: String?, treeDocumentId: String?, displayName: String?): FolderLabel {
            val id = treeDocumentId.orEmpty()
            if (authority == EXTERNAL_STORAGE_AUTHORITY && ':' in id) {
                val volume = id.substringBefore(':')
                val segments = id.substringAfter(':').split('/').filter { it.isNotBlank() }
                return if (segments.isEmpty()) VolumeRoot(primary = volume == "primary") else Path(segments)
            }
            displayName?.takeIf { it.isNotBlank() }?.let { return Name(it) }
            val tail = id.substringAfterLast('/').substringAfterLast(':')
            return Name(tail.ifBlank { id })
        }
    }
}
