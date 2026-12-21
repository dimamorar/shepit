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
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules
import dev.patrickgold.florisboard.dictate.capture.widget.CaptureWidgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The one start path of the capture service (spec, Module B). Transparent, shown over the lock screen,
 * absent from Recents, kept in no history and in a task of its own.
 *
 * Android lets a microphone foreground service start only while the app is in front: not from a tile's
 * click, and not reliably from a keyboard, and on Android 14 and later the check happens when the service
 * calls `startForeground`, not when it is asked to start. So this activity stays in front, transparent, until
 * the service reports that it is in the foreground or was refused ([CaptureCoordinator.foregroundStart]), at
 * most [CaptureRules.TRAMPOLINE_WAIT_MS], and only then finishes. It draws nothing and leaves nothing behind.
 *
 * A re-created instance (a configuration change while it waits) does not ask again: it waits for the same
 * start. An instance destroyed early (the user leaves, `noHistory`) stops waiting; the start goes on, and a
 * refused one ends with a short notice.
 *
 * Opened with nothing recording, it starts the service in the mode it was given; opened while the service
 * records, it stops and saves the recording (spec, edge case 2). A [CaptureMode.NOTE] start without the
 * microphone permission or a notes folder starts nothing: it asks to unlock and opens the Voice notes section
 * ([CaptureRules.setupNeeds]). The keyboard opens it with [intent]; the tile, the widget and the home screen
 * through [pendingIntent].
 */
class CaptureTrampolineActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        // A re-created instance is the same request: it only waits for the start the first one asked for,
        // which has already been decided if nothing is pending.
        val outcome = if (savedInstanceState == null) {
            val mode = runCatching { CaptureMode.valueOf(intent?.getStringExtra(EXTRA_MODE) ?: "") }
                .getOrDefault(CaptureMode.FIELD)
            val hasMicrophone = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            // Saved at all, not reachable now: see CaptureRules.setupNeeds. One read of a small preferences file.
            val folderChosen = VoiceNotes.settings(this).notesFolder != null
            CaptureCoordinator.onTrampoline(this, mode, hasMicrophone, folderChosen)
        } else {
            CaptureCoordinator.TrampolineOutcome.Wait
        }
        when (outcome) {
            CaptureCoordinator.TrampolineOutcome.Done -> close()
            is CaptureCoordinator.TrampolineOutcome.Setup -> {
                // The widgets may still offer to record: the permission can be taken away with no app screen
                // in front, and nothing else would tell them.
                CaptureWidgets.requestUpdate(this)
                openSetup(outcome.needs)
            }
            CaptureCoordinator.TrampolineOutcome.Wait -> scope.launch {
                withTimeoutOrNull(CaptureRules.TRAMPOLINE_WAIT_MS) {
                    CaptureCoordinator.foregroundStart.first { CaptureRules.trampolineMayFinish(it) }
                }
                close()
            }
        }
    }

    /**
     * A start that needs setup (spec, Module B): says what is missing, asks to unlock if the phone is locked,
     * and opens the Voice notes section, where the folder is chosen and the microphone allowed. Cancelling the
     * unlock just closes; nothing was started.
     */
    private fun openSetup(needs: Set<CaptureRules.SetupNeed>) {
        val notice = if (CaptureRules.SetupNeed.FOLDER in needs) {
            R.string.shepit_tile_setup_folder
        } else {
            R.string.shepit_tile_setup_microphone
        }
        Toast.makeText(applicationContext, notice, Toast.LENGTH_SHORT).show()
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isKeyguardLocked) {
            openSettings()
            return
        }
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = openSettings()

                override fun onDismissCancelled() = close()

                override fun onDismissError() = close()
            },
        )
    }

    private fun openSettings() {
        runCatching { startActivity(CaptureLinks.folderSettings(this)) }
        close()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun close() {
        if (isFinishing) return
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
