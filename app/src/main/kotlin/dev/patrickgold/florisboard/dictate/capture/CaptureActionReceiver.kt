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

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The notification actions: "Save" and "Cancel" on the recording, "Retry" on the queue. A broadcast rather
 * than an activity, so the actions run on the lock screen without unlocking and leave no window behind.
 * Not exported: only this app's own pending intents reach it.
 */
class CaptureActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action) {
            ACTION_SAVE -> CaptureCoordinator.stop(appContext)
            ACTION_CANCEL -> CaptureCoordinator.cancel(appContext)
            ACTION_RETRY -> {
                val pending = goAsync()
                scope.launch {
                    try {
                        VoiceNotes.retryNow(appContext)
                    } catch (e: Exception) {
                        Log.w(TAG, "Retry from the notification failed", e)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "ShepitCapture"
        const val ACTION_SAVE = "dev.patrickgold.florisboard.dictate.capture.action.SAVE"
        const val ACTION_CANCEL = "dev.patrickgold.florisboard.dictate.capture.action.CANCEL"
        const val ACTION_RETRY = "dev.patrickgold.florisboard.dictate.capture.action.RETRY"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun pendingIntent(context: Context, action: String, requestCode: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                requestCode,
                Intent(context, CaptureActionReceiver::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
