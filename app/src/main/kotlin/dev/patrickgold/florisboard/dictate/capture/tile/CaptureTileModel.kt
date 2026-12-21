/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.tile

import dev.patrickgold.florisboard.dictate.capture.recording.ShepitStatus
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitState

/** The three states Android gives a tile: `Tile.STATE_INACTIVE`, `STATE_ACTIVE`, `STATE_UNAVAILABLE`. */
enum class TileState { INACTIVE, ACTIVE, UNAVAILABLE }

/** The single-colour mark: still, or with the uneven bars of a live recording. */
enum class TileIcon { MARK, MARK_RECORDING }

/** The tile's second line, as mockup section 06 shows it. */
sealed interface TileSubtitle {
    /** Ready: "New note". */
    data object NewNote : TileSubtitle

    /** Recording: "Recording", then "Recording · 1 min" once a whole minute has passed. */
    data class Recording(val minutes: Long) : TileSubtitle

    /** A recording paused from the keyboard: "Paused", then "Paused · 1 min". */
    data class Paused(val minutes: Long) : TileSubtitle

    /** "Transcribing…" */
    data object Transcribing : TileSubtitle

    /** "Saved", for a few seconds after a note is written. */
    data object Saved : TileSubtitle

    /** Waiting for the network: "Queued: 2". */
    data class Queued(val count: Int) : TileSubtitle

    /** No folder chosen, or transcripts waiting for an unreachable one: "Folder needed". */
    data object FolderNeeded : TileSubtitle

    /** No microphone permission: "Microphone needed". */
    data object MicrophoneNeeded : TileSubtitle

    /** A call, or another dictation, holds the microphone: "Microphone busy". */
    data object MicrophoneBusy : TileSubtitle
}

/** What the tile shows. Its label is always the app's name. */
data class TileModel(val state: TileState, val icon: TileIcon, val subtitle: TileSubtitle)

/**
 * What the tile is drawn from. [status] is the shared status every surface shows; the rest is what only a
 * tap needs to know, read by the tile service when it draws.
 */
data class TileInputs(
    /** `CaptureStatusNotifier.status`. */
    val status: ShepitStatus,
    /** A notes folder is saved; see `CaptureRules.setupNeeds`. */
    val folderChosen: Boolean,
    /** The `RECORD_AUDIO` permission is granted. */
    val hasMicrophone: Boolean,
    /** The phone is in a call (the audio mode is a call mode). */
    val inCall: Boolean,
    /** A dictation the capture service does not own records (the keyboard as upstream, the floating button). */
    val otherDictation: Boolean,
)

/**
 * The one mapping from the shared status to the tile (mockup section 06, docs/shepit/ui.md). The tile adds no
 * state of its own: everything it says about recording and the queue comes from [ShepitStatus], and the
 * three inputs it adds decide only what a tap can do.
 *
 * Priority, highest first: a live recording (a tap stops it, so it wins over everything); the microphone held
 * elsewhere (a tap cannot work, so the tile is unavailable); setup a tap would open instead of recording (no
 * folder, then no microphone); then the shared status: transcribing, saved, folder needed, queued, ready.
 */
object CaptureTileModel {

    private const val MINUTE_MS = 60_000L

    /** The tile at [nowMs], an `elapsedRealtime` value: the recording's minutes are counted to it. */
    fun map(inputs: TileInputs, nowMs: Long): TileModel {
        val status = inputs.status
        if (status.state == ShepitState.RECORDING) {
            val minutes = elapsedMs(status, nowMs) / MINUTE_MS
            return TileModel(
                state = TileState.ACTIVE,
                icon = TileIcon.MARK_RECORDING,
                subtitle = if (status.paused) TileSubtitle.Paused(minutes) else TileSubtitle.Recording(minutes),
            )
        }
        if (inputs.inCall || inputs.otherDictation) {
            return TileModel(TileState.UNAVAILABLE, TileIcon.MARK, TileSubtitle.MicrophoneBusy)
        }
        val subtitle = when {
            !inputs.folderChosen -> TileSubtitle.FolderNeeded
            !inputs.hasMicrophone -> TileSubtitle.MicrophoneNeeded
            else -> when (status.state) {
                ShepitState.RECORDING -> TileSubtitle.Recording(0L) // handled above
                ShepitState.TRANSCRIBING -> TileSubtitle.Transcribing
                ShepitState.SAVED -> TileSubtitle.Saved
                // The folder is saved but unreachable: a tap still records into the queue (CaptureRules.setupNeeds).
                ShepitState.FOLDER_UNAVAILABLE -> TileSubtitle.FolderNeeded
                ShepitState.WAITING_FOR_NETWORK -> TileSubtitle.Queued(status.queuedCount)
                ShepitState.READY -> TileSubtitle.NewNote
            }
        }
        // Inactive even while transcribing: a new recording can start (mockup 06, "Расшифровка").
        return TileModel(TileState.INACTIVE, TileIcon.MARK, subtitle)
    }

    /**
     * The elapsed recording time at [nowMs] from the shared status: counted from the chronometer base while the
     * clock runs, the frozen time while paused or starting.
     */
    fun elapsedMs(status: ShepitStatus, nowMs: Long): Long =
        status.chronometerBaseMs?.let { (nowMs - it).coerceAtLeast(0L) } ?: status.recordingElapsedMs.coerceAtLeast(0L)

    /**
     * How long until the minute shown while recording changes, so the tile is redrawn once a minute and not
     * every second (a tile is not meant for per-second updates). Null when nothing on the tile changes with
     * time: no recording, or a paused one.
     */
    fun nextRefreshMs(status: ShepitStatus, nowMs: Long): Long? {
        if (status.state != ShepitState.RECORDING || status.chronometerBaseMs == null) return null
        val elapsed = elapsedMs(status, nowMs)
        return MINUTE_MS - elapsed % MINUTE_MS
    }

    /**
     * What, in the shared status, changes the tile while nobody looks at it. When it changes the tile service
     * asks the system to refresh the tile (`TileService.requestListeningState`). The minute of a recording is
     * left out: the tile is only listening while the shade is open, and then it counts the minutes itself.
     */
    fun refreshKey(status: ShepitStatus, folderChosen: Boolean): Any = listOf(
        status.state,
        status.paused,
        status.queuedCount,
        folderChosen,
    )
}

/**
 * The "Tile in the shade" row of the Voice notes section (mockup 03 · 1). Without the microphone permission
 * the row asks for it first, because neither the tile nor the widget can record without it, and the
 * trampoline sends a tap that needs it here.
 */
data class TileRowModel(val subtitle: Subtitle, val action: Action, val needsAction: Boolean) {

    enum class Subtitle {
        /** "Start from the lock screen". */
        LOCK_SCREEN,

        /** "Needs microphone access to record". */
        MICROPHONE,

        /** How to add the tile by hand, where Android has no dialog for it (before API 33). */
        HOW_TO_ADD,
    }

    enum class Action {
        /** "Allow": upstream's microphone request. */
        ALLOW_MICROPHONE,

        /** "Add": the system dialog that adds the tile. */
        ADD,

        /** The green "Added" chip. */
        ADDED,

        /** Nothing to press: the subtitle says how to add it. */
        NONE,
    }

    companion object {
        /**
         * [tileAdded]: what the app knows (`CaptureSettings.tileAdded`); Android has no query for it.
         * [canRequestAdd]: the system dialog exists (`StatusBarManager.requestAddTileService`, API 33).
         */
        fun of(hasMicrophone: Boolean, tileAdded: Boolean, canRequestAdd: Boolean): TileRowModel = when {
            !hasMicrophone -> TileRowModel(Subtitle.MICROPHONE, Action.ALLOW_MICROPHONE, needsAction = true)
            tileAdded -> TileRowModel(Subtitle.LOCK_SCREEN, Action.ADDED, needsAction = false)
            canRequestAdd -> TileRowModel(Subtitle.LOCK_SCREEN, Action.ADD, needsAction = false)
            else -> TileRowModel(Subtitle.HOW_TO_ADD, Action.NONE, needsAction = false)
        }
    }
}
