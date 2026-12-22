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

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureNotices
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureState
import dev.patrickgold.florisboard.dictate.capture.recording.NoticeSpec
import dev.patrickgold.florisboard.dictate.capture.recording.ShepitStatusMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The capture service (spec, Module A): a foreground service of type `microphone` with a partial wake lock,
 * so a recording survives a hidden keyboard, an app switch, the lock screen and the screen turning off.
 *
 * It is started only by [CaptureTrampolineActivity], which stays in front until this service reports that
 * it is in the foreground ([CaptureCoordinator.onForeground]) or was refused; that is what lets a microphone
 * foreground service start on Android 14 and later. It calls `startForeground` first thing in
 * [onStartCommand], then asks [CaptureCoordinator] to start the recording, and leaves the foreground as soon
 * as the coordinator's state turns idle.
 *
 * Besides keeping the process allowed to record, it ends a recording that something else ended for the
 * user (spec, edge cases 1 and 4): a call starting, the microphone taken away, and the safety limit just
 * before the wake lock times out. Each of those saves what was captured as a note. Lost audio focus is
 * reported by upstream's focus listener through [CaptureHooks.onAudioFocusChange].
 */
class VoiceNoteCaptureService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null
    /** When [wakeLock] was taken; the safety limit counts from here. */
    private var wakeLockAcquiredAtMs: Long? = null
    private var inForeground = false
    private var stateJob: Job? = null
    private var guardJob: Job? = null
    private var recordingCallback: AudioManager.AudioRecordingCallback? = null
    private var lastNotice: NoticeSpec? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_START) {
            // Restarted without a request (the process came back), or a request this service does not take.
            if (!CaptureCoordinator.isActive()) leave()
            return START_NOT_STICKY
        }
        val mode = runCatching { CaptureMode.valueOf(intent.getStringExtra(EXTRA_MODE) ?: "") }
            .getOrDefault(CaptureMode.FIELD)
        if (stateJob == null && CaptureCoordinator.onServiceStart(this) != CaptureRules.ServiceStart.BEGIN) {
            // A late start: the user cancelled it, or it ended, while this service was on its way. The
            // platform still wants startForeground after startForegroundService; then out, with nothing recorded.
            meetStartContract(mode)
            leave()
            return START_NOT_STICKY
        }
        if (!promote(mode)) {
            CaptureCoordinator.startRefused(this)
            leave()
            return START_NOT_STICKY
        }
        CaptureCoordinator.onForeground()
        acquireWakeLock()
        if (stateJob == null) {
            if (!CaptureCoordinator.beginRecording(this)) {
                leave()
                return START_NOT_STICKY
            }
            follow()
        }
        return START_NOT_STICKY
    }

    /**
     * Enters the foreground with the recording notification. On failure (no microphone permission, or the
     * platform refusing the start) the contract of `startForegroundService` is still met with a short
     * service on Android 14 and later, so the system does not take the app down for it; the caller then
     * leaves at once.
     */
    private fun promote(mode: CaptureMode): Boolean {
        val notice = startingNotice(mode)
        val notification = CaptureNotifications.build(this, notice)
        return try {
            ServiceCompat.startForeground(this, CaptureNotifications.ID_RECORDING, notification, microphoneType())
            inForeground = true
            lastNotice = notice
            true
        } catch (e: Exception) {
            // SecurityException (no while-in-use access to the microphone) or
            // ForegroundServiceStartNotAllowedException. Never a crash: a notice and out.
            Log.w(TAG, "Cannot enter the foreground for recording", e)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                runCatching {
                    startForeground(
                        CaptureNotifications.ID_RECORDING,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE,
                    )
                    inForeground = true
                }
            }
            false
        }
    }

    private fun startingNotice(mode: CaptureMode): NoticeSpec = CaptureNotices.recording(
        ShepitStatusMapper.map(
            capture = CaptureState.Starting(mode, SystemClock.elapsedRealtime()),
            queue = emptyList(),
            networkAvailable = true,
            folderAvailable = true,
            lastSaved = null,
            nowMs = SystemClock.elapsedRealtime(),
        ),
    )

    /**
     * Enters the foreground without the microphone, only because `startForegroundService` requires it; the
     * caller leaves at once, which removes the notification. A short service on Android 14 and later, where
     * the microphone type would be checked against a trampoline that is gone; earlier versions check nothing.
     */
    private fun meetStartContract(mode: CaptureMode) {
        val notification = CaptureNotifications.build(this, startingNotice(mode))
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(CaptureNotifications.ID_RECORDING, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
            } else {
                startForeground(CaptureNotifications.ID_RECORDING, notification)
            }
            inForeground = true
        }.onFailure { Log.w(TAG, "Cannot meet the foreground contract of a late start", it) }
    }

    private fun microphoneType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val power = getSystemService(PowerManager::class.java) ?: return
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
            setReferenceCounted(false)
            acquire(CaptureRules.WAKE_LOCK_TIMEOUT_MS)
        }
        wakeLockAcquiredAtMs = SystemClock.elapsedRealtime()
    }

    private fun releaseWakeLock() {
        val lock = wakeLock ?: return
        wakeLock = null
        wakeLockAcquiredAtMs = null
        try {
            if (lock.isHeld) lock.release()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Wake lock already released", e)
        }
    }

    /** Follows the coordinator: updates the notification, guards the recording, leaves when it ends. */
    private fun follow() {
        stateJob = scope.launch {
            CaptureCoordinator.state.collect { state ->
                if (state == CaptureState.Idle) {
                    leave()
                } else {
                    updateNotification(state)
                    if (state is CaptureState.Recording) guard()
                }
            }
        }
    }

    private fun updateNotification(state: CaptureState) {
        val now = SystemClock.elapsedRealtime()
        val notice = CaptureNotices.recording(
            ShepitStatusMapper.map(state, emptyList(), true, true, null, now),
        )
        if (notice == lastNotice) return
        lastNotice = notice
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val notification: Notification = CaptureNotifications.build(this, notice)
        runCatching { manager.notify(CaptureNotifications.ID_RECORDING, notification) }
    }

    /**
     * Ends the recording, saving it as a note, when a call starts, when the microphone is taken away, or at
     * the safety limit. Started once the recorder runs.
     */
    private fun guard() {
        if (guardJob != null) return
        val audio = getSystemService(AudioManager::class.java)
        val callAtStart = audio?.let { isCallMode(it.mode) } ?: false
        guardJob = scope.launch {
            while (isActive) {
                delay(GUARD_TICK_MS)
                if (CaptureCoordinator.state.value !is CaptureState.Recording) continue
                val callNow = audio?.let { isCallMode(it.mode) } ?: false
                if (CaptureRules.isCallInterruption(callAtStart, callNow)) {
                    Log.i(TAG, "A call started: saving the recording")
                    CaptureCoordinator.finishForService(this@VoiceNoteCaptureService)
                    break
                }
                if (CaptureRules.limitReached(wakeLockAcquiredAtMs, SystemClock.elapsedRealtime())) {
                    Log.i(TAG, "Safety limit reached: saving the recording")
                    CaptureCoordinator.finishAtLimit(this@VoiceNoteCaptureService)
                    break
                }
            }
        }
        if (audio != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) watchSilencing(audio)
    }

    /**
     * The system silenced this app's recorder (another app or a call took the microphone): save what was
     * captured. The callback reports every app's recorders, so only the audio session upstream's recorder
     * opened for this session counts ([CaptureCoordinator.recorderSessionId]); with that unknown nothing does.
     */
    private fun watchSilencing(audio: AudioManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || recordingCallback != null) return
        val callback = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                if (CaptureCoordinator.state.value !is CaptureState.Recording) return
                val clients = configs.map { CaptureRules.RecorderClient(it.clientAudioSessionId, it.isClientSilenced) }
                if (CaptureRules.ownRecorderSilenced(CaptureCoordinator.recorderSessionId, clients)) {
                    Log.i(TAG, "The microphone was taken away: saving the recording")
                    CaptureCoordinator.finishForService(this@VoiceNoteCaptureService)
                }
            }
        }
        runCatching {
            audio.registerAudioRecordingCallback(callback, Handler(Looper.getMainLooper()))
            recordingCallback = callback
        }
    }

    private fun isCallMode(mode: Int): Boolean =
        mode == AudioManager.MODE_RINGTONE ||
            mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && mode == AudioManager.MODE_CALL_SCREENING)

    /** Leaves the foreground, lets the wake lock go and stops. Safe to call more than once. */
    private fun leave() {
        try {
            guardJob?.cancel()
            guardJob = null
            stateJob?.cancel()
            stateJob = null
            unwatchSilencing()
        } finally {
            releaseWakeLock()
            if (inForeground) {
                // A recording handed on leaves its card behind, already saying what comes next, so the card
                // changes in place instead of disappearing and coming back as another notification.
                val how = if (CaptureCoordinator.takeCardStays()) {
                    ServiceCompat.STOP_FOREGROUND_DETACH
                } else {
                    ServiceCompat.STOP_FOREGROUND_REMOVE
                }
                runCatching { ServiceCompat.stopForeground(this, how) }
                inForeground = false
                CaptureStatusNotifier.onCardReleased()
            }
            lastNotice = null
            stopSelf()
        }
    }

    private fun unwatchSilencing() {
        val callback = recordingCallback ?: return
        recordingCallback = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { getSystemService(AudioManager::class.java)?.unregisterAudioRecordingCallback(callback) }
        }
    }

    override fun onDestroy() {
        try {
            // Taken down while a recording runs (the system stopped the service): without the foreground
            // service the microphone would go silent, so the recording is saved now.
            if (CaptureCoordinator.isActive()) CaptureCoordinator.finishForService(this)
            unwatchSilencing()
        } finally {
            releaseWakeLock()
            scope.cancel()
            super.onDestroy()
        }
    }

    companion object {
        private const val TAG = "ShepitCapture"
        private const val WAKE_LOCK_TAG = "Shepit:capture"
        private const val GUARD_TICK_MS = 1_000L
        private const val ACTION_START = "dev.patrickgold.florisboard.dictate.capture.action.START"
        private const val EXTRA_MODE = "mode"

        /** The service's state, for any surface: the keyboard, the tile, the widget, the home screen. */
        val state: StateFlow<CaptureState>
            get() = CaptureCoordinator.state

        /**
         * Starts the service in [mode]. Only [CaptureTrampolineActivity] calls this, while it is in front.
         * Returns false when the platform refused the start.
         */
        internal fun start(context: Context, mode: CaptureMode): Boolean = try {
            val intent = Intent(context, VoiceNoteCaptureService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_MODE, mode.name)
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (e: Exception) {
            // ForegroundServiceStartNotAllowedException, or an IllegalStateException from an older platform.
            Log.w(TAG, "Cannot start the capture service", e)
            false
        }
    }
}
