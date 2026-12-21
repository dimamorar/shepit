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

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.content.ContextCompat
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.DictateController
import dev.patrickgold.florisboard.dictate.capture.CaptureCoordinator
import dev.patrickgold.florisboard.dictate.capture.CaptureSettings
import dev.patrickgold.florisboard.dictate.capture.CaptureStatusNotifier
import dev.patrickgold.florisboard.dictate.capture.CaptureTrampolineActivity
import dev.patrickgold.florisboard.dictate.capture.VoiceNotes
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The Quick Settings tile (spec, Module B; mockup section 06). A tap opens [CaptureTrampolineActivity] in
 * [CaptureMode.NOTE] through `startActivityAndCollapse`: the trampoline starts the capture service, stops and
 * saves a running recording, or sends the user to setup. The tile itself never starts a service: Android
 * refuses a microphone foreground service started from a tile's click (docs/shepit/research.md).
 *
 * A tap on a locked phone is not wrapped in `unlockAndRun`: the trampoline is shown over the lock screen, so
 * the recording starts without unlocking, and only setup asks to unlock.
 *
 * What the tile shows is [CaptureTileModel.map] of the shared status ([CaptureStatusNotifier.status]). While
 * the shade is open (between [onStartListening] and [onStopListening]) it follows the status, and redraws
 * once a minute while recording. While the shade is closed [CaptureTileUpdater] asks the system to refresh it
 * when the status changes.
 */
class DictateCaptureTileService : TileService() {

    private var scope: CoroutineScope? = null

    /** Bumped to redraw when something outside the shared status changes: the audio mode. */
    private val redraw = MutableStateFlow(0)

    private var modeListener: Any? = null

    override fun onTileAdded() {
        CaptureSettings.get(this).tileAdded = true
    }

    override fun onTileRemoved() {
        CaptureSettings.get(this).tileAdded = false
    }

    override fun onStartListening() {
        // Listening at all means the tile is in the shade.
        CaptureSettings.get(this).tileAdded = true
        scope?.cancel()
        val listening = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = listening
        watchAudioMode()
        val settings = VoiceNotes.settings(this)
        listening.launch {
            combine(
                CaptureStatusNotifier.status,
                DictateController.state,
                settings.observeFolder().map { it != null }.distinctUntilChanged(),
                redraw,
            ) { status, _, folderChosen, _ -> status to folderChosen }
                .collectLatest { (status, folderChosen) ->
                    // collectLatest: a new status cancels the wait for the next minute.
                    while (true) {
                        val now = SystemClock.elapsedRealtime()
                        val inputs = TileInputs(
                            status = status,
                            folderChosen = folderChosen,
                            hasMicrophone = hasMicrophone(),
                            inCall = inCall(),
                            otherDictation = otherDictation(),
                        )
                        render(CaptureTileModel.map(inputs, now))
                        val wait = CaptureTileModel.nextRefreshMs(status, now) ?: break
                        delay(wait)
                    }
                }
        }
    }

    override fun onStopListening() {
        stopFollowing()
    }

    override fun onDestroy() {
        stopFollowing()
        super.onDestroy()
    }

    private fun stopFollowing() {
        unwatchAudioMode()
        scope?.cancel()
        scope = null
    }

    override fun onClick() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(CaptureTrampolineActivity.pendingIntent(this, CaptureMode.NOTE))
            } else {
                openTrampolineBeforeApi34()
            }
        }.onFailure { Log.w(TAG, "Cannot open the trampoline from the tile", it) }
    }

    /** The intent overload is the only one before API 34, and from API 34 it throws; see [onClick]. */
    @Suppress("DEPRECATION")
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openTrampolineBeforeApi34() {
        startActivityAndCollapse(
            CaptureTrampolineActivity.intent(this, CaptureMode.NOTE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun render(model: TileModel) {
        val tile = qsTile ?: return
        val subtitle = subtitleText(model.subtitle)
        tile.state = when (model.state) {
            TileState.INACTIVE -> Tile.STATE_INACTIVE
            TileState.ACTIVE -> Tile.STATE_ACTIVE
            TileState.UNAVAILABLE -> Tile.STATE_UNAVAILABLE
        }
        tile.icon = Icon.createWithResource(
            this,
            when (model.icon) {
                TileIcon.MARK -> R.drawable.shepit_mark_mono
                TileIcon.MARK_RECORDING -> R.drawable.shepit_mark_recording_mono
            },
        )
        tile.label = getString(R.string.app_name)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = subtitle
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) tile.stateDescription = subtitle
        tile.contentDescription = "${getString(R.string.app_name)}, $subtitle"
        tile.updateTile()
    }

    private fun subtitleText(subtitle: TileSubtitle): String = when (subtitle) {
        TileSubtitle.NewNote -> getString(R.string.shepit_tile_new_note)
        is TileSubtitle.Recording -> if (subtitle.minutes < 1) {
            getString(R.string.shepit_tile_recording)
        } else {
            minutes(R.plurals.shepit_tile_recording_minutes, subtitle.minutes)
        }
        is TileSubtitle.Paused -> if (subtitle.minutes < 1) {
            getString(R.string.shepit_tile_paused)
        } else {
            minutes(R.plurals.shepit_tile_paused_minutes, subtitle.minutes)
        }
        TileSubtitle.Transcribing -> getString(R.string.shepit_tile_transcribing)
        TileSubtitle.Saved -> getString(R.string.shepit_tile_saved)
        is TileSubtitle.Queued -> resources.getQuantityString(R.plurals.shepit_tile_queued, subtitle.count, subtitle.count)
        TileSubtitle.FolderNeeded -> getString(R.string.shepit_tile_folder_needed)
        TileSubtitle.MicrophoneNeeded -> getString(R.string.shepit_tile_microphone_needed)
        TileSubtitle.MicrophoneBusy -> getString(R.string.shepit_tile_microphone_busy)
    }

    private fun minutes(plural: Int, minutes: Long): String {
        val count = minutes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return resources.getQuantityString(plural, count, count)
    }

    private fun hasMicrophone(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun inCall(): Boolean {
        val mode = getSystemService(AudioManager::class.java)?.mode ?: return false
        return mode == AudioManager.MODE_RINGTONE ||
            mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && mode == AudioManager.MODE_CALL_SCREENING)
    }

    /** Upstream records a dictation the capture service does not own: the keyboard's own, the floating button. */
    private fun otherDictation(): Boolean =
        !CaptureCoordinator.isActive() && DictateController.state.value is DictateController.UiState.Recording

    /** Redraws when a call starts or ends while the shade is open; the audio mode has a listener from API 31. */
    private fun watchAudioMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || modeListener != null) return
        val audio = getSystemService(AudioManager::class.java) ?: return
        val listener = AudioManager.OnModeChangedListener { redraw.value++ }
        runCatching { audio.addOnModeChangedListener(ContextCompat.getMainExecutor(this), listener) }
            .onSuccess { modeListener = listener }
    }

    private fun unwatchAudioMode() {
        val listener = modeListener ?: return
        modeListener = null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val audio = getSystemService(AudioManager::class.java) ?: return
        runCatching { audio.removeOnModeChangedListener(listener as AudioManager.OnModeChangedListener) }
    }

    companion object {
        private const val TAG = "ShepitTile"

        fun component(context: Context): ComponentName = ComponentName(context, DictateCaptureTileService::class.java)
    }
}

/**
 * Keeps the tile in step while the shade is closed: when the part of the shared status the tile shows
 * changes ([CaptureTileModel.refreshKey]), asks the system to bind the tile and redraw it
 * (`TileService.requestListeningState`). Started once per process with the status itself.
 */
object CaptureTileUpdater {

    private const val TAG = "ShepitTile"

    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val settings = VoiceNotes.settings(appContext)
        scope.launch {
            combine(
                CaptureStatusNotifier.status,
                settings.observeFolder().map { it != null },
            ) { status, folderChosen -> CaptureTileModel.refreshKey(status, folderChosen) }
                .distinctUntilChanged()
                .collect {
                    runCatching {
                        TileService.requestListeningState(appContext, DictateCaptureTileService.component(appContext))
                    }.onFailure { Log.w(TAG, "Cannot ask for a tile refresh", it) }
                }
        }
    }
}
