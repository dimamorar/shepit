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
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.DocumentsContract
import android.util.Log
import android.util.SizeF
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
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
 *
 * A state that ends by time alone ("Saved", a start whose microphone never opened) also sets a one-shot,
 * inexact alarm for just after its end ([CaptureWidgetModel.redrawDueAtMs]); it reaches the providers as
 * [ACTION_REDRAW] and redraws from a freshly computed status, so a process killed in that window does not
 * leave the state on the home screen.
 */
object CaptureWidgets {

    private const val TAG = "ShepitWidget"
    private const val RESTART_DELAY_MS = 5_000L
    private const val REQUEST_REDRAW = 0x5E41

    /** The least side of a widget, as `shepit_widget_capsule_info` declares it. */
    private const val LEAST_SIDE_DP = 40f

    /** The alarm's broadcast to the providers: redraw every widget now. */
    const val ACTION_REDRAW = "dev.patrickgold.florisboard.dictate.capture.widget.action.REDRAW"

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
     * Rechecks which widgets are placed and redraws them: after one is added or removed, when the app's
     * screens come back to the front (the microphone permission may have changed in the system settings), and
     * when a tap finds that a start needs setup.
     */
    fun requestUpdate(context: Context) {
        val appContext = context.applicationContext
        start(appContext)
        scope.launch {
            checkPlaced(appContext)
            redraw.value++
        }
    }

    /**
     * Draws every placed widget once, now; the providers call it from `onUpdate` and for [ACTION_REDRAW]. In a
     * fresh process it waits for the status notifier's first computed status rather than drawing its initial
     * "ready", and it starts the notifier and the observer if the process has not yet.
     */
    suspend fun redrawNow(context: Context) {
        val appContext = context.applicationContext
        CaptureStatusNotifier.start(appContext)
        start(appContext)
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
     * a widget that was just placed is drawn. Nothing is emitted before the status notifier has computed its
     * first status ([CaptureStatusNotifier.computed]); the notifier is started if it was not.
     */
    fun inputs(context: Context): Flow<WidgetInputs> {
        val appContext = context.applicationContext
        CaptureStatusNotifier.start(appContext)
        val folders = VoiceNotes.settings(appContext).observeFolder().distinctUntilChanged()
        val lastNote = VoiceNotes.observeRecentNotes(appContext)
            .map { notes -> notes.firstOrNull()?.let { WidgetNote(it.text, it.capturedAtMillis, it.zoneId) } }
            .distinctUntilChanged()
        return combine(CaptureStatusNotifier.computed, folders, lastNote, redraw) { status, folder, note, _ ->
            WidgetInputs(
                status = status,
                folderChosen = folder != null,
                hasMicrophone = hasMicrophone(appContext),
                folderName = folderName(folder),
                lastNote = note,
            )
        }
    }

    /**
     * The views of one widget in one fixed form; [interactive] false for the editor's sample. [asButton]: the
     * capsule as the round button of a single cell; the card has no such form.
     */
    fun views(
        context: Context,
        size: WidgetSize,
        inputs: WidgetInputs,
        choice: WidgetChoice,
        interactive: Boolean,
        asButton: Boolean = false,
    ): RemoteViews {
        val speech = CaptureWidgetModel.speech(inputs)
        return when (size) {
            WidgetSize.CAPSULE -> if (asButton) {
                CaptureWidgetRenderer.button(context, CaptureWidgetModel.button(inputs), speech, choice.look, interactive)
            } else {
                CaptureWidgetRenderer.capsule(context, CaptureWidgetModel.capsule(inputs), speech, choice.look, interactive)
            }
            WidgetSize.CARD ->
                CaptureWidgetRenderer.card(context, CaptureWidgetModel.card(inputs, choice.content), speech, choice.look, interactive)
        }
    }

    /**
     * Whether the placed capsule widget [widgetId] is narrow enough to be the round button, by the width its
     * launcher reported. False for a widget not placed yet, whose width is unknown.
     */
    fun isButton(context: Context, widgetId: Int): Boolean {
        val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return false
        return isButton(manager, widgetId)
    }

    private fun isButton(manager: AppWidgetManager, widgetId: Int): Boolean {
        val width = runCatching { manager.getAppWidgetOptions(widgetId)?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) }
            .getOrNull() ?: 0
        return CaptureWidgetModel.drawsButton(width)
    }

    /**
     * What a placed widget is given. The capsule comes as both of its forms from Android 12 on, and the
     * launcher shows the one that fits the widget's size at the moment, also while it is being resized. Before
     * Android 12 the form follows the width the launcher last reported, and the provider redraws on a resize.
     */
    private fun placedViews(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        size: WidgetSize,
        inputs: WidgetInputs,
        choice: WidgetChoice,
    ): RemoteViews {
        fun form(asButton: Boolean) = views(context, size, inputs, choice, interactive = true, asButton = asButton)
        return when {
            size != WidgetSize.CAPSULE -> form(asButton = false)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                bySize(button = form(asButton = true), capsule = form(asButton = false))
            else -> form(asButton = isButton(manager, id))
        }
    }

    /** The launcher takes the largest layout that fits, so the capsule shows from its least width on. */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun bySize(button: RemoteViews, capsule: RemoteViews): RemoteViews = RemoteViews(
        mapOf(
            SizeF(LEAST_SIDE_DP, LEAST_SIDE_DP) to button,
            SizeF(CaptureWidgetModel.CAPSULE_MIN_WIDTH_DP.toFloat(), LEAST_SIDE_DP) to capsule,
        ),
    )

    /**
     * The size of the placed widget [widgetId], or null when it is not one of Shepit's or cannot be told. The
     * widget's provider comes from `getAppWidgetInfo`; where that has nothing (a binding the launcher has not
     * finished), from the ids each provider holds.
     */
    fun sizeOf(context: Context, widgetId: Int): WidgetSize? {
        val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return null
        val provider = runCatching { manager.getAppWidgetInfo(widgetId)?.provider }.getOrNull()
        return WidgetSize.entries.firstOrNull { component(context, it) == provider }
            ?: WidgetSize.entries.firstOrNull { widgetId in ids(manager, context, it) }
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
                runCatching { manager.updateAppWidget(id, placedViews(appContext, manager, id, size, inputs, settings.of(id))) }
                    .onFailure { Log.w(TAG, "Cannot draw widget $id", it) }
            }
        }
        scheduleRedraw(appContext, CaptureWidgetModel.redrawDueAtMs(inputs, SystemClock.elapsedRealtime()))
    }

    /**
     * Sets the one-shot alarm for a state that ends by time, or cancels it. Inexact and not waking the phone
     * (`ELAPSED_REALTIME`): a widget is seen only on a screen that is on. No exact-alarm permission is needed.
     */
    private fun scheduleRedraw(appContext: Context, dueAtMs: Long?) {
        val alarms = appContext.getSystemService(AlarmManager::class.java) ?: return
        val intent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_REDRAW,
            Intent(appContext, CaptureWidgetCapsuleProvider::class.java).setAction(ACTION_REDRAW),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            if (dueAtMs == null) alarms.cancel(intent) else alarms.set(AlarmManager.ELAPSED_REALTIME, dueAtMs, intent)
        }.onFailure { Log.w(TAG, "Cannot set the widget's redraw alarm", it) }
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
