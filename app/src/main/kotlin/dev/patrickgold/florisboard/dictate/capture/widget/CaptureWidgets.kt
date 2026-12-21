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

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import dev.patrickgold.florisboard.dictate.capture.CaptureStatusNotifier
import dev.patrickgold.florisboard.dictate.capture.VoiceNotes
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Keeps every placed widget drawn (`shepit-cf8.4`). One process-wide observer, started from
 * [VoiceNotes.onAppStart], redraws the widgets when the shared status, the last note, the folder, a widget's
 * settings or the microphone permission change; the providers redraw them in `onUpdate` (after a reboot, an
 * app update, a new widget). Nothing redraws per second: a recording's time is the system chronometer's.
 *
 * Unlike the tile, which the system binds only while the shade is open, `AppWidgetManager.updateAppWidget`
 * works at any time, so the widget follows the status while the app's process lives. With no widget placed
 * the observer watches nothing.
 */
object CaptureWidgets {

    private const val TAG = "ShepitWidget"
    private const val RESTART_DELAY_MS = 5_000L

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)
    private val drawing = Mutex()

    /** Bumped to redraw when something without a flow of its own changed: the microphone permission. */
    private val redraw = MutableStateFlow(0)

    private val _placed = MutableStateFlow(false)

    /** Whether at least one widget of either size is on a home screen. */
    val placed: StateFlow<Boolean> = _placed.asStateFlow()

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        scope.launch {
            checkPlaced(appContext)
            while (isActive) {
                try {
                    follow(appContext)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "The widgets stopped updating; starting again", e)
                }
                delay(RESTART_DELAY_MS)
            }
        }
    }

    /**
     * Rechecks which widgets are placed and redraws them: after one is added or removed, and when the app is
     * back in front (the microphone permission may have changed in the system settings).
     */
    fun requestUpdate(context: Context) {
        val appContext = context.applicationContext
        start(appContext)
        scope.launch {
            checkPlaced(appContext)
            redraw.value++
        }
    }

    /** Draws every placed widget once, now; the providers call it from `onUpdate`. */
    suspend fun redrawNow(context: Context) {
        val appContext = context.applicationContext
        checkPlaced(appContext)
        if (!_placed.value) return
        draw(appContext, inputs(appContext).first())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun follow(appContext: Context) {
        val settings = WidgetSettings.get(appContext)
        _placed
            .flatMapLatest { placed ->
                if (!placed) {
                    emptyFlow<WidgetInputs>()
                } else {
                    combine(inputs(appContext), settings.observeChanges()) { inputs, _ -> inputs }
                }
            }
            .collectLatest { inputs ->
                try {
                    draw(appContext, inputs)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Skipping a widget update that failed", e)
                }
            }
    }

    /**
     * What every widget is drawn from: the shared status, the folder, the newest note and the microphone
     * permission. The editor's sample uses it too. It emits on every [requestUpdate] as well, equal or not, so
     * a widget that was just placed is drawn.
     */
    fun inputs(context: Context): Flow<WidgetInputs> {
        val appContext = context.applicationContext
        val folders = VoiceNotes.settings(appContext).observeFolder().distinctUntilChanged()
        val lastNote = VoiceNotes.observeRecentNotes(appContext)
            .map { notes -> notes.firstOrNull()?.let { WidgetNote(it.text, it.capturedAtMillis, it.zoneId) } }
            .distinctUntilChanged()
        return combine(CaptureStatusNotifier.status, folders, lastNote, redraw) { status, folder, note, _ ->
            WidgetInputs(
                status = status,
                folderChosen = folder != null,
                hasMicrophone = hasMicrophone(appContext),
                folderName = folderName(folder),
                lastNote = note,
            )
        }
    }

    /** The views of one widget; [interactive] false for the editor's sample. */
    fun views(
        context: Context,
        size: WidgetSize,
        inputs: WidgetInputs,
        choice: WidgetChoice,
        interactive: Boolean,
    ): RemoteViews = when (size) {
        WidgetSize.CAPSULE -> CaptureWidgetRenderer.capsule(context, CaptureWidgetModel.capsule(inputs), choice.look, interactive)
        WidgetSize.CARD -> CaptureWidgetRenderer.card(context, CaptureWidgetModel.card(inputs, choice.content), choice.look, interactive)
    }

    /** The size of the placed widget [widgetId], or null when it is not one of Shepit's. */
    fun sizeOf(context: Context, widgetId: Int): WidgetSize? {
        val provider = runCatching { AppWidgetManager.getInstance(context).getAppWidgetInfo(widgetId)?.provider }.getOrNull()
        return WidgetSize.entries.firstOrNull { component(context, it) == provider }
    }

    fun component(context: Context, size: WidgetSize): ComponentName = ComponentName(
        context,
        when (size) {
            WidgetSize.CAPSULE -> CaptureWidgetCapsuleProvider::class.java
            WidgetSize.CARD -> CaptureWidgetCardProvider::class.java
        },
    )

    private suspend fun draw(appContext: Context, inputs: WidgetInputs) = drawing.withLock {
        val manager = AppWidgetManager.getInstance(appContext) ?: return@withLock
        val settings = WidgetSettings.get(appContext)
        for (size in WidgetSize.entries) {
            for (id in ids(manager, appContext, size)) {
                runCatching { manager.updateAppWidget(id, views(appContext, size, inputs, settings.of(id), interactive = true)) }
                    .onFailure { Log.w(TAG, "Cannot draw widget $id", it) }
            }
        }
    }

    private fun checkPlaced(appContext: Context) {
        val manager = runCatching { AppWidgetManager.getInstance(appContext) }.getOrNull()
        _placed.value = manager != null && WidgetSize.entries.any { ids(manager, appContext, it).isNotEmpty() }
    }

    private fun ids(manager: AppWidgetManager, context: Context, size: WidgetSize): IntArray =
        runCatching { manager.getAppWidgetIds(component(context, size)) }.getOrNull() ?: IntArray(0)

    private fun hasMicrophone(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun folderName(folder: Uri?): String? {
        folder ?: return null
        return CaptureText.folderLabel(runCatching { DocumentsContract.getTreeDocumentId(folder) }.getOrNull())
    }
}
