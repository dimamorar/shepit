/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.recording

import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitState

/**
 * The notification channels. Each importance has its own channel, so the user can silence one without
 * the others, and the system files them where they belong (mockup section 08).
 */
enum class CaptureChannel {
    /** The ongoing recording. Shown on the lock screen with its actions, without sound or vibration. */
    RECORDING,

    /** Transcribing and waiting for the network: quiet, in the silent section. */
    PROGRESS,

    /** "Saved" and "not saved": shown on the lock screen without sound, then removed by themselves. */
    RESULT,

    /** The folder needs the user: the one notice with sound. */
    ATTENTION,
}

enum class NoticeKind { RECORDING, TRANSCRIBING, SAVED, WAITING_FOR_NETWORK, FOLDER_UNAVAILABLE, NOT_SAVED, LIMIT_REACHED }

/**
 * Which notification a notice is posted as. A notice replaces another in place only within one slot; moving
 * to another slot is a new notification, which is what lets "folder unavailable" sound when it appears even
 * though every notice is built to alert only once.
 */
enum class NoticeSlot {
    /** The capture service's foreground notification. */
    RECORDING,

    /** Transcribing and waiting for the network, updated in place. */
    STATUS,

    /** Folder unavailable. */
    ATTENTION,

    /** "Saved" and "not saved". */
    RESULT,

    /** A recording the safety limit ended. */
    LIMIT,
}

/** The screen a tap on the notice opens. */
enum class NoticeTarget {
    /** The Voice notes section, where the folder is chosen. */
    SECTION,

    /** The queue screen. */
    QUEUE,
}

enum class NoticeAction {
    /** Stop the recording and save it. */
    SAVE,

    /** Stop the recording and throw it away. */
    CANCEL,

    /** Run the queue now. */
    RETRY,

    /** Open the folder setting. */
    CHOOSE_FOLDER,
}

/** One notification, without its strings: the Android layer turns [kind] and the numbers into text. */
data class NoticeSpec(
    val kind: NoticeKind,
    val channel: CaptureChannel,
    val actions: List<NoticeAction> = emptyList(),
    /** Cannot be swiped away. */
    val ongoing: Boolean = false,
    /** A system chronometer counting up from this `elapsedRealtime`; null shows no timer. */
    val chronometerBaseMs: Long? = null,
    /** An indeterminate progress bar, "a bar without percent" in the mockup. */
    val indeterminateProgress: Boolean = false,
    /** Removed by the system after this long; null keeps it. */
    val timeoutMs: Long? = null,
    val mode: CaptureMode? = null,
    val paused: Boolean = false,
    /** The number of recordings the notice is about (waiting for the network or the folder). */
    val count: Int = 0,
    /** The length of the recording being transcribed, when known. */
    val durationMs: Long? = null,
    val fileName: String? = null,
    /** What a tap on the notice opens; null opens nothing. */
    val opens: NoticeTarget? = null,
)

/** What each notification says and offers, per state (mockup section 08, "Уведомление"). */
object CaptureNotices {

    /** How long "saved" and "not saved" stay before they remove themselves. */
    const val RESULT_TIMEOUT_MS = 5_000L

    fun slot(kind: NoticeKind): NoticeSlot = when (kind) {
        NoticeKind.RECORDING -> NoticeSlot.RECORDING
        NoticeKind.TRANSCRIBING, NoticeKind.WAITING_FOR_NETWORK -> NoticeSlot.STATUS
        NoticeKind.FOLDER_UNAVAILABLE -> NoticeSlot.ATTENTION
        NoticeKind.SAVED, NoticeKind.NOT_SAVED -> NoticeSlot.RESULT
        NoticeKind.LIMIT_REACHED -> NoticeSlot.LIMIT
    }

    /**
     * Whether the notice shows the system's timestamp ("Shepit · now", "Shepit · 14:51" in the mockup).
     * Every notice does except the recording, whose header holds its running clock instead, or nothing
     * while it starts or is paused.
     */
    fun showsTime(spec: NoticeSpec): Boolean = spec.kind != NoticeKind.RECORDING

    /** What the status notifier does when the status notice changes from [previous] to [next]. */
    data class StatusUpdate(
        /** A slot whose notice is gone now: cancel it. */
        val cancel: NoticeSlot?,
        /** The notice to post, in its own [slot]; null posts nothing. */
        val post: NoticeSpec?,
    )

    /**
     * Null when nothing changed. A notice in the same slot as before is an update in place, which does not
     * alert again; a notice in another slot is a new notification, and the old slot is cleared.
     */
    fun statusUpdate(previous: NoticeSpec?, next: NoticeSpec?): StatusUpdate? {
        if (previous == next) return null
        val previousSlot = previous?.let { slot(it.kind) }
        val nextSlot = next?.let { slot(it.kind) }
        return StatusUpdate(cancel = previousSlot?.takeIf { it != nextSlot }, post = next)
    }

    /**
     * The capture service's own ongoing notification. Starting and paused recordings show no running clock;
     * "Save" and "Cancel" are offered in every case, so a start that hangs can still be ended.
     */
    fun recording(status: ShepitStatus): NoticeSpec = NoticeSpec(
        kind = NoticeKind.RECORDING,
        channel = CaptureChannel.RECORDING,
        actions = listOf(NoticeAction.SAVE, NoticeAction.CANCEL),
        ongoing = true,
        chronometerBaseMs = status.chronometerBaseMs,
        mode = status.mode,
        paused = status.paused,
    )

    /**
     * The status notification for [status], or null when there is none to show: while recording the
     * service's own notification speaks, "saved" is an event ([saved]), and ready needs no notice.
     * [lastRecordingMs] is the length of the last recording handed to the queue, shown while one item is
     * transcribed.
     */
    fun status(status: ShepitStatus, lastRecordingMs: Long?): NoticeSpec? = when (status.state) {
        ShepitState.READY, ShepitState.RECORDING, ShepitState.SAVED -> null
        ShepitState.TRANSCRIBING -> NoticeSpec(
            kind = NoticeKind.TRANSCRIBING,
            channel = CaptureChannel.PROGRESS,
            indeterminateProgress = true,
            count = status.transcribingCount,
            durationMs = lastRecordingMs?.takeIf { status.transcribingCount == 1 },
            opens = NoticeTarget.QUEUE,
        )
        ShepitState.WAITING_FOR_NETWORK -> NoticeSpec(
            kind = NoticeKind.WAITING_FOR_NETWORK,
            channel = CaptureChannel.PROGRESS,
            actions = listOf(NoticeAction.RETRY),
            count = status.waitingForNetworkCount,
            opens = NoticeTarget.QUEUE,
        )
        ShepitState.FOLDER_UNAVAILABLE -> NoticeSpec(
            kind = NoticeKind.FOLDER_UNAVAILABLE,
            channel = CaptureChannel.ATTENTION,
            actions = listOf(NoticeAction.CHOOSE_FOLDER),
            count = status.waitingForFolderCount,
            opens = NoticeTarget.SECTION,
        )
    }

    fun saved(fileName: String): NoticeSpec = NoticeSpec(
        kind = NoticeKind.SAVED,
        channel = CaptureChannel.RESULT,
        timeoutMs = RESULT_TIMEOUT_MS,
        fileName = fileName,
    )

    /** A recording under a second, or one in which no words were heard (spec, edge case 3). */
    fun notSaved(): NoticeSpec = NoticeSpec(
        kind = NoticeKind.NOT_SAVED,
        channel = CaptureChannel.RESULT,
        timeoutMs = RESULT_TIMEOUT_MS,
    )

    /**
     * The safety limit ended a recording and saved it as a note (spec, edge case 4). Silent, and it stays
     * until swiped: the user was most likely away when it happened. A tap opens the queue, where the
     * recording waits for its transcript.
     */
    fun limitReached(): NoticeSpec = NoticeSpec(
        kind = NoticeKind.LIMIT_REACHED,
        channel = CaptureChannel.RESULT,
        opens = NoticeTarget.QUEUE,
    )
}
