/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.widget

import dev.patrickgold.florisboard.dictate.capture.recording.ShepitStatus
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitState
import java.util.Locale

/** The two sizes that ship (docs/shepit/ui.md): the 2×1 capsule and the 2×2 card. 1×1 and 4×1 come later. */
enum class WidgetSize { CAPSULE, CARD }

/** The editor's first setting (mockup 05): paper and ink, the same inverted, or the system's wallpaper colours. */
enum class WidgetLook {
    LIGHT,
    DARK,
    WALLPAPER,
    ;

    companion object {
        val DEFAULT = LIGHT

        /** A stored value, or [DEFAULT] for nothing stored or a value this build does not know. */
        fun parse(stored: String?): WidgetLook = entries.firstOrNull { it.name == stored } ?: DEFAULT
    }
}

/** The editor's second setting (mockup 05): what the 2×2 card shows in its middle while nothing else is going on. */
enum class WidgetContent {
    LAST_NOTE,
    QUEUE,
    ;

    companion object {
        val DEFAULT = LAST_NOTE

        fun parse(stored: String?): WidgetContent = entries.firstOrNull { it.name == stored } ?: DEFAULT
    }
}

/** One placed widget's settings, kept per widget id. */
data class WidgetChoice(val look: WidgetLook = WidgetLook.DEFAULT, val content: WidgetContent = WidgetContent.DEFAULT)

/** The newest of the notes the app keeps (`VoiceNotes.observeRecentNotes`). */
data class WidgetNote(val text: String, val capturedAtMillis: Long, val zoneId: String)

/**
 * What the widget is drawn from. [status] is the shared status every surface shows; the rest is what only the
 * widget needs: whether a tap could record, the folder's own name and the last note.
 */
data class WidgetInputs(
    /** `CaptureStatusNotifier.status`. */
    val status: ShepitStatus,
    /** A notes folder is saved, reachable or not; see `CaptureRules.setupNeeds`. */
    val folderChosen: Boolean,
    /** The `RECORD_AUDIO` permission is granted. */
    val hasMicrophone: Boolean,
    /** The folder's own name ("Inbox"), or null for no folder or the root of a volume. */
    val folderName: String?,
    /** The newest note, or null before the first one. */
    val lastNote: WidgetNote?,
)

/** The colour of the whole widget: paper, ember while recording, amber when the user must act. */
enum class WidgetTone { PAPER, RECORDING, NEEDS_ACTION }

/** Where a tap on the widget goes. */
enum class WidgetTap {
    /** `CaptureTrampolineActivity` in `CaptureMode.NOTE`: start, stop and save, or setup. */
    TRAMPOLINE,

    /** The Voice notes section, where the folder is chosen again. */
    VOICE_NOTES,
}

/** What a tap does, said as the action: the card's button and the widget's spoken label. */
enum class WidgetAction { NEW_NOTE, SAVE, CHOOSE_FOLDER, ALLOW_MICROPHONE }

/** The drawables the widget uses: Lucide icons and the stop square. */
enum class WidgetGlyph { MIC, STOP, FOLDER_X, FOLDER_OPEN, LOADER, CLOUD_OFF, CHECK }

/** The colour of a small line of text. */
enum class LineColor { SECONDARY, OK, WARN }

/** The recording time: a running system chronometer, or a frozen value while paused or starting. */
sealed interface WidgetTimer {
    /** An `elapsedRealtime` base for `RemoteViews.setChronometer`; the system counts from it. */
    data class Running(val baseMs: Long) : WidgetTimer

    /** The time to show as text; nothing counts. */
    data class Frozen(val elapsedMs: Long) : WidgetTimer
}

/** The 2×1 capsule's first line. */
sealed interface CapsuleTitle {
    /** "Note". */
    data object Note : CapsuleTitle

    /** "Folder". */
    data object Folder : CapsuleTitle

    /** "Microphone". */
    data object Microphone : CapsuleTitle

    /** The recording time, in place of a title. */
    data class Time(val timer: WidgetTimer) : CapsuleTitle
}

/** The 2×1 capsule's second line. */
sealed interface CapsuleLine {
    /** The folder's own name: "Inbox". */
    data class FolderName(val name: String) : CapsuleLine

    /** "New note", when the folder has no name worth showing. */
    data object NewNote : CapsuleLine

    data object Recording : CapsuleLine

    data object Paused : CapsuleLine

    /** "Transcribing…" */
    data object Transcribing : CapsuleLine

    /** "2 wait for network". */
    data class WaitingForNetwork(val count: Int) : CapsuleLine

    data object Saved : CapsuleLine

    /** "Choose again": the saved folder cannot be reached. */
    data object ChooseAgain : CapsuleLine

    /** "Choose": no folder saved. */
    data object Choose : CapsuleLine

    /** "Allow": no microphone permission. */
    data object Allow : CapsuleLine
}

/** The 2×1 capsule (mockup 04, `.w21`): a round button, a title and a line. */
data class CapsuleModel(
    val tone: WidgetTone,
    val button: WidgetGlyph,
    val title: CapsuleTitle,
    val line: CapsuleLine,
    val lineIcon: WidgetGlyph? = null,
    val lineColor: LineColor = LineColor.SECONDARY,
    val action: WidgetAction,
    val tap: WidgetTap,
)

/** The first word of the card's header. */
enum class CardTitle { APP, RECORDING, PAUSED }

/** What sits at the end of the card's header. */
sealed interface CardTrailing {
    /** When the last note was taken: the time today, the date before. */
    data class NoteTime(val capturedAtMillis: Long, val zoneId: String) : CardTrailing

    /** Where the running recording goes: "Inbox". */
    data class FolderName(val name: String) : CardTrailing
}

data class CardHeader(val title: CardTitle, val trailing: CardTrailing? = null)

/** The large line in the card's middle. */
sealed interface CardHeadline {
    /** "2 in queue". */
    data class Queued(val count: Int) : CardHeadline

    data object QueueEmpty : CardHeadline

    data object FolderNeeded : CardHeadline

    data object MicrophoneNeeded : CardHeadline
}

/** The small line under [CardHeadline]. */
sealed interface CardDetail {
    data object WaitingForNetwork : CardDetail

    data object Transcribing : CardDetail

    data object Saved : CardDetail

    data object NothingWaits : CardDetail

    /** "1 note waits, its text is safe": transcripts waiting for the folder. */
    data class NotesWaiting(val count: Int) : CardDetail

    /** "Choose where notes go": no folder saved. */
    data object ChooseFolder : CardDetail

    /** "Needs microphone access to record". */
    data object MicrophoneAccess : CardDetail
}

/** The card's middle. */
sealed interface CardBody {
    /** The first lines of the last note. */
    data class Note(val text: String) : CardBody

    /** No note yet. */
    data object NoNotes : CardBody

    /** The recording time, large, over a still waveform. */
    data class Timer(val timer: WidgetTimer) : CardBody

    /** "Transcribing" with two placeholder lines where the note's text will be. */
    data object Transcribing : CardBody

    data class Big(
        val headline: CardHeadline,
        val detail: CardDetail,
        val detailIcon: WidgetGlyph? = null,
        val detailColor: LineColor = LineColor.SECONDARY,
    ) : CardBody
}

/** The 2×2 card (mockup 04, `.w22`): a header, a middle and one wide button. */
data class CardModel(
    val tone: WidgetTone,
    val header: CardHeader,
    val body: CardBody,
    val action: WidgetAction,
    val buttonGlyph: WidgetGlyph,
    val tap: WidgetTap,
)

/**
 * The one mapping from the shared status to the widget (mockup section 04, docs/shepit/ui.md). Like the tile,
 * the widget adds no state of its own: recording and the queue come from [ShepitStatus]; the inputs it adds
 * decide what a tap can do and fill in the folder's name and the last note.
 *
 * Priority, highest first: a live recording (a tap saves it); setup a tap would open instead of recording (no
 * folder, then no microphone); then the shared status: folder unavailable, transcribing, saved, waiting for
 * the network, ready. The shared status already ranks transcribing and saved above an unavailable folder.
 */
object CaptureWidgetModel {

    /** The situations the widget tells apart, one step above the six states. */
    private enum class Situation {
        RECORDING,
        NEEDS_FOLDER,
        NEEDS_MICROPHONE,
        FOLDER_UNAVAILABLE,
        TRANSCRIBING,
        SAVED,
        WAITING_FOR_NETWORK,
        READY,
    }

    private fun situation(inputs: WidgetInputs): Situation {
        val status = inputs.status
        return when {
            status.state == ShepitState.RECORDING -> Situation.RECORDING
            !inputs.folderChosen -> Situation.NEEDS_FOLDER
            !inputs.hasMicrophone -> Situation.NEEDS_MICROPHONE
            else -> when (status.state) {
                ShepitState.RECORDING -> Situation.RECORDING // handled above
                ShepitState.FOLDER_UNAVAILABLE -> Situation.FOLDER_UNAVAILABLE
                ShepitState.TRANSCRIBING -> Situation.TRANSCRIBING
                ShepitState.SAVED -> Situation.SAVED
                ShepitState.WAITING_FOR_NETWORK -> Situation.WAITING_FOR_NETWORK
                ShepitState.READY -> Situation.READY
            }
        }
    }

    /** The running chronometer's base, or the frozen time while paused or still starting. */
    fun timer(status: ShepitStatus): WidgetTimer =
        status.chronometerBaseMs?.let { WidgetTimer.Running(it) } ?: WidgetTimer.Frozen(status.recordingElapsedMs.coerceAtLeast(0L))

    /** The 2×1 capsule. It has no room for the last note, so [WidgetContent] does not apply to it. */
    fun capsule(inputs: WidgetInputs): CapsuleModel {
        val status = inputs.status
        val ready = CapsuleModel(
            tone = WidgetTone.PAPER,
            button = WidgetGlyph.MIC,
            title = CapsuleTitle.Note,
            line = inputs.folderName?.let { CapsuleLine.FolderName(it) } ?: CapsuleLine.NewNote,
            action = WidgetAction.NEW_NOTE,
            tap = WidgetTap.TRAMPOLINE,
        )
        return when (situation(inputs)) {
            Situation.RECORDING -> CapsuleModel(
                tone = WidgetTone.RECORDING,
                button = WidgetGlyph.STOP,
                title = CapsuleTitle.Time(timer(status)),
                line = if (status.paused) CapsuleLine.Paused else CapsuleLine.Recording,
                action = WidgetAction.SAVE,
                tap = WidgetTap.TRAMPOLINE,
            )
            // The trampoline names what is missing and opens the Voice notes section.
            Situation.NEEDS_FOLDER -> needsAction(CapsuleTitle.Folder, CapsuleLine.Choose, WidgetAction.CHOOSE_FOLDER, WidgetTap.TRAMPOLINE)
            Situation.NEEDS_MICROPHONE ->
                needsAction(CapsuleTitle.Microphone, CapsuleLine.Allow, WidgetAction.ALLOW_MICROPHONE, WidgetTap.TRAMPOLINE)
            Situation.FOLDER_UNAVAILABLE ->
                needsAction(CapsuleTitle.Folder, CapsuleLine.ChooseAgain, WidgetAction.CHOOSE_FOLDER, WidgetTap.VOICE_NOTES)
            Situation.TRANSCRIBING -> ready.copy(line = CapsuleLine.Transcribing)
            Situation.SAVED -> ready.copy(line = CapsuleLine.Saved, lineIcon = WidgetGlyph.CHECK, lineColor = LineColor.OK)
            Situation.WAITING_FOR_NETWORK -> ready.copy(
                line = CapsuleLine.WaitingForNetwork(status.waitingForNetworkCount),
                lineIcon = WidgetGlyph.CLOUD_OFF,
            )
            Situation.READY -> ready
        }
    }

    private fun needsAction(title: CapsuleTitle, line: CapsuleLine, action: WidgetAction, tap: WidgetTap) = CapsuleModel(
        tone = WidgetTone.NEEDS_ACTION,
        button = WidgetGlyph.FOLDER_X.takeIf { action == WidgetAction.CHOOSE_FOLDER } ?: WidgetGlyph.MIC,
        title = title,
        line = line,
        lineColor = LineColor.WARN,
        action = action,
        tap = tap,
    )

    /** The 2×2 card; [content] picks its middle while nothing more pressing is going on. */
    fun card(inputs: WidgetInputs, content: WidgetContent): CardModel {
        val status = inputs.status
        val noteTime = inputs.lastNote?.let { CardTrailing.NoteTime(it.capturedAtMillis, it.zoneId) }
        val newNote = CardModel(
            tone = WidgetTone.PAPER,
            header = CardHeader(CardTitle.APP, noteTime),
            body = lastNote(inputs),
            action = WidgetAction.NEW_NOTE,
            buttonGlyph = WidgetGlyph.MIC,
            tap = WidgetTap.TRAMPOLINE,
        )
        return when (situation(inputs)) {
            Situation.RECORDING -> CardModel(
                tone = WidgetTone.RECORDING,
                header = CardHeader(
                    title = if (status.paused) CardTitle.PAUSED else CardTitle.RECORDING,
                    trailing = inputs.folderName?.let { CardTrailing.FolderName(it) },
                ),
                body = CardBody.Timer(timer(status)),
                action = WidgetAction.SAVE,
                buttonGlyph = WidgetGlyph.STOP,
                tap = WidgetTap.TRAMPOLINE,
            )
            Situation.NEEDS_FOLDER -> CardModel(
                tone = WidgetTone.NEEDS_ACTION,
                header = CardHeader(CardTitle.APP),
                body = CardBody.Big(CardHeadline.FolderNeeded, CardDetail.ChooseFolder, detailColor = LineColor.WARN),
                action = WidgetAction.CHOOSE_FOLDER,
                buttonGlyph = WidgetGlyph.FOLDER_OPEN,
                tap = WidgetTap.TRAMPOLINE,
            )
            Situation.NEEDS_MICROPHONE -> CardModel(
                tone = WidgetTone.NEEDS_ACTION,
                header = CardHeader(CardTitle.APP),
                body = CardBody.Big(CardHeadline.MicrophoneNeeded, CardDetail.MicrophoneAccess, detailColor = LineColor.WARN),
                action = WidgetAction.ALLOW_MICROPHONE,
                buttonGlyph = WidgetGlyph.MIC,
                tap = WidgetTap.TRAMPOLINE,
            )
            Situation.FOLDER_UNAVAILABLE -> CardModel(
                tone = WidgetTone.NEEDS_ACTION,
                header = CardHeader(CardTitle.APP),
                body = CardBody.Big(
                    CardHeadline.FolderNeeded,
                    CardDetail.NotesWaiting(status.waitingForFolderCount),
                    detailColor = LineColor.WARN,
                ),
                action = WidgetAction.CHOOSE_FOLDER,
                buttonGlyph = WidgetGlyph.FOLDER_OPEN,
                tap = WidgetTap.VOICE_NOTES,
            )
            Situation.TRANSCRIBING -> newNote.copy(
                body = when (content) {
                    WidgetContent.LAST_NOTE -> CardBody.Transcribing
                    WidgetContent.QUEUE -> CardBody.Big(
                        CardHeadline.Queued(status.queuedCount),
                        CardDetail.Transcribing,
                        detailIcon = WidgetGlyph.LOADER,
                    )
                },
            )
            Situation.SAVED -> newNote.copy(
                body = when (content) {
                    WidgetContent.LAST_NOTE -> lastNote(inputs)
                    WidgetContent.QUEUE -> CardBody.Big(
                        queueHeadline(status.queuedCount),
                        CardDetail.Saved,
                        detailIcon = WidgetGlyph.CHECK,
                        detailColor = LineColor.OK,
                    )
                },
            )
            // The same for both settings, as in mockup 04: the queue is what matters now.
            Situation.WAITING_FOR_NETWORK -> newNote.copy(
                body = CardBody.Big(
                    CardHeadline.Queued(status.queuedCount),
                    CardDetail.WaitingForNetwork,
                    detailIcon = WidgetGlyph.CLOUD_OFF,
                ),
            )
            Situation.READY -> when (content) {
                WidgetContent.LAST_NOTE -> newNote
                WidgetContent.QUEUE -> newNote.copy(
                    body = CardBody.Big(queueHeadline(status.queuedCount), CardDetail.NothingWaits),
                )
            }
        }
    }

    private fun lastNote(inputs: WidgetInputs): CardBody =
        inputs.lastNote?.text?.trim()?.takeIf { it.isNotEmpty() }?.let { CardBody.Note(it) } ?: CardBody.NoNotes

    private fun queueHeadline(count: Int): CardHeadline = if (count > 0) CardHeadline.Queued(count) else CardHeadline.QueueEmpty

    /**
     * A frozen time as the system chronometer writes a running one, so pausing does not change how it reads:
     * `00:42`, `12:05`, and `1:02:03` from an hour on (`DateUtils.formatElapsedTime`).
     */
    fun timerText(elapsedMs: Long): String {
        val total = elapsedMs.coerceAtLeast(0L) / 1000L
        val hours = total / 3600L
        val minutes = (total % 3600L) / 60L
        val seconds = total % 60L
        return if (hours > 0) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
        }
    }
}

/**
 * The "Widget" row of the Voice notes section's launch card (mockup 03 · 1). "Add" opens the system's pin
 * dialog where the launcher offers one; "Added" shows once at least one widget is placed.
 */
data class WidgetRowModel(val subtitle: Subtitle, val action: Action) {

    enum class Subtitle {
        /** "A button on the home screen". */
        HOME_SCREEN,

        /** How to add the widget by hand, where the launcher has no pin dialog. */
        HOW_TO_ADD,
    }

    enum class Action {
        /** "Add": `AppWidgetManager.requestPinAppWidget`. */
        ADD,

        /** The green "Added" chip. */
        ADDED,

        /** Nothing to press: the subtitle says how. */
        NONE,
    }

    companion object {
        /** [placed]: at least one widget of either size is on a home screen. [canPin]: `isRequestPinAppWidgetSupported`. */
        fun of(placed: Boolean, canPin: Boolean): WidgetRowModel = when {
            placed -> WidgetRowModel(Subtitle.HOME_SCREEN, Action.ADDED)
            canPin -> WidgetRowModel(Subtitle.HOME_SCREEN, Action.ADD)
            else -> WidgetRowModel(Subtitle.HOW_TO_ADD, Action.NONE)
        }
    }
}
