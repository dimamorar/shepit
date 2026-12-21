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

/**
 * The decisions of the one recording coordinator, as plain Kotlin: who may start, what a second tap does,
 * where a stopped recording goes, and when a recording is too short to keep.
 *
 * The rule that only one recorder exists is upstream's own: every recording, the capture service's
 * included, runs through `DictateController`, which refuses a second start (`canStartRecording`,
 * `RecognitionStart.BUSY`). These rules decide what the capture service asks of it.
 */
object CaptureRules {

    /** A start that has not produced a running recorder after this long is given up. */
    const val START_TIMEOUT_MS = 10_000L

    /**
     * A second tap on the keyboard's record button inside this window, while its first tap is still on its
     * way through the trampoline, is swallowed rather than taken for a second start. Once the trampoline has
     * handled the first tap the window closes ([KeyboardLaunch]), so a retry after a refused start works.
     */
    const val KEYBOARD_DEBOUNCE_MS = 2_000L

    /**
     * How long the trampoline stays in front waiting for the service to report that it is in the foreground
     * (or that it was refused). Android 14 and later check the "while in use" microphone condition when
     * `startForeground` runs, so the trampoline must still be in front then. On a phone that is not starved
     * the report takes well under half a second (service creation plus one main-thread message); three
     * seconds covers a cold service on a slow, busy phone, and is short enough that a start that hangs
     * leaves the transparent window up only briefly. The platform itself allows up to ten seconds between
     * `startForegroundService` and `startForeground`; a report that comes later than this is refused at worst,
     * and the start then ends with a short notice instead of a crash.
     */
    const val TRAMPOLINE_WAIT_MS = 3_000L

    /** The partial wake lock's own timeout: the safety net if every other stop path failed (spec, Module A). */
    const val WAKE_LOCK_TIMEOUT_MS = 60L * 60L * 1000L

    /**
     * A recording still running this long after the wake lock was taken is stopped and saved as a note,
     * half a minute before the wake lock runs out, so the timeout ends a recording by saving it and never by
     * dropping it. Spec, edge case 4: of "split into chunks" and "cap with an automatic save and a notice",
     * this is the cap. The queue sends the whole file, as upstream does for a long keyboard recording.
     */
    const val RECORDING_LIMIT_MS = WAKE_LOCK_TIMEOUT_MS - 30_000L

    /** Upstream's recorder writes 16 kHz mono 16-bit PCM: this many bytes is one second of audio. */
    const val PCM_BYTES_PER_SECOND = 16_000L * 2L

    /** Whether a recording through the service is starting or running at [nowMs]. */
    fun isActive(state: CaptureState, nowMs: Long): Boolean = when (state) {
        CaptureState.Idle -> false
        is CaptureState.Starting -> !startExpired(state, nowMs)
        is CaptureState.Recording -> true
    }

    fun startExpired(state: CaptureState.Starting, nowMs: Long): Boolean =
        nowMs - state.requestedAtMs >= START_TIMEOUT_MS

    /**
     * The mode a stop of upstream's running recording is routed by, or null when that recording is not the
     * session's. A session owns the recording while it is starting as well as while it records: the session
     * learns that upstream records a moment after upstream does, and a stop in between is still its own.
     */
    fun sessionMode(state: CaptureState, nowMs: Long): CaptureMode? = when (state) {
        CaptureState.Idle -> null
        is CaptureState.Starting -> state.mode.takeIf { isActive(state, nowMs) }
        is CaptureState.Recording -> state.mode
    }

    /** What the capture service does when a start request reaches it. */
    enum class ServiceStart {
        /** A start is pending: the service records, in the mode that start asked for. */
        BEGIN,

        /**
         * No start is pending: it was cancelled, or ended, before the service ran. The service only meets the
         * platform's foreground contract and leaves: no recording, no notification left behind.
         */
        REFUSE,

        /** The start ran out of time ([START_TIMEOUT_MS]) before the service ran: it is ended, with a short error. */
        EXPIRED,
    }

    /**
     * Whether a start request that reaches the service may still record. Every start path (the trampoline,
     * for the keyboard, the tile, the widget and the home screen alike) sets [CaptureState.Starting] before it
     * starts the service, so a request that finds no pending start is a late one: the user cancelled the start,
     * or it failed, while the service was still on its way. It must not open the microphone.
     */
    fun onServiceStart(state: CaptureState, nowMs: Long): ServiceStart = when (state) {
        is CaptureState.Starting -> if (startExpired(state, nowMs)) ServiceStart.EXPIRED else ServiceStart.BEGIN
        // Idle: nothing pending. Recording: already begun by an earlier request; never a second start.
        CaptureState.Idle, is CaptureState.Recording -> ServiceStart.REFUSE
    }

    /** Where a start stands while the session is [CaptureState.Starting]. */
    enum class StartCheck {
        /** Upstream is still opening the microphone. */
        WAIT,

        /** Upstream records: the session follows its state from here; the start check is done. */
        RECORDING,

        /** Upstream recorded and has already been stopped or cancelled: the session ends without an error. */
        ENDED,

        /** Upstream gave up before its recorder ran (no microphone, a failed start): a short error. */
        GAVE_UP,

        /** Upstream is still starting after [START_TIMEOUT_MS]: its start is cancelled, with a short error. */
        EXPIRED,
    }

    /**
     * - [upstreamRecording]: upstream's state is a recording.
     * - [upstreamCanStart]: upstream's `canStartRecording()`, true once its start job is over and nothing runs.
     * - [recorderOpened]: upstream's recorder opened the microphone during this session.
     * - [expired]: [startExpired].
     */
    fun checkStart(
        upstreamRecording: Boolean,
        upstreamCanStart: Boolean,
        recorderOpened: Boolean,
        expired: Boolean,
    ): StartCheck = when {
        upstreamRecording -> StartCheck.RECORDING
        upstreamCanStart && recorderOpened -> StartCheck.ENDED
        upstreamCanStart -> StartCheck.GAVE_UP
        expired -> StartCheck.EXPIRED
        else -> StartCheck.WAIT
    }

    /** Whether the trampoline may finish: the service is not still on its way into the foreground. */
    fun trampolineMayFinish(start: ForegroundStart): Boolean = start != ForegroundStart.PENDING

    /** What the trampoline does when it is opened. */
    enum class TrampolineAction {
        /** Start the capture service. */
        START,

        /** A recording through the service is running: stop it and save it (spec, edge case 2). */
        STOP,

        /** A start is already on its way; a second one would only race it. */
        IGNORE,

        /** Another dictation (the floating button, voice input, a push-to-talk hold) owns the microphone. */
        BUSY,

        /**
         * A start that cannot work yet ([setupNeeds]): the service is not started; the trampoline asks to unlock
         * and opens the Voice notes section, where the missing piece is set up.
         */
        SETUP,
    }

    /** What a "save to file" start needs before it can record. */
    enum class SetupNeed {
        /** The `RECORD_AUDIO` permission. */
        MICROPHONE,

        /** A notes folder was never chosen, or was reset. */
        FOLDER,
    }

    /**
     * What a start in [mode] still needs. Only [CaptureMode.NOTE] (the tile, the widget, the home screen) is
     * checked: the keyboard's [CaptureMode.FIELD] start keeps slice 2's behaviour, a short notice without the
     * microphone and no folder needed to record.
     *
     * [folderChosen] is whether a folder is saved at all, not whether it is reachable now. No folder saved is
     * setup: a note has nowhere to go and only the user can name a place. A folder that is saved but cannot be
     * reached (its permission revoked, the folder deleted, the storage unmounted) does not block a start: the
     * recording is transcribed and waits in the queue as `PENDING_WRITE`, and the "folder unavailable"
     * notification leads to the folder setting (spec, edge case 5). A tap must never lose a thought because
     * of a folder problem that can be fixed afterwards.
     */
    fun setupNeeds(mode: CaptureMode, hasMicrophone: Boolean, folderChosen: Boolean): Set<SetupNeed> {
        if (mode != CaptureMode.NOTE) return emptySet()
        return buildSet {
            if (!hasMicrophone) add(SetupNeed.MICROPHONE)
            if (!folderChosen) add(SetupNeed.FOLDER)
        }
    }

    /**
     * [dictationCanStart] is upstream's `DictateController.canStartRecording()`: false while any dictation
     * records, starts, transcribes or rewords. [setup] is [setupNeeds] for the request: a start that needs
     * setup becomes [TrampolineAction.SETUP]; a stop never does, so a running recording is always saved.
     */
    fun onTrampoline(
        state: CaptureState,
        nowMs: Long,
        dictationCanStart: Boolean,
        setup: Set<SetupNeed> = emptySet(),
    ): TrampolineAction = when {
        state is CaptureState.Recording -> TrampolineAction.STOP
        isActive(state, nowMs) -> TrampolineAction.IGNORE
        !dictationCanStart -> TrampolineAction.BUSY
        setup.isNotEmpty() -> TrampolineAction.SETUP
        else -> TrampolineAction.START
    }

    /** What a tap on the keyboard's record button does when upstream would start a recording. */
    enum class KeyboardStart {
        /** Upstream records by itself, as it always has. */
        UPSTREAM,

        /** The recording starts through the trampoline and the capture service. */
        LAUNCH_TRAMPOLINE,

        /** A start through the service is already under way; this tap is a repeat of it. */
        SWALLOW,
    }

    /**
     * - [settingOn]: the "Background recording" setting. Off, nothing changes.
     * - [instantRecordingOn]: upstream's instant recording starts a recording on every keyboard open. Moved
     *   into the background, each of those would keep the microphone open after the keyboard closes, so
     *   with instant recording on the keyboard keeps upstream's behaviour.
     * - [serviceDriving]: the call is the capture service starting its own recording through upstream.
     * - [lastLaunchAtMs]: [KeyboardLaunch.pendingAtMs], a launch the trampoline has not handled yet.
     */
    fun onKeyboardStart(
        settingOn: Boolean,
        instantRecordingOn: Boolean,
        serviceDriving: Boolean,
        state: CaptureState,
        nowMs: Long,
        lastLaunchAtMs: Long?,
    ): KeyboardStart = when {
        !settingOn || instantRecordingOn || serviceDriving -> KeyboardStart.UPSTREAM
        isActive(state, nowMs) -> KeyboardStart.SWALLOW
        lastLaunchAtMs != null && nowMs - lastLaunchAtMs in 0L until KEYBOARD_DEBOUNCE_MS -> KeyboardStart.SWALLOW
        else -> KeyboardStart.LAUNCH_TRAMPOLINE
    }

    /** Where a stopped recording goes. */
    enum class StopRoute {
        /** Upstream transcribes it into the focused field: rewording, prompts and history as upstream. */
        FIELD,

        /** It is queued as a voice note. */
        NOTE,
    }

    /**
     * What the phone says at the moment of a stop, read by the Android layer. Each one can be stale on its
     * own while the screen turns off or the keyguard comes up, so a field-mode recording goes into the field
     * only when all of them agree that the user is looking at it.
     */
    data class FieldCheck(
        /** `PowerManager.isInteractive`: the screen is on. */
        val interactive: Boolean,
        /** `KeyguardManager.isKeyguardLocked`: the lock screen is showing, secure or not. */
        val keyguardLocked: Boolean,
        /** The keyboard's window is shown. */
        val keyboardShown: Boolean,
        /** The keyboard has an input connection. */
        val inputConnection: Boolean,
        /**
         * The connection is a text editor, not a raw key-event view (`TYPE_NULL`). Password fields count:
         * upstream dictates into them too, it only keeps them out of its history.
         */
        val textEditor: Boolean,
    )

    /** Whether the keyboard is on a text field the user can see. */
    fun keyboardOnField(check: FieldCheck): Boolean =
        check.interactive && !check.keyguardLocked && check.keyboardShown && check.inputConnection && check.textEditor

    /**
     * [keyboardOnField]: see [FieldCheck]. [forceNote]: the recording was ended by something other than the
     * user (a call, lost audio focus, the lost microphone, the safety limit), so it is queued whatever is
     * focused (spec, edge cases 1 and 4).
     */
    fun route(mode: CaptureMode, keyboardOnField: Boolean, forceNote: Boolean): StopRoute = when {
        forceNote -> StopRoute.NOTE
        mode == CaptureMode.NOTE -> StopRoute.NOTE
        keyboardOnField -> StopRoute.FIELD
        else -> StopRoute.NOTE
    }

    /** Under one second of audio: no note, a short notice, and the audio is removed (spec, edge case 3). */
    fun isTooShort(pcmBytes: Long): Boolean = pcmBytes < PCM_BYTES_PER_SECOND

    /**
     * Whether a call has started since the recording did. A recording started during a call is not ended
     * by that same call; [callAtStart] and [callNow] say whether the audio mode was a call mode.
     */
    fun isCallInterruption(callAtStart: Boolean, callNow: Boolean): Boolean = callNow && !callAtStart

    /**
     * Whether audio focus changing ends the session's recording as a note (spec, edge case 1). Only a
     * permanent loss does: upstream pauses on it, and a paused background recording would hold the service
     * and the wake lock with nothing to resume it. A transient loss is left to upstream, which ignores it
     * and keeps recording.
     */
    fun endsOnFocusChange(ownsDictation: Boolean, permanentLoss: Boolean): Boolean = ownsDictation && permanentLoss

    /** Whether the safety limit is reached, counted from when the wake lock was taken. */
    fun limitReached(wakeLockAcquiredAtMs: Long?, nowMs: Long): Boolean =
        wakeLockAcquiredAtMs != null && nowMs - wakeLockAcquiredAtMs >= RECORDING_LIMIT_MS

    /** One recording client as `AudioRecordingConfiguration` reports it. */
    data class RecorderClient(val audioSessionId: Int, val silenced: Boolean)

    /**
     * Whether the system silenced this app's own recorder, the one with [ownSessionId]. The callback reports
     * every app's recorders; another app's silenced recorder is none of this recording's business. An
     * unknown session id (0) matches nothing.
     */
    fun ownRecorderSilenced(ownSessionId: Int, clients: List<RecorderClient>): Boolean =
        ownSessionId != 0 && clients.any { it.audioSessionId == ownSessionId && it.silenced }
}

/**
 * The keyboard's launch of the trampoline that the trampoline has not handled yet. A second tap inside
 * [CaptureRules.KEYBOARD_DEBOUNCE_MS] of it is swallowed; once the trampoline has run, whatever it decided,
 * the next tap is a new request, so a retry after a refused start is not swallowed.
 */
class KeyboardLaunch {
    /** The `elapsedRealtime` of the launch still on its way, or null. */
    @Volatile var pendingAtMs: Long? = null
        private set

    fun launched(nowMs: Long) {
        pendingAtMs = nowMs
    }

    fun handled() {
        pendingAtMs = null
    }
}
