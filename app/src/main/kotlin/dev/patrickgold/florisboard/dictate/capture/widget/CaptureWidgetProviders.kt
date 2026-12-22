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

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The two widget sizes, one provider each, so the launcher's picker offers them separately (mockup 04): the 2×1
 * capsule, which is the round button in a single cell, and the 2×2 card. Both draw through [CaptureWidgets]; a
 * tap opens the capture trampoline.
 *
 * Every callback works off the main thread inside `goAsync`: the widgets' settings live in a preferences file
 * that the first use reads from disk.
 */
abstract class CaptureWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        // The alarm for a state that ends by time (CaptureWidgets.ACTION_REDRAW): redraw from a fresh status.
        if (intent.action == CaptureWidgets.ACTION_REDRAW) {
            inBackground { CaptureWidgets.redrawNow(context) }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        // After a reboot, an app update or a new widget. Drawn at once, inside the broadcast's time; this also
        // marks the widgets placed, which starts the observer's work.
        inBackground { CaptureWidgets.redrawNow(context) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?,
    ) {
        // A resize. From Android 12 on the launcher holds both forms of the capsule and swaps them itself;
        // before, the form is chosen here from the new width.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) inBackground { CaptureWidgets.redrawNow(context) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        inBackground {
            WidgetSettings.get(context).remove(appWidgetIds)
            CaptureWidgets.requestUpdate(context)
        }
    }

    override fun onEnabled(context: Context) {
        CaptureWidgets.requestUpdate(context)
    }

    override fun onDisabled(context: Context) {
        CaptureWidgets.requestUpdate(context)
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        // The arrays match by position; WidgetRestore.plan says what happens when their lengths differ. The
        // restored widgets are then drawn with their settings.
        if (oldWidgetIds.size != newWidgetIds.size) {
            Log.w(TAG, "Restored ${oldWidgetIds.size} widget ids onto ${newWidgetIds.size}; matching by position")
        }
        inBackground {
            WidgetSettings.get(context).move(oldWidgetIds, newWidgetIds)
            CaptureWidgets.redrawNow(context)
        }
    }

    /** Runs [work] on the widgets' scope while the broadcast is kept alive, at most [WORK_TIMEOUT_MS]. */
    private fun inBackground(work: suspend () -> Unit) {
        val pending = goAsync()
        CaptureWidgets.scope.launch {
            try {
                withTimeoutOrNull(WORK_TIMEOUT_MS) { work() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "A widget update failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "ShepitWidget"

        /** Well inside the ten seconds a broadcast may take. */
        const val WORK_TIMEOUT_MS = 8_000L
    }
}

/** The 2×1 capsule. */
class CaptureWidgetCapsuleProvider : CaptureWidgetProvider()

/** The 2×2 card. */
class CaptureWidgetCardProvider : CaptureWidgetProvider()
