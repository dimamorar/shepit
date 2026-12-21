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
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.capture.CaptureSettings
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTone
import org.florisboard.lib.compose.stringRes

/**
 * The "Background recording" switch in the launch card (mockup section 03): off by default; on, the
 * keyboard's record button starts the capture service, and the recording goes on with the keyboard hidden
 * or the screen off (`shepit-cf8.2`).
 *
 * Turned on, the row also says what a background recording leaves out: the live preview and long-form
 * segments (it records as plain batch), and push-to-talk and instant recording, which keep upstream's own
 * recording. Turning it on asks for the notification permission, which the "Save" and "Cancel" actions on
 * the lock screen need; the recording works without it.
 */
@Composable
internal fun BackgroundRecordingRow() {
    val context = LocalContext.current
    val settings = remember(context) { CaptureSettings.get(context) }
    val enabled by remember(settings) { settings.observeBackgroundRecording() }
        .collectAsState(initial = settings.backgroundRecording)
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val toggle = {
        val on = !enabled
        settings.backgroundRecording = on
        if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val summary = stringRes(R.string.shepit_capture_setting_summary)
    val limits = stringRes(R.string.shepit_capture_setting_limits)
    NotesRow(
        icon = NotesIcon.MOON,
        tone = ShepitTone.NEUTRAL,
        title = stringRes(R.string.shepit_capture_setting_title),
        subtitle = if (enabled) "$summary\n$limits" else summary,
        onClick = toggle,
    ) {
        Switch(checked = enabled, onCheckedChange = { toggle() })
    }
}
