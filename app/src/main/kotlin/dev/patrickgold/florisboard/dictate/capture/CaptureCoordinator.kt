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
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import dev.patrickgold.florisboard.FlorisImeService
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.dictate.DictateController
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureState
import dev.patrickgold.florisboard.dictate.capture.recording.PartialRecording
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * The one recording coordinator of the capture service (spec, Module A).
 *
 * The recording itself is upstream's: the service asks `DictateController` to start an ordinary keyboard
 * dictation and keeps the process allowed to record (a microphone foreground service and a partial wake
 * lock). That is what makes "exactly one recording at a time" hold across the keyboard, the floating button,
 * voice input and the service: there is one recorder, and upstream already refuses a second start. It also
 * keeps the keyboard's own recording bar, timer, pause and cancel working on a background recording, with no
 * change to the keyboard's layout.
 *
 * What this adds is ownership: while [state] is active, upstream's two stops (the hidden keyboard and the
 * screen turning off) leave the recording alone, the recording runs as plain batch (no streaming preview into
 * a field that may belong to another app by now), and its stop is routed: into the focused field through
 * upstream's own transcription, or into the voice-note queue. The hooks upstream calls are in [CaptureHooks].
 */
object CaptureCoordinator {

    private const val TAG = "ShepitCapture"

    /** Finished note recordings wait here, under `filesDir`, between the recorder and the queue. */
    const val STAGING_DIR = "shepit_capture"

    /** Upstream's recorder file in `cacheDir` (`RecordingController.AUDIO_FILE_NAME`). */
    const val RECORDER_FILE_NAME = "dictate_audio.wav"

    private val _state = MutableStateFlow<CaptureState>(CaptureState.Idle)

    /** The service's state. `VoiceNoteCaptureService.state` is the same flow. */
    val state: StateFlow<CaptureState> = _state.asStateFlow()

    /** The length of the last recording handed on, for the "transcribing" notice. */
    @Volatile var lastRecordingMs: Long? = null
        private set

    /** Set while the service itself calls upstream's record button, so that call is not redirected again. */
    @Volatile private var serviceDriving = false

    @Volatile private var lastKeyboardLaunchAtMs: Long? = null

    /** The next stop goes to the queue whatever is focused (a call, the lost microphone). */
    @Volatile private var forceNoteOnStop = false

    /** The session has asked upstream to record, so ending it early has upstream's start to cancel. */
    @Volatile private var recordingRequested = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var watchJob: Job? = null
    private var startWatchJob: Job? = null

    private fun now(): Long = SystemClock.elapsedRealtime()

    fun isActive(): Boolean = CaptureRules.isActive(_state.value, now())

    // --- Hooks, through CaptureHooks ----------------------------------------------------------------

    /** Returns true when the tap was taken over: the recording starts through the trampoline instead. */
    internal fun onKeyboardStart(context: Context): Boolean {
        val settings = CaptureSettings.get(context)
        // Read only when the setting is on, so with it off this hook reads nothing of upstream's.
        val instantRecording = settings.backgroundRecording && instantRecordingOn()
        val decision = CaptureRules.onKeyboardStart(
            settingOn = settings.backgroundRecording,
            instantRecordingOn = instantRecording,
            serviceDriving = serviceDriving,
            state = _state.value,
            nowMs = now(),
            lastLaunchAtMs = lastKeyboardLaunchAtMs,
        )
        return when (decision) {
            CaptureRules.KeyboardStart.UPSTREAM -> false
            CaptureRules.KeyboardStart.SWALLOW -> true
            CaptureRules.KeyboardStart.LAUNCH_TRAMPOLINE -> {
                val launched = runCatching {
                    context.startActivity(
                        CaptureTrampolineActivity.intent(context, CaptureMode.FIELD)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }.onFailure { Log.w(TAG, "Cannot open the trampoline; recording as upstream does", it) }.isSuccess
                if (launched) lastKeyboardLaunchAtMs = now()
                launched
            }
        }
    }

    private fun instantRecordingOn(): Boolean {
        val prefs by FlorisPreferenceStore
        return prefs.dictate.instantRecording.get()
    }

    /**
     * Upstream has stopped a recording and is about to transcribe [audioFile] into the field. Returns true
     * when the recording is the service's and goes to the queue instead; upstream then does nothing more
     * with it. False leaves upstream's own path untouched: a recording that is not the service's, a resend,
     * a picked file, or a service recording routed into the focused field.
     */
    internal fun onRecordingFinished(context: Context, audioFile: File): Boolean {
        val session = _state.value as? CaptureState.Recording ?: return false
        // Only a stop: upstream is still in its recording state while it hands the stopped file on. A resend
        // or a picked file comes from another state and is none of the service's business.
        if (DictateController.state.value !is DictateController.UiState.Recording) return false
        val forceNote = forceNoteOnStop
        forceNoteOnStop = false
        lastRecordingMs = session.elapsedMs(now())
        val route = CaptureRules.route(session.mode, keyboardOnField(), forceNote)
        if (route == CaptureRules.StopRoute.FIELD) return false

        val appContext = context.applicationContext
        val staged = stage(appContext, audioFile)
        // Upstream still shows the recording; nothing is captured any more, so this only ends its state. The
        // state watch below sees it and ends the session.
        DictateController.cancelRecording()
        if (staged == null) {
            CaptureNotifications.notSaved(appContext)
            return true
        }
        val pcmBytes = staged.length() - PartialRecording.HEADER_BYTES
        if (CaptureRules.isTooShort(pcmBytes)) {
            staged.delete()
            CaptureNotifications.notSaved(appContext)
            return true
        }
        val capturedAt = Instant.ofEpochMilli(session.startedAtWallMillis)
        ioScope.launch { enqueueStaged(appContext, staged, capturedAt) }
        return true
    }

    /** The keyboard is shown on a text field right now, so a field-mode recording has somewhere to go. */
    private fun keyboardOnField(): Boolean =
        FlorisImeService.windowControllerOrNull()?.isWindowShown?.value == true &&
            FlorisImeService.currentInputConnection() != null

    // --- The trampoline and the service --------------------------------------------------------------

    /**
     * What the trampoline does with [mode]; see [CaptureRules.onTrampoline]. Without the microphone
     * permission a start ends in a short notice; asking for it is the first run's job.
     */
    internal fun onTrampoline(context: Context, mode: CaptureMode, hasMicrophone: Boolean) {
        val action = CaptureRules.onTrampoline(_state.value, now(), DictateController.canStartRecording())
        when (action) {
            CaptureRules.TrampolineAction.START -> {
                if (!hasMicrophone) {
                    toast(context, R.string.shepit_capture_notice_no_microphone)
                    return
                }
                _state.value = CaptureState.Starting(mode, now())
                if (!VoiceNoteCaptureService.start(context, mode)) {
                    end(context)
                    toast(context, R.string.shepit_capture_notice_cannot_start)
                }
            }
            CaptureRules.TrampolineAction.STOP -> stop(context)
            CaptureRules.TrampolineAction.IGNORE -> Unit
            CaptureRules.TrampolineAction.BUSY -> toast(context, R.string.shepit_capture_notice_busy)
        }
    }

    /**
     * Called by the service once it is in the foreground: starts upstream's recording as a keyboard
     * dictation. Returns false when upstream refused it (another dictation, no provider key); the session
     * is then over.
     */
    internal fun beginRecording(context: Context): Boolean {
        val appContext = context.applicationContext
        val starting = _state.value as? CaptureState.Starting
            ?: CaptureState.Starting(CaptureMode.FIELD, now()).also { _state.value = it }
        if (!DictateController.canStartRecording()) {
            end(appContext)
            toast(appContext, R.string.shepit_capture_notice_busy)
            return false
        }
        serviceDriving = true
        try {
            DictateController.onMicClick(appContext, DictateController.OutputTarget.IME)
            recordingRequested = true
        } finally {
            serviceDriving = false
        }
        // Upstream refused before launching its start (no key for the provider): it reports that on the
        // keyboard, which may be hidden, so say it here too.
        if (DictateController.canStartRecording() && DictateController.state.value !is DictateController.UiState.Recording) {
            end(appContext)
            toast(appContext, R.string.shepit_capture_notice_cannot_start)
            return false
        }
        watch(appContext, starting.mode)
        return true
    }

    /** Stops the running recording and saves it: into the field or the queue, as [CaptureRules.route] says. */
    fun stop(context: Context, forceNote: Boolean = false) {
        val appContext = context.applicationContext
        when (_state.value) {
            is CaptureState.Recording -> {
                if (DictateController.state.value is DictateController.UiState.Recording) {
                    forceNoteOnStop = forceNote
                    // Upstream's own stop: the record button's tap while recording.
                    DictateController.onMicClick(appContext, DictateController.OutputTarget.IME)
                } else {
                    end(appContext)
                }
            }
            // Nothing captured yet: there is nothing to save.
            is CaptureState.Starting -> cancel(appContext)
            CaptureState.Idle -> Unit
        }
    }

    /** Stops the running recording and throws it away. */
    fun cancel(context: Context) {
        if (_state.value == CaptureState.Idle) return
        // Only what this session started: before it asked upstream to record there is nothing to cancel.
        if (recordingRequested) DictateController.cancelRecording()
        end(context.applicationContext)
    }

    /**
     * Follows upstream's dictation state while the session lasts: the recorder running turns the session
     * into [CaptureState.Recording]; anything that ends upstream's recording (a stop, a cancel, a failure)
     * ends the session.
     */
    private fun watch(appContext: Context, mode: CaptureMode) {
        watchJob?.cancel()
        watchJob = scope.launch {
            DictateController.state.collect { ui ->
                val current = _state.value
                if (ui is DictateController.UiState.Recording) {
                    if (current is CaptureState.Idle) return@collect
                    val wall = (current as? CaptureState.Recording)?.startedAtWallMillis
                        ?: (System.currentTimeMillis() - (now() - ui.startedAtMs) - ui.accumulatedMs)
                    if (current is CaptureState.Starting) {
                        CaptureSettings.get(appContext).sessionMarker = CaptureSettings.SessionMarker(wall, mode)
                    }
                    _state.value = CaptureState.Recording(mode, ui.startedAtMs, ui.accumulatedMs, ui.paused, wall)
                } else if (current is CaptureState.Recording) {
                    end(appContext)
                }
            }
        }
        // A start that never reaches a running recorder (the microphone failed, the start was cancelled)
        // ends the session instead of leaving it starting.
        startWatchJob?.cancel()
        startWatchJob = scope.launch {
            while (true) {
                delay(250L)
                val current = _state.value as? CaptureState.Starting ?: break
                val gaveUp = DictateController.canStartRecording() &&
                    DictateController.state.value !is DictateController.UiState.Recording
                if (gaveUp || CaptureRules.startExpired(current, now())) {
                    if (!gaveUp) DictateController.cancelRecording()
                    end(appContext)
                    toast(appContext, R.string.shepit_capture_notice_cannot_start)
                    break
                }
            }
        }
    }

    /** Ends the session; the service sees [state] turn idle and leaves the foreground. */
    private fun end(appContext: Context) {
        forceNoteOnStop = false
        recordingRequested = false
        _state.value = CaptureState.Idle
        CaptureSettings.get(appContext).sessionMarker = null
        startWatchJob?.cancel()
        startWatchJob = null
        val job = watchJob
        watchJob = null
        job?.cancel()
    }

    // --- Handing a recording to the queue ------------------------------------------------------------

    fun stagingDir(context: Context): File = File(context.applicationContext.filesDir, STAGING_DIR)

    /**
     * Moves the finished recording out of upstream's cache file, which the next recording overwrites, into
     * the staging folder. A rename; a copy only when the two are on different storage.
     */
    private fun stage(appContext: Context, audioFile: File): File? = runCatching {
        val dir = stagingDir(appContext).apply { mkdirs() }
        val target = File(dir, "${UUID.randomUUID()}.wav")
        if (!audioFile.renameTo(target)) {
            audioFile.copyTo(target, overwrite = true)
            audioFile.delete()
        }
        target.takeIf { it.isFile && it.length() > 0L }
    }.onFailure { Log.w(TAG, "Cannot keep the finished recording", it) }.getOrNull()

    /** Hands a staged recording to the queue, which removes it from the staging folder. */
    internal suspend fun enqueueStaged(appContext: Context, staged: File, capturedAt: Instant) {
        try {
            VoiceNotes.enqueueRecording(appContext, staged, capturedAt)
        } catch (e: Exception) {
            // The file stays staged; the next app start hands it to the queue (CaptureRecovery).
            Log.w(TAG, "Cannot queue the recording; it is kept for the next start", e)
        }
    }

    private fun toast(context: Context, text: Int) {
        val appContext = context.applicationContext
        scope.launch { Toast.makeText(appContext, text, Toast.LENGTH_SHORT).show() }
    }

    /** The service could not enter the foreground: the session ends with a short notice. */
    internal fun startRefused(context: Context) {
        cancel(context)
        toast(context, R.string.shepit_capture_notice_cannot_start)
    }

    /** Used by the service when it has to end a recording itself; see [stop]. */
    internal fun finishForService(context: Context) = stop(context, forceNote = true)
}
