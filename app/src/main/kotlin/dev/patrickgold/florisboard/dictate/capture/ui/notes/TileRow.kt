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

import android.Manifest
import android.app.StatusBarManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.capture.CaptureSettings
import dev.patrickgold.florisboard.dictate.capture.tile.DictateCaptureTileService
import dev.patrickgold.florisboard.dictate.capture.tile.TileRowModel
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTone
import org.florisboard.lib.compose.stringRes

/**
 * "Tile in the shade" in the launch card (mockup 03 · 1, `shepit-cf8.3`): "Add" opens the system dialog that
 * adds the tile (API 33 and later); below that the subtitle says how to add it by hand. "Added" shows only
 * when the system has told the app so ([CaptureSettings.tileAdded]).
 *
 * Without the microphone permission the row asks for it, the way upstream's setup and floating-button screens
 * do (`ActivityResultContracts.RequestPermission` for `RECORD_AUDIO`): a tile tap that needs it lands here.
 */
@Composable
internal fun TileRow() {
    val context = LocalContext.current
    val settings = remember(context) { CaptureSettings.get(context) }
    val tileAdded by remember(settings) { settings.observeTileAdded() }.collectAsState(initial = settings.tileAdded)
    var hasMicrophone by remember { mutableStateOf(hasMicrophone(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        // The permission can change in the system settings while the screen is away.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) hasMicrophone = hasMicrophone(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val requestMicrophone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicrophone = granted
    }
    val addFailed = stringRes(R.string.shepit_tile_add_failed)

    val model = TileRowModel.of(
        hasMicrophone = hasMicrophone,
        tileAdded = tileAdded,
        canRequestAdd = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
    )
    val onAction: (() -> Unit)? = when (model.action) {
        TileRowModel.Action.ALLOW_MICROPHONE -> { { requestMicrophone.launch(Manifest.permission.RECORD_AUDIO) } }
        TileRowModel.Action.ADD -> {
            {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    requestAddTile(context, settings) { Toast.makeText(context, addFailed, Toast.LENGTH_SHORT).show() }
                }
            }
        }
        TileRowModel.Action.ADDED, TileRowModel.Action.NONE -> null
    }
    NotesRow(
        icon = NotesIcon.PANEL_TOP,
        tone = if (model.needsAction) ShepitTone.NEEDS_ACTION else ShepitTone.NEUTRAL,
        title = stringRes(R.string.shepit_tile_row_title),
        subtitle = stringRes(
            when (model.subtitle) {
                TileRowModel.Subtitle.LOCK_SCREEN -> R.string.shepit_tile_row_subtitle
                TileRowModel.Subtitle.MICROPHONE -> R.string.shepit_tile_row_microphone
                TileRowModel.Subtitle.HOW_TO_ADD -> R.string.shepit_tile_row_hint
            },
        ),
        onClick = onAction,
    ) {
        when (model.action) {
            TileRowModel.Action.ALLOW_MICROPHONE ->
                NotesButton(text = stringRes(R.string.shepit_tile_row_allow), onClick = { onAction?.invoke() }, small = true, ink = true)
            TileRowModel.Action.ADD ->
                NotesButton(text = stringRes(R.string.shepit_tile_row_add), onClick = { onAction?.invoke() }, small = true)
            TileRowModel.Action.ADDED -> NotesOkChip(stringRes(R.string.shepit_tile_row_added))
            TileRowModel.Action.NONE -> Unit
        }
    }
}

private fun hasMicrophone(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** The system dialog that offers to add the tile. The app must be in front, which it is on this screen. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun requestAddTile(context: Context, settings: CaptureSettings, onError: () -> Unit) {
    val statusBar = context.getSystemService(StatusBarManager::class.java)
    if (statusBar == null) {
        onError()
        return
    }
    runCatching {
        statusBar.requestAddTileService(
            DictateCaptureTileService.component(context),
            context.getString(R.string.floris_app_name),
            Icon.createWithResource(context, R.drawable.shepit_mark_mono),
            ContextCompat.getMainExecutor(context),
        ) { result ->
            when (result) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED,
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED,
                -> settings.tileAdded = true
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> Unit
                // Errors are 1000 and up; anything else below (a dismissed dialog on newer releases) is no error.
                else -> if (result >= TILE_ADD_REQUEST_ERROR_FIRST) onError()
            }
        }
    }.onFailure { onError() }
}

private const val TILE_ADD_REQUEST_ERROR_FIRST = 1000
