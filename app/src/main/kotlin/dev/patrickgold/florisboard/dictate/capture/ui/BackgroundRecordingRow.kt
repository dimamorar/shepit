/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.core.content.ContextCompat
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.dictate.capture.CaptureSettings
import dev.patrickgold.jetpref.datastore.model.collectAsState as collectPrefAsState

/**
 * The "Background recording" switch: off by default; on, the keyboard's record button starts the capture
 * service, and the recording goes on with the keyboard hidden or the screen off.
 *
 * Standalone, so it can sit in any settings screen: today in upstream's dictation recording settings, later
 * in the launch card of the Voice notes section. Turning it on asks for the notification permission, which
 * the "Save" and "Cancel" actions on the lock screen need; the recording works without it.
 */
@Composable
fun BackgroundRecordingRow(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = remember(context) { CaptureSettings.get(context) }
    val enabled by remember(settings) { settings.observeBackgroundRecording() }
        .collectAsState(initial = settings.backgroundRecording)
    val prefs by FlorisPreferenceStore
    val pushToTalk by prefs.dictate.pushToTalk.collectPrefAsState()
    val instantRecording by prefs.dictate.instantRecording.collectPrefAsState()
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun toggle(on: Boolean) {
        settings.backgroundRecording = on
        if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    ListItem(
        modifier = modifier.toggleable(value = enabled, role = Role.Switch, onValueChange = ::toggle),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            Icon(painter = painterResource(R.drawable.shepit_lucide_lock), contentDescription = null)
        },
        headlineContent = { Text(stringResource(R.string.shepit_capture_setting_title)) },
        supportingContent = {
            Column {
                Text(stringResource(R.string.shepit_capture_setting_summary))
                // Both keep upstream's own recording; see CaptureRules.onKeyboardStart.
                if (enabled && (pushToTalk || instantRecording)) {
                    Text(stringResource(R.string.shepit_capture_setting_limits))
                }
            }
        },
        trailingContent = { Switch(checked = enabled, onCheckedChange = null) },
    )
}
