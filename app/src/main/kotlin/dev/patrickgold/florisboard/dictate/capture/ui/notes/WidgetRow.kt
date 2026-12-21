/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui.notes

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTone
import dev.patrickgold.florisboard.dictate.capture.widget.CaptureWidgets
import dev.patrickgold.florisboard.dictate.capture.widget.WidgetRowModel
import dev.patrickgold.florisboard.dictate.capture.widget.WidgetSize
import org.florisboard.lib.compose.stringRes

/**
 * "Widget" in the launch card (mockup 03 · 1, `shepit-cf8.4`): "Add" opens the launcher's pin dialog with the
 * 2×1 capsule, the "button on the home screen" the row names; the 2×2 card is in the launcher's picker. "Added"
 * shows while at least one widget of either size is placed. Without a pin dialog the subtitle says how to add
 * the widget by hand.
 *
 * Coming back to the screen also redraws the widgets: the microphone permission, which they show, may have
 * changed in the system settings or in the tile row's request.
 */
@Composable
internal fun WidgetRow() {
    val context = LocalContext.current
    val placed by CaptureWidgets.placed.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) CaptureWidgets.requestUpdate(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val canPin = remember(context) { canPin(context) }
    val addFailed = stringRes(R.string.shepit_widget_add_failed)

    val model = WidgetRowModel.of(placed = placed, canPin = canPin)
    val onAdd = {
        if (!requestPin(context)) Toast.makeText(context, addFailed, Toast.LENGTH_SHORT).show()
    }
    NotesRow(
        icon = NotesIcon.LAYOUT_GRID,
        tone = ShepitTone.NEUTRAL,
        title = stringRes(R.string.shepit_widget_row_title),
        subtitle = stringRes(
            when (model.subtitle) {
                WidgetRowModel.Subtitle.HOME_SCREEN -> R.string.shepit_widget_row_subtitle
                WidgetRowModel.Subtitle.HOW_TO_ADD -> R.string.shepit_widget_row_hint
            },
        ),
        onClick = if (model.action == WidgetRowModel.Action.ADD) onAdd else null,
    ) {
        when (model.action) {
            WidgetRowModel.Action.ADD -> NotesButton(text = stringRes(R.string.shepit_widget_row_add), onClick = onAdd, small = true)
            WidgetRowModel.Action.ADDED -> NotesOkChip(stringRes(R.string.shepit_widget_row_added))
            WidgetRowModel.Action.NONE -> Unit
        }
    }
}

internal fun canPin(context: Context): Boolean =
    runCatching { AppWidgetManager.getInstance(context)?.isRequestPinAppWidgetSupported == true }.getOrDefault(false)

/**
 * The launcher's dialog that places the capsule. The app must be in front, which it is on this screen. Once
 * placed, the system's update broadcast marks the widget placed and draws it.
 */
internal fun requestPin(context: Context): Boolean = runCatching {
    AppWidgetManager.getInstance(context)
        ?.requestPinAppWidget(CaptureWidgets.component(context, WidgetSize.CAPSULE), null, null) == true
}.getOrDefault(false)
