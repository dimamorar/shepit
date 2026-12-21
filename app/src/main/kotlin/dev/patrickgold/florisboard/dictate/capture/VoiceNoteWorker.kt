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

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.patrickgold.florisboard.dictate.capture.notes.QueuePass

/**
 * Runs the voice-note queue in the background. Scheduled by [VoiceNotes]: a [QueuePass.FULL] run waits
 * for a network connection, a [QueuePass.WRITES] run does not. Retried by WorkManager with exponential
 * backoff while anything is left that a later run may finish.
 */
class VoiceNoteWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val pass = inputData.getString(KEY_PASS)
            ?.let { name -> QueuePass.entries.firstOrNull { it.name == name } }
            ?: QueuePass.FULL
        val result = VoiceNotes.runQueue(applicationContext, pass)
        return if (result.needsRetry) Result.retry() else Result.success()
    }

    companion object {
        /** The [QueuePass] name in the input data. Work saved before the key existed runs as FULL. */
        const val KEY_PASS = "pass"
    }
}
