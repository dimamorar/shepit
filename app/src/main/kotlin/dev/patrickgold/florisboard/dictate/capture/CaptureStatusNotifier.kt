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
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteItem
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureNotices
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureState
import dev.patrickgold.florisboard.dictate.capture.recording.NoticeSpec
import dev.patrickgold.florisboard.dictate.capture.recording.QueueEvent
import dev.patrickgold.florisboard.dictate.capture.recording.QueueEvents
import dev.patrickgold.florisboard.dictate.capture.recording.SavedNote
import dev.patrickgold.florisboard.dictate.capture.recording.ShepitStatus
import dev.patrickgold.florisboard.dictate.capture.recording.ShepitStatusMapper
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Publishes [status], the one [ShepitStatus] every surface shows, and keeps the queue's notifications in
 * step with it: transcribing and then "saved" or "not saved" in the recording's own card, updated in place;
 * waiting for the network in a quiet one; folder unavailable in its own (so it sounds once when it appears).
 *
 * Started once per process from [VoiceNotes.onAppStart]. The start only launches a coroutine: the queue's
 * database, the folder grant (a binder call) and the network are all read off the main thread. With an
 * empty queue and nothing recording it posts nothing. One bad emission is logged and skipped, and a flow
 * that fails is collected again after a pause, so the status never goes stale for the rest of the process.
 */
object CaptureStatusNotifier {

    private const val TAG = "ShepitCapture"
    private const val RESTART_DELAY_MS = 5_000L

    private val _status = MutableStateFlow(ShepitStatus(ShepitState.READY))

    /** Where Shepit is now; see [ShepitStatusMapper]. Ready until the first status is computed. */
    val status: StateFlow<ShepitStatus> = _status.asStateFlow()

    private val _computed = MutableStateFlow<ShepitStatus?>(null)

    /**
     * [status] without its initial value: emits only once the queue, the capture state, the network and the
     * folder have been read. A surface drawn in a fresh process (after a reboot, an app update, an alarm) uses
     * it, so it never shows "ready" for a moment while recordings wait.
     */
    val computed: Flow<ShepitStatus> = _computed.filterNotNull()

    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Bumped to re-evaluate the status when time alone changes it: "saved" running out. */
    private val tick = MutableStateFlow(0)

    // Kept across restarts of the collection, so a restart neither repeats a "saved" notice nor re-posts
    // a status notice that is already showing.
    private var knownDone: Set<Long>? = null
    private var lastSaved: SavedNote? = null
    private var lastStatusSpec: NoticeSpec? = null

    /** The `elapsedRealtime` a recording last ended with nothing to save. */
    @Volatile private var notSavedAtMs: Long? = null

    /** The capture service has left the card: the notice that belongs there is posted again. */
    private val cardReleased = AtomicBoolean(false)

    /** A recording ended with nothing to save: under a second, or it could not be kept. */
    fun notSaved() {
        notSavedAtMs = SystemClock.elapsedRealtime()
        tick.update { it + 1 }
        tickAfter(CaptureNotices.RESULT_TIMEOUT_MS)
    }

    /**
     * Called when the capture service has left the foreground. Leaving can remove or overwrite what was posted
     * on the card since the recording ended (an older recording still being transcribed), so it is posted again.
     */
    fun onCardReleased() {
        cardReleased.set(true)
        tick.update { it + 1 }
    }

    private fun tickAfter(delayMs: Long) {
        scope.launch {
            delay(delayMs)
            tick.update { it + 1 }
        }
    }

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        scope.launch {
            while (isActive) {
                try {
                    collectStatus(appContext)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "The status of voice notes stopped updating; starting it again", e)
                }
                delay(RESTART_DELAY_MS)
            }
        }
    }

    private suspend fun collectStatus(appContext: Context) {
        val settings = VoiceNotes.settings(appContext)
        combine(
            VoiceNotes.observeQueue(appContext),
            CaptureCoordinator.state,
            networkAvailable(appContext).distinctUntilChanged(),
            settings.observeFolder(),
            tick,
        ) { queue, capture, network, _, _ ->
            Snapshot(queue, capture, network, runCatching { settings.hasFolderAccess() }.getOrDefault(true))
        }.collect { snap ->
            try {
                onSnapshot(appContext, snap)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Skipping a status update that failed", e)
            }
        }
    }

    private fun onSnapshot(appContext: Context, snap: Snapshot) {
        val diff = QueueEvents.diff(knownDone, snap.queue)
        knownDone = diff.knownDone
        for (event in diff.events) {
            when (event) {
                is QueueEvent.Saved -> {
                    lastSaved = SavedNote(event.fileName, SystemClock.elapsedRealtime())
                    tickAfter(ShepitStatusMapper.SAVED_SHOWN_MS)
                }
                QueueEvent.NothingSaid -> notSaved()
            }
        }
        val status = ShepitStatusMapper.map(
            capture = snap.capture,
            queue = snap.queue,
            networkAvailable = snap.network,
            folderAvailable = snap.folder,
            lastSaved = lastSaved,
            nowMs = SystemClock.elapsedRealtime(),
        )
        _status.value = status
        _computed.value = status
        if (status.state == ShepitState.RECORDING) {
            for (event in diff.events) {
                val notice = when (event) {
                    is QueueEvent.Saved -> CaptureNotices.saved(event.fileName)
                    QueueEvent.NothingSaid -> CaptureNotices.notSaved()
                }
                CaptureNotifications.postBesideCard(appContext, notice)
            }
        }
        val notSavedRecently = notSavedAtMs?.let {
            SystemClock.elapsedRealtime() - it in 0L until CaptureNotices.RESULT_TIMEOUT_MS
        } ?: false
        val spec = CaptureNotices.status(status, CaptureCoordinator.lastRecordingMs, notSavedRecently)
        val released = cardReleased.getAndSet(false)
        val update = CaptureNotices.statusUpdate(lastStatusSpec, spec)
            ?: spec?.takeIf { released }?.let { CaptureNotices.StatusUpdate(cancel = emptySet(), post = it) }
            ?: return
        lastStatusSpec = spec
        update.cancel.forEach { CaptureNotifications.cancel(appContext, it) }
        update.post?.let { CaptureNotifications.post(appContext, it) }
    }

    private class Snapshot(
        val queue: List<VoiceNoteItem>,
        val capture: CaptureState,
        val network: Boolean,
        val folder: Boolean,
    )

    /** Whether a network with internet access is up, as WorkManager's "connected" constraint sees it. */
    private fun networkAvailable(context: Context): Flow<Boolean> = callbackFlow {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        if (manager == null) {
            trySend(true)
            awaitClose { }
            return@callbackFlow
        }
        fun current(): Boolean = runCatching {
            manager.activeNetwork?.let { manager.getNetworkCapabilities(it) }
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }.getOrDefault(true)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(true)
            }

            override fun onLost(network: Network) {
                trySend(current())
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                trySend(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
            }
        }
        trySend(current())
        val registered = runCatching { manager.registerDefaultNetworkCallback(callback) }.isSuccess
        awaitClose { if (registered) runCatching { manager.unregisterNetworkCallback(callback) } }
    }
}
