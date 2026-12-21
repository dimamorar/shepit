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
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Publishes [status], the one [ShepitStatus] every surface shows, and keeps the queue's notifications in
 * step with it: transcribing, waiting for the network and folder unavailable in one notification updated in
 * place, and "saved" or "not saved" as notices that remove themselves.
 *
 * Started once per process from [VoiceNotes.onAppStart]. With an empty queue and nothing recording it shows
 * nothing, so it posts nothing unless voice notes are in use.
 */
object CaptureStatusNotifier {

    private const val TAG = "ShepitCapture"

    private val _status = MutableStateFlow(ShepitStatus(ShepitState.READY))

    /** Where Shepit is now; see [ShepitStatusMapper]. */
    val status: StateFlow<ShepitStatus> = _status.asStateFlow()

    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Bumped to re-evaluate the status when time alone changes it: "saved" running out. */
    private val tick = MutableStateFlow(0)

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val settings = VoiceNotes.settings(appContext)
        var knownDone: Set<Long>? = null
        var lastSaved: SavedNote? = null
        var lastStatusSpec: NoticeSpec? = null
        scope.launch {
            try {
                combine(
                    VoiceNotes.observeQueue(appContext),
                    CaptureCoordinator.state,
                    networkAvailable(appContext).distinctUntilChanged(),
                    settings.observeFolder(),
                    tick,
                ) { queue, capture, network, _, _ ->
                    Snapshot(queue, capture, network, settings.hasFolderAccess())
                }.collect { snap ->
                    val diff = QueueEvents.diff(knownDone, snap.queue)
                    knownDone = diff.knownDone
                    for (event in diff.events) {
                        when (event) {
                            is QueueEvent.Saved -> {
                                lastSaved = SavedNote(event.fileName, SystemClock.elapsedRealtime())
                                CaptureNotifications.saved(appContext, event.fileName)
                                scope.launch {
                                    delay(ShepitStatusMapper.SAVED_SHOWN_MS)
                                    tick.value++
                                }
                            }
                            QueueEvent.NothingSaid -> CaptureNotifications.notSaved(appContext)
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
                    val spec = CaptureNotices.status(status, CaptureCoordinator.lastRecordingMs)
                    if (spec != lastStatusSpec) {
                        lastStatusSpec = spec
                        if (spec == null) {
                            CaptureNotifications.cancel(appContext, CaptureNotifications.ID_STATUS)
                        } else {
                            CaptureNotifications.post(appContext, CaptureNotifications.ID_STATUS, spec)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "The status of voice notes stopped updating", e)
                started.set(false)
            }
        }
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
