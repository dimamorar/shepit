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
import android.util.Log
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The two widget sizes, one provider each, so the launcher's picker offers them separately (mockup 04): the 2×1
 * capsule and the 2×2 card. Both draw through [CaptureWidgets]; a tap opens the capture trampoline.
 */
abstract class CaptureWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        // After a reboot, an app update or a new widget. Drawn at once, inside the broadcast's time; this also
        // marks the widgets placed, which starts the observer's work.
        val pending = goAsync()
        CaptureWidgets.scope.launch {
            try {
                withTimeoutOrNull(DRAW_TIMEOUT_MS) { CaptureWidgets.redrawNow(context) }
            } catch (e: Exception) {
                Log.w(TAG, "Cannot draw the widgets", e)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetSettings.get(context).remove(appWidgetIds)
        CaptureWidgets.requestUpdate(context)
    }

    override fun onEnabled(context: Context) {
        CaptureWidgets.requestUpdate(context)
    }

    override fun onDisabled(context: Context) {
        CaptureWidgets.requestUpdate(context)
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        WidgetSettings.get(context).move(oldWidgetIds, newWidgetIds)
    }

    private companion object {
        const val TAG = "ShepitWidget"

        /** Well inside the ten seconds a broadcast may take. */
        const val DRAW_TIMEOUT_MS = 8_000L
    }
}

/** The 2×1 capsule. */
class CaptureWidgetCapsuleProvider : CaptureWidgetProvider()

/** The 2×2 card. */
class CaptureWidgetCardProvider : CaptureWidgetProvider()
