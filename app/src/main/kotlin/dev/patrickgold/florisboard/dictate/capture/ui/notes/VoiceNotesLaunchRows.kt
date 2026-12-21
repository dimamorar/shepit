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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTone
import org.florisboard.lib.compose.stringRes

/**
 * The rows of the launch card ("how a recording starts"), top to bottom, in the mockup's order: background
 * recording, the tile, the widget, the battery. Each slice adds its row here, with its feature, as one line
 * above the battery row; the card draws the dividers. A row is a composable that draws one [NotesRow].
 */
internal val launchRows: List<@Composable () -> Unit> = listOf<@Composable () -> Unit>(
    { BackgroundRecordingRow() },
    // cf8.3 "Tile in the shade" and cf8.4 "Widget" go here.
    { BatteryRow() },
)

/** Whether the app may work in the background without battery restrictions, and a way to the system screen. */
@Composable
private fun BatteryRow() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var unrestricted by remember { mutableStateOf(VoiceNotesSystem.isBatteryUnrestricted(context)) }
    DisposableEffect(lifecycleOwner) {
        // Coming back from the system screen must show the new state.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) unrestricted = VoiceNotesSystem.isBatteryUnrestricted(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val open = { VoiceNotesSystem.openBatterySettings(context) }
    NotesRow(
        icon = NotesIcon.BATTERY,
        tone = if (unrestricted) ShepitTone.NEUTRAL else ShepitTone.NEEDS_ACTION,
        title = stringRes(R.string.shepit_notes_battery_title),
        subtitle = stringRes(
            if (unrestricted) R.string.shepit_notes_battery_unrestricted else R.string.shepit_notes_battery_restricted,
        ),
        onClick = open,
    ) {
        if (unrestricted) {
            NotesOkChip(stringRes(R.string.shepit_notes_battery_ok))
        } else {
            NotesButton(text = stringRes(R.string.shepit_notes_battery_open), onClick = open, small = true)
        }
    }
}
