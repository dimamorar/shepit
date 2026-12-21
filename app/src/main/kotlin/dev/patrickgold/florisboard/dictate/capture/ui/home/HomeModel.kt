/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui.home

import dev.patrickgold.florisboard.dictate.capture.notes.RecentNote
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteItem
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode
import dev.patrickgold.florisboard.dictate.capture.recording.ShepitStatus
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesMoment
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitState
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTone
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/*
 * What the home screen shows, as plain Kotlin (mockup 02). The state comes from the shared status
 * (ShepitStatusMapper, through CaptureStatusNotifier.status); nothing here decides one of the six states on
 * its own. This file only turns the status, the queue, the recent notes and the clock into the headline, the
 * cards, the list of today's notes and the one button; the screen resolves the strings and draws.
 */

/** What the app needs before a note can be recorded from the home screen. */
data class HomePreconditions(val microphone: Boolean, val folderChosen: Boolean)

/** The headline and its eyebrow. "Saved" reads as ready: the snack says what was saved (mockup 02 · 4). */
enum class HomeHeadline {
    READY,
    RECORDING,
    TRANSCRIBING,
    WAITING_FOR_NETWORK,
    FOLDER_UNAVAILABLE,
}

/** The line under the headline. */
enum class HomeSub {
    /** "Say it out loud. The note will appear in the Inbox folder." */
    READY,

    /** Ready, but no microphone permission: the button asks for it. */
    NEEDS_MICROPHONE,

    /** Ready, but no folder chosen: the button opens the folder choice. */
    NEEDS_FOLDER,
    TRANSCRIBING,
    WAITING_FOR_NETWORK,

    /** The chosen folder cannot be reached. */
    FOLDER_UNAVAILABLE,

    /** Transcripts wait for a folder and none is chosen (it was reset). */
    FOLDER_NOT_CHOSEN,

    /** The recording screen has no line under the timer. */
    NONE,
}

/** The one main button: it always names the action (docs/shepit/ui.md, "Rule for every surface"). */
enum class HomeButton {
    /** Starts a note through the trampoline. */
    NEW_NOTE,

    /** Asks for the microphone permission. */
    ALLOW_MICROPHONE,

    /** Opens the system folder picker. */
    CHOOSE_FOLDER,

    /** Stops and saves the running recording; a round "cancel" sits next to it. */
    SAVE,

    /**
     * The recording was asked for and the microphone is still opening. The dock looks as it does while
     * recording, so nothing moves when the recording begins, but "Save" and "cancel" are disabled: a stop now
     * has nothing to save, and the second tap of a double tap on "New note" lands right there.
     */
    STARTING,
}

/** The card under the headline, in the two states that have one (mockup 02 · 5 and 02 · 6). */
sealed interface HomeBanner {
    /** Neutral: recordings wait for a connection. "Retry" and a link to the queue. */
    data class WaitingForNetwork(val count: Int) : HomeBanner

    /** Amber: transcripts wait for the folder. "Choose folder" and "Share". */
    data class FolderUnavailable(val count: Int) : HomeBanner
}

/** The recording screen's timer (mockup 02 · 2). */
data class HomeRecording(
    val elapsedMs: Long,
    val paused: Boolean,
    /** Asked for and not recording yet: the microphone is still being opened. */
    val starting: Boolean,
    /** Where the recording goes: a note, or the focused field (a keyboard start). */
    val mode: CaptureMode,
) {
    val timerText: String get() = formatElapsed(elapsedMs)
}

/** How one of today's notes stands. */
enum class HomeNoteStatus(val tone: ShepitTone) {
    SAVED(ShepitTone.SAVED),

    /** Waiting for or at the provider; the text is shimmering lines. */
    TRANSCRIBING(ShepitTone.TRANSCRIBING),

    /** The text is in and the note is being written. */
    SAVING(ShepitTone.TRANSCRIBING),
    WAITING_FOR_NETWORK(ShepitTone.NEUTRAL),

    /** The provider failed; the queue tries again by itself. */
    WILL_RETRY(ShepitTone.NEUTRAL),

    /** The text is in and the folder cannot take it. */
    WAITING_FOR_FOLDER(ShepitTone.NEEDS_ACTION),

    /** The provider refused it or the audio is gone: the queue screen says more. */
    NOT_TRANSCRIBED(ShepitTone.NEEDS_ACTION),
}

/**
 * One of today's notes: a written note from the recent notes, or a recording still in the queue. [text] is
 * the user's words where there are any; without them the screen shows a placeholder for the [status].
 */
data class HomeNoteRow(
    val key: String,
    val capturedAtMillis: Long,
    val time: LocalTime,
    val status: HomeNoteStatus,
    val text: String?,
)

/** The home screen. */
data class HomeModel(
    /** One of the six states, as the shared status gives it. */
    val state: ShepitState,
    val headline: HomeHeadline,
    val sub: HomeSub,
    /** While [state] is [ShepitState.RECORDING]. */
    val recording: HomeRecording?,
    val banner: HomeBanner?,
    /** Today's notes, newest first. */
    val today: List<HomeNoteRow>,
    /** The file just written, for the snack; only in [ShepitState.SAVED]. */
    val savedFileName: String?,
    val button: HomeButton,
    /** Recordings that are not notes yet, for the "Voice notes" row: what the section's queue card counts. */
    val queueWaiting: Int,
) {
    /** The recording dock (cancel and "Save") instead of the single button. */
    val showCancel: Boolean get() = button == HomeButton.SAVE || button == HomeButton.STARTING

    /** Whether the dock's buttons take taps: not while the recording is still [HomeButton.STARTING]. */
    val buttonEnabled: Boolean get() = button != HomeButton.STARTING

    companion object {
        /**
         * The screen for [status] (the shared status), [queue] (every queue item, as `VoiceNotes.observeQueue`
         * gives it), [recent] (the recent notes, newest first), [now] for "today", and [nowElapsedMs], the
         * `elapsedRealtime` the recording's timer is read at.
         */
        fun of(
            status: ShepitStatus,
            queue: List<VoiceNoteItem>,
            recent: List<RecentNote>,
            now: ZonedDateTime,
            nowElapsedMs: Long,
            preconditions: HomePreconditions,
        ): HomeModel {
            val state = status.state
            val recording = if (state == ShepitState.RECORDING) recordingOf(status, nowElapsedMs) else null
            val headline = when (state) {
                ShepitState.READY, ShepitState.SAVED -> HomeHeadline.READY
                ShepitState.RECORDING -> HomeHeadline.RECORDING
                ShepitState.TRANSCRIBING -> HomeHeadline.TRANSCRIBING
                ShepitState.WAITING_FOR_NETWORK -> HomeHeadline.WAITING_FOR_NETWORK
                ShepitState.FOLDER_UNAVAILABLE -> HomeHeadline.FOLDER_UNAVAILABLE
            }
            val sub = when (state) {
                ShepitState.READY, ShepitState.SAVED -> when {
                    !preconditions.microphone -> HomeSub.NEEDS_MICROPHONE
                    !preconditions.folderChosen -> HomeSub.NEEDS_FOLDER
                    else -> HomeSub.READY
                }
                ShepitState.RECORDING -> HomeSub.NONE
                ShepitState.TRANSCRIBING -> HomeSub.TRANSCRIBING
                ShepitState.WAITING_FOR_NETWORK -> HomeSub.WAITING_FOR_NETWORK
                ShepitState.FOLDER_UNAVAILABLE ->
                    if (preconditions.folderChosen) HomeSub.FOLDER_UNAVAILABLE else HomeSub.FOLDER_NOT_CHOSEN
            }
            val banner = when (state) {
                ShepitState.WAITING_FOR_NETWORK -> HomeBanner.WaitingForNetwork(status.waitingForNetworkCount)
                ShepitState.FOLDER_UNAVAILABLE -> HomeBanner.FolderUnavailable(status.waitingForFolderCount)
                else -> null
            }
            val button = when {
                state == ShepitState.RECORDING && status.starting -> HomeButton.STARTING
                state == ShepitState.RECORDING -> HomeButton.SAVE
                !preconditions.microphone -> HomeButton.ALLOW_MICROPHONE
                !preconditions.folderChosen -> HomeButton.CHOOSE_FOLDER
                else -> HomeButton.NEW_NOTE
            }
            return HomeModel(
                state = state,
                headline = headline,
                sub = sub,
                recording = recording,
                banner = banner,
                today = todayRows(status, queue, recent, now, preconditions.folderChosen),
                savedFileName = status.savedFileName.takeIf { state == ShepitState.SAVED },
                button = button,
                queueWaiting = queue.count { it.state != VoiceNoteState.DONE },
            )
        }

        private fun recordingOf(status: ShepitStatus, nowElapsedMs: Long): HomeRecording {
            val base = status.chronometerBaseMs
            val elapsed = if (base != null) (nowElapsedMs - base).coerceAtLeast(0L) else status.recordingElapsedMs
            return HomeRecording(
                elapsedMs = elapsed,
                paused = status.paused,
                starting = status.starting,
                mode = status.mode ?: CaptureMode.NOTE,
            )
        }

        /**
         * Today's notes: the written ones from the recent notes, and the recordings still in the queue, each
         * with the status the shared status gives its kind of item. Whether the device is offline and whether
         * the folder is available are read back from the status's counts, so a row never contradicts the
         * headline: the mapper counts a recording as waiting for the network only while offline, and a
         * transcript without an error of its own as waiting for the folder only while the folder is unavailable.
         */
        internal fun todayRows(
            status: ShepitStatus,
            queue: List<VoiceNoteItem>,
            recent: List<RecentNote>,
            now: ZonedDateTime,
            folderChosen: Boolean,
        ): List<HomeNoteRow> {
            val offline = status.waitingForNetworkCount > 0
            val writesWithError = queue.count { it.state == VoiceNoteState.PENDING_WRITE && it.lastError != null }
            val folderUnavailable = !folderChosen || status.waitingForFolderCount > writesWithError

            val open = queue.filter { it.state != VoiceNoteState.DONE }
            val openIds = open.mapTo(HashSet()) { it.id }
            val rows = ArrayList<HomeNoteRow>()
            for (item in open) {
                val at = item.capturedAt
                if (NotesMoment.of(at, now).day != NotesMoment.Day.TODAY) continue
                val rowStatus = when (item.state) {
                    VoiceNoteState.TRANSCRIBING -> HomeNoteStatus.TRANSCRIBING
                    VoiceNoteState.PENDING_TRANSCRIPTION -> when {
                        offline -> HomeNoteStatus.WAITING_FOR_NETWORK
                        item.lastError != null -> HomeNoteStatus.WILL_RETRY
                        else -> HomeNoteStatus.TRANSCRIBING
                    }
                    VoiceNoteState.PENDING_WRITE ->
                        if (item.lastError != null || folderUnavailable) HomeNoteStatus.WAITING_FOR_FOLDER else HomeNoteStatus.SAVING
                    VoiceNoteState.FAILED -> HomeNoteStatus.NOT_TRANSCRIBED
                    VoiceNoteState.DONE -> continue
                }
                val text = item.transcript?.trim()?.takeIf { it.isNotEmpty() }
                    ?.takeIf { rowStatus == HomeNoteStatus.SAVING || rowStatus == HomeNoteStatus.WAITING_FOR_FOLDER }
                rows += HomeNoteRow("queue:${item.id}", item.capturedAtMillis, at.toLocalTime(), rowStatus, text)
            }
            for (note in recent) {
                // A note and its queue item are written in one transaction; the check only keeps a row from
                // showing twice if the two flows are read a moment apart.
                if (note.queueItemId in openIds) continue
                val at = Instant.ofEpochMilli(note.capturedAtMillis).atZone(zoneOf(note.zoneId))
                if (NotesMoment.of(at, now).day != NotesMoment.Day.TODAY) continue
                rows += HomeNoteRow("note:${note.id}", note.capturedAtMillis, at.toLocalTime(), HomeNoteStatus.SAVED, note.text)
            }
            return rows.sortedWith(compareByDescending<HomeNoteRow> { it.capturedAtMillis }.thenByDescending { it.key })
        }

        private fun zoneOf(id: String): ZoneId = try {
            ZoneId.of(id)
        } catch (e: DateTimeException) {
            ZoneId.systemDefault()
        }
    }
}

/** A recording's length as its timer shows it: "0:42", "12:05", "1:02:03". */
fun formatElapsed(ms: Long): String {
    val total = ms.coerceAtLeast(0L) / 1000L
    val hours = total / 3600L
    val minutes = (total / 60L) % 60L
    val seconds = total % 60L
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}

/**
 * The "Saved" snack's line: the folder's short name, then the file ("Inbox/2026-12-20-144200.md"); the file
 * alone while the folder's name is not known yet.
 */
fun savedNotePath(folderName: String?, fileName: String): String =
    if (folderName.isNullOrEmpty()) fileName else "$folderName/$fileName"

/**
 * How long until the recording timer, counted from the chronometer [base], shows its next whole second at
 * [nowMs]: just past that boundary, so a tick never lands a hair early and shows the old second again.
 */
fun delayToNextSecond(base: Long, nowMs: Long): Long {
    val intoSecond = Math.floorMod(nowMs - base, 1_000L)
    return 1_000L - intoSecond + TIMER_TICK_SLACK_MS
}

private const val TIMER_TICK_SLACK_MS = 5L

/** The keyboard row's state: whether the system has Shepit's keyboard on, and as the current one. */
enum class HomeKeyboard {
    ON,
    NOT_SELECTED,
    OFF;

    companion object {
        fun of(enabled: Boolean, selected: Boolean): HomeKeyboard = when {
            !enabled -> OFF
            !selected -> NOT_SELECTED
            else -> ON
        }
    }
}
