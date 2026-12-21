/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.core.content.ContextCompat
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode

/**
 * The one start path of the capture service (spec, Module B). Transparent, shown over the lock screen,
 * absent from Recents, kept in no history and in a task of its own.
 *
 * Android lets a microphone foreground service start only while the app is in front: not from a tile's
 * click, and not reliably from a keyboard. This activity is in front for the moment it takes to start the
 * service, then finishes in [onCreate], so it never draws, never keeps focus and leaves nothing behind.
 *
 * Opened with nothing recording, it starts the service in the mode it was given; opened while the service
 * records, it stops and saves the recording (spec, edge case 2). The keyboard opens it today; the tile, the
 * widget and the home screen open it through [pendingIntent].
 */
class CaptureTrampolineActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        // A re-created instance (a configuration change in the instant it exists) is the same request.
        if (savedInstanceState == null) {
            val mode = runCatching { CaptureMode.valueOf(intent?.getStringExtra(EXTRA_MODE) ?: "") }
                .getOrDefault(CaptureMode.FIELD)
            val hasMicrophone = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            CaptureCoordinator.onTrampoline(this, mode, hasMicrophone)
        }
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
    }

    companion object {
        private const val EXTRA_MODE = "dev.patrickgold.florisboard.dictate.capture.extra.MODE"

        /**
         * The intent that starts a recording in [mode], or stops the running one. Add
         * `FLAG_ACTIVITY_NEW_TASK` when starting it from outside an activity.
         */
        fun intent(context: Context, mode: CaptureMode): Intent =
            Intent(context, CaptureTrampolineActivity::class.java)
                .putExtra(EXTRA_MODE, mode.name)
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)

        /**
         * The same as a [PendingIntent], for the tile (`startActivityAndCollapse`), the widget and the home
         * screen. One request code per mode, so the two modes never overwrite each other's extras.
         */
        fun pendingIntent(context: Context, mode: CaptureMode): PendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_BASE + mode.ordinal,
            intent(context, mode).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private const val REQUEST_BASE = 0x5E10
    }
}
