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

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import dev.patrickgold.florisboard.FlorisImeService
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.dictate.DictateController
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureNotices
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureState
import dev.patrickgold.florisboard.dictate.capture.recording.ForegroundStart
import dev.patrickgold.florisboard.dictate.capture.recording.KeyboardLaunch
import dev.patrickgold.florisboard.dictate.capture.recording.PartialRecording
import dev.patrickgold.florisboard.dictate.capture.recording.StagedRecordings
import dev.patrickgold.florisboard.editorInstance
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
import java.io.FileOutputStream
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executors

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

    private val _foregroundStart = MutableStateFlow(ForegroundStart.NONE)

    /** Where the service's start into the foreground stands; the trampoline stays in front until it is decided. */
    val foregroundStart: StateFlow<ForegroundStart> = _foregroundStart.asStateFlow()

    /** The length of the last recording handed on, for the "transcribing" notice. */
    @Volatile var lastRecordingMs: Long? = null
        private set

    /** Set while the service itself calls upstream's record button, so that call is not redirected again. */
    @Volatile private var serviceDriving = false

    private val keyboardLaunch = KeyboardLaunch()

    /** The next stop goes to the queue whatever is focused (a call, lost focus, the lost microphone). */
    @Volatile private var forceNoteOnStop = false

    /** The next stop is the safety limit's: it says so in a notice. */
    @Volatile private var limitOnStop = false

    /** The session has asked upstream to record, so ending it early has upstream's start to cancel. */
    @Volatile private var recordingRequested = false

    /** Upstream's recorder opened the microphone during this session; see [CaptureHooks.recorderOpened]. */
    @Volatile private var recorderOpened = false

    /** The audio session of the recorder upstream opened for this session; 0 when unknown. */
    @Volatile var recorderSessionId: Int = 0
        private set

    /** The session ended with a notice on the recording card that outlives the service. */
    @Volatile private var cardStays = false

    /** Whether the service leaves the card in place when it leaves the foreground. Reading it clears it. */
    internal fun takeCardStays(): Boolean = cardStays.also { cardStays = false }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Writes the session marker off the main thread, in the order the writes were asked for, so "session
     * ended" can never land before the "session started" it follows. Each write is still a `commit`.
     */
    private val markerWriter = Executors.newSingleThreadExecutor { Thread(it, "ShepitCaptureMarker") }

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
            lastLaunchAtMs = keyboardLaunch.pendingAtMs,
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
                if (launched) keyboardLaunch.launched(now())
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
     * when the recording is the session's and goes to the queue instead; upstream then does nothing more
     * with it. False leaves upstream's own path untouched: a recording that is not the session's, a resend,
     * a picked file, or a session recording routed into the focused field.
     *
     * The session is over either way once its recording is handed on, so it ends here, in every state it can
     * be in: a stop that comes while the session still says [CaptureState.Starting] (upstream already records,
     * the session has not seen it yet) is routed by the session's mode like any other.
     */
    internal fun onRecordingFinished(context: Context, audioFile: File): Boolean {
        val mode = CaptureRules.sessionMode(_state.value, now()) ?: return false
        // Only a stop: upstream is still in its recording state while it hands the stopped file on. A resend
        // or a picked file comes from another state and is none of the service's business.
        val upstream = DictateController.state.value as? DictateController.UiState.Recording ?: return false
        val appContext = context.applicationContext
        val session = _state.value
        val forceNote = forceNoteOnStop
        val limit = limitOnStop
        val nowMs = now()
        val elapsedMs = if (upstream.paused) {
            upstream.accumulatedMs
        } else {
            upstream.accumulatedMs + (nowMs - upstream.startedAtMs).coerceAtLeast(0L)
        }
        lastRecordingMs = elapsedMs
        val wallStart = (session as? CaptureState.Recording)?.startedAtWallMillis
            ?: (System.currentTimeMillis() - elapsedMs)
        // The field is read only when it could matter, so a note never depends on the keyboard's state.
        val onField = mode == CaptureMode.FIELD && !forceNote && keyboardOnField(appContext)
        val route = CaptureRules.route(mode, onField, forceNote)
        if (route == CaptureRules.StopRoute.FIELD) {
            // Upstream takes it from here, exactly as for its own keyboard recording.
            end(appContext)
            return false
        }

        val staged = stage(appContext, audioFile)
        val keep = staged != null && !CaptureRules.isTooShort(staged.length() - PartialRecording.HEADER_BYTES)
        // Upstream still shows the recording; nothing is captured any more, so this only ends its state.
        DictateController.cancelRecording()
        // The card says what comes next before the session ends, so nothing posted after the end is overwritten.
        CaptureNotifications.post(
            appContext,
            if (keep) CaptureNotices.handedOver(elapsedMs) else CaptureNotices.notSaved(),
        )
        cardStays = true
        end(appContext)
        if (staged == null || !keep) {
            staged?.delete()
            CaptureStatusNotifier.notSaved()
            return true
        }
        if (limit) CaptureNotifications.limitReached(appContext)
        ioScope.launch { enqueueStaged(appContext, staged, Instant.ofEpochMilli(wallStart)) }
        return true
    }

    /**
     * The keyboard is on a text field the user can see right now: the screen is on, the device is unlocked,
     * and the keyboard is shown with a text editor. See [CaptureRules.keyboardOnField].
     */
    private fun keyboardOnField(appContext: Context): Boolean {
        val check = CaptureRules.FieldCheck(
            interactive = appContext.getSystemService(PowerManager::class.java)?.isInteractive == true,
            keyguardLocked = appContext.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked ?: true,
            keyboardShown = FlorisImeService.windowControllerOrNull()?.isWindowShown?.value == true,
            inputConnection = FlorisImeService.currentInputConnection() != null,
            textEditor = runCatching { appContext.editorInstance().value.activeInfo.isRichInputEditor }
                .getOrDefault(false),
        )
        return CaptureRules.keyboardOnField(check)
    }

    /** Upstream's recorder opened the microphone; see [CaptureHooks.recorderOpened]. */
    internal fun onRecorderOpened(audioSessionId: Int) {
        if (!isActive()) return
        recorderOpened = true
        recorderSessionId = audioSessionId
    }

    /**
     * Audio focus is lost for good while the session records (spec, edge case 1): the recording ends as a
     * note through the service's finish path. Posted, so upstream's focus callback returns first.
     */
    internal fun onFocusLost(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            Log.i(TAG, "Audio focus lost: saving the recording")
            finishForService(appContext)
        }
    }

    // --- The trampoline and the service --------------------------------------------------------------

    /** What the trampoline does after [onTrampoline]. */
    internal sealed interface TrampolineOutcome {
        /** A start is on its way: stay in front until [foregroundStart] is decided. */
        data object Wait : TrampolineOutcome

        /** Handled (stopped, refused, ignored): finish now. */
        data object Done : TrampolineOutcome

        /** The start needs [needs] first: ask to unlock and open the Voice notes section. */
        data class Setup(val needs: Set<CaptureRules.SetupNeed>) : TrampolineOutcome
    }

    /**
     * What the trampoline does with [mode]; see [CaptureRules.onTrampoline] and [CaptureRules.setupNeeds].
     * A [CaptureMode.FIELD] start without the microphone permission ends in a short notice, as before; a
     * [CaptureMode.NOTE] start without it, or without a notes folder, is sent to setup instead.
     */
    internal fun onTrampoline(
        context: Context,
        mode: CaptureMode,
        hasMicrophone: Boolean,
        folderChosen: Boolean,
    ): TrampolineOutcome {
        // Whatever happens now, the keyboard's tap that opened the trampoline has been handled.
        keyboardLaunch.handled()
        val setup = CaptureRules.setupNeeds(mode, hasMicrophone, folderChosen)
        val action = CaptureRules.onTrampoline(_state.value, now(), DictateController.canStartRecording(), setup)
        when (action) {
            CaptureRules.TrampolineAction.START -> {
                if (!hasMicrophone) {
                    toast(context, R.string.shepit_capture_notice_no_microphone)
                    return TrampolineOutcome.Done
                }
                recorderOpened = false
                recorderSessionId = 0
                cardStays = false
                _state.value = CaptureState.Starting(mode, now())
                _foregroundStart.value = ForegroundStart.PENDING
                if (!VoiceNoteCaptureService.start(context, mode)) {
                    end(context.applicationContext)
                    toast(context, R.string.shepit_capture_notice_cannot_start)
                    return TrampolineOutcome.Done
                }
                return TrampolineOutcome.Wait
            }
            CaptureRules.TrampolineAction.SETUP -> return TrampolineOutcome.Setup(setup)
            CaptureRules.TrampolineAction.STOP -> stop(context)
            CaptureRules.TrampolineAction.IGNORE -> Unit
            CaptureRules.TrampolineAction.BUSY -> toast(context, R.string.shepit_capture_notice_busy)
        }
        return TrampolineOutcome.Done
    }

    /** The service is in the foreground with the microphone type. */
    internal fun onForeground() {
        if (_foregroundStart.value == ForegroundStart.PENDING) _foregroundStart.value = ForegroundStart.FOREGROUND
    }

    /**
     * Called by the service when a start request reaches it, before it enters the foreground; see
     * [CaptureRules.onServiceStart]. A start that expired on the way is ended here, with a short notice; a
     * start that was cancelled is already over and stays so, silently.
     */
    internal fun onServiceStart(context: Context): CaptureRules.ServiceStart {
        val decision = CaptureRules.onServiceStart(_state.value, now())
        if (decision == CaptureRules.ServiceStart.EXPIRED) {
            end(context.applicationContext)
            toast(context, R.string.shepit_capture_notice_cannot_start)
        }
        return decision
    }

    /**
     * Called by the service once it is in the foreground: starts upstream's recording as a keyboard
     * dictation. Returns false when no start is pending any more (it was cancelled or ended while the service
     * was on its way: nothing is recorded), or when upstream refused it (another dictation, no provider key);
     * the session is then over.
     */
    internal fun beginRecording(context: Context): Boolean {
        val appContext = context.applicationContext
        val starting = (_state.value as? CaptureState.Starting)
            ?.takeIf { CaptureRules.onServiceStart(it, now()) == CaptureRules.ServiceStart.BEGIN }
            ?: return false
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

    /**
     * Stops the session's recording and saves it: into the field or the queue, as [CaptureRules.route]
     * says. A session that is still starting with nothing captured yet is cancelled: there is nothing to save.
     */
    fun stop(context: Context, forceNote: Boolean = false) = stopSession(context, forceNote, limit = false)

    private fun stopSession(context: Context, forceNote: Boolean, limit: Boolean) {
        val appContext = context.applicationContext
        val session = _state.value
        if (session == CaptureState.Idle) return
        if (DictateController.state.value is DictateController.UiState.Recording) {
            forceNoteOnStop = forceNote
            limitOnStop = limit
            // Upstream's own stop: the record button's tap while recording. Its transcribe() hands the file
            // to onRecordingFinished, whatever state the session is in.
            DictateController.onMicClick(appContext, DictateController.OutputTarget.IME)
        } else if (session is CaptureState.Recording) {
            end(appContext)
        } else {
            cancel(appContext)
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
                    if (current is CaptureState.Starting) writeMarker(appContext, CaptureSettings.SessionMarker(wall, mode))
                    _state.value = CaptureState.Recording(mode, ui.startedAtMs, ui.accumulatedMs, ui.paused, wall)
                } else if (current is CaptureState.Recording) {
                    end(appContext)
                }
            }
        }
        // Until upstream has left its start phase: a start that never reaches a running recorder (the
        // microphone failed, the start was cancelled) ends the session instead of leaving it starting.
        startWatchJob?.cancel()
        startWatchJob = scope.launch {
            while (true) {
                delay(START_POLL_MS)
                val current = _state.value as? CaptureState.Starting ?: break
                val canStart = DictateController.canStartRecording()
                val check = CaptureRules.checkStart(
                    upstreamRecording = DictateController.state.value is DictateController.UiState.Recording,
                    upstreamCanStart = canStart,
                    recorderOpened = recorderOpened,
                    expired = CaptureRules.startExpired(current, now()),
                )
                when (check) {
                    CaptureRules.StartCheck.WAIT -> continue
                    // The state watch above takes the session from here.
                    CaptureRules.StartCheck.RECORDING -> break
                    CaptureRules.StartCheck.ENDED -> {
                        end(appContext)
                        break
                    }
                    CaptureRules.StartCheck.GAVE_UP, CaptureRules.StartCheck.EXPIRED -> {
                        if (!canStart) DictateController.cancelRecording()
                        end(appContext)
                        toast(appContext, R.string.shepit_capture_notice_cannot_start)
                        break
                    }
                }
            }
        }
    }

    /** Ends the session; the service sees [state] turn idle and leaves the foreground. */
    private fun end(appContext: Context) {
        forceNoteOnStop = false
        limitOnStop = false
        recordingRequested = false
        recorderOpened = false
        recorderSessionId = 0
        _state.value = CaptureState.Idle
        _foregroundStart.value = ForegroundStart.NONE
        writeMarker(appContext, null)
        startWatchJob?.cancel()
        startWatchJob = null
        val job = watchJob
        watchJob = null
        job?.cancel()
    }

    private fun writeMarker(appContext: Context, marker: CaptureSettings.SessionMarker?) {
        val settings = CaptureSettings.get(appContext)
        markerWriter.execute {
            runCatching { settings.sessionMarker = marker }
                .onFailure { Log.w(TAG, "Cannot write the session marker", it) }
        }
    }

    // --- Handing a recording to the queue ------------------------------------------------------------

    fun stagingDir(context: Context): File = File(context.applicationContext.filesDir, STAGING_DIR)

    /**
     * Moves the finished recording out of upstream's cache file, which the next recording overwrites, into
     * the staging folder. A rename, which is atomic; a copy only when the two are on different storage,
     * through a [StagedRecordings.TEMP_SUFFIX] file that is renamed once it is complete and removed if the
     * copy fails, so the folder never holds a short recording that looks finished.
     */
    internal fun stage(appContext: Context, audioFile: File): File? = runCatching {
        val dir = stagingDir(appContext).apply { mkdirs() }
        val target = File(dir, "${UUID.randomUUID()}.wav")
        if (!audioFile.renameTo(target)) {
            val temp = File(dir, target.name + StagedRecordings.TEMP_SUFFIX)
            try {
                audioFile.inputStream().use { input ->
                    FileOutputStream(temp).use { out ->
                        input.copyTo(out)
                        out.flush()
                        out.fd.sync()
                    }
                }
                check(temp.renameTo(target)) { "Cannot finish staging the recording" }
            } catch (e: Throwable) {
                temp.delete()
                throw e
            }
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
        if (_foregroundStart.value == ForegroundStart.PENDING) _foregroundStart.value = ForegroundStart.REFUSED
        cancel(context)
        toast(context, R.string.shepit_capture_notice_cannot_start)
    }

    /**
     * Used by the service when something other than the user ends the recording (a call, lost focus, the
     * microphone taken away, the service taken down): the recording is saved as a note whatever is focused.
     */
    internal fun finishForService(context: Context) = stopSession(context, forceNote = true, limit = false)

    /** The safety limit: saved as a note, with a notice that it was capped (spec, edge case 4). */
    internal fun finishAtLimit(context: Context) = stopSession(context, forceNote = true, limit = true)

    private const val START_POLL_MS = 250L
}
