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
import android.util.Log
import dev.patrickgold.florisboard.dictate.audio.AudioWav
import dev.patrickgold.florisboard.dictate.capture.recording.PartialRecording
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.time.Instant
import java.util.UUID

/**
 * Recordings a dead process left behind (spec, "No audio is lost"), handed to the queue at the next start:
 *
 * - the recording that was running when the process died: upstream's recorder file, if the session marker
 *   says a capture session was running, is moved out of the cache and given the header the recorder never
 *   wrote ([PartialRecording]);
 * - finished recordings that were staged but not yet queued.
 *
 * Upstream's `FlorisApplication.init()` empties the cache directory at every process start, so the
 * interrupted recording is claimed by [claimBeforeCacheWipe], its first line; the rest runs from
 * [VoiceNotes.onAppStart] at the end of it.
 */
internal object CaptureRecovery {

    private const val TAG = "ShepitCapture"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The recording claimed by [claimBeforeCacheWipe], and when it was started. */
    @Volatile private var claimed: Pair<File, Instant>? = null

    /**
     * The first line of `FlorisApplication.init()`, before it empties the cache. Synchronous and cheap: one
     * preference read and, only after a process died mid-recording, one rename.
     */
    @JvmStatic
    fun claimBeforeCacheWipe(context: Context) {
        val appContext = context.applicationContext
        claimed = runCatching { claimInterrupted(appContext) }
            .onFailure { Log.w(TAG, "Cannot recover an interrupted recording", it) }
            .getOrNull()
    }

    /** Hands every staged recording, the one claimed at this start included, to the queue. */
    fun onAppStart(context: Context) {
        val appContext = context.applicationContext
        val recovered = claimed
        claimed = null
        scope.launch {
            val staged = CaptureCoordinator.stagingDir(appContext).listFiles().orEmpty().filter { it.isFile }
            for (file in staged) {
                runCatching { repairHeader(file) }
                if (file.length() <= PartialRecording.HEADER_BYTES) {
                    file.delete()
                    continue
                }
                val capturedAt = recovered?.takeIf { it.first == file }?.second
                    ?: Instant.ofEpochMilli(file.lastModified())
                CaptureCoordinator.enqueueStaged(appContext, file, capturedAt)
            }
        }
    }

    /** Moves the recording of a session that was running when the process died into the staging folder. */
    private fun claimInterrupted(appContext: Context): Pair<File, Instant>? {
        val settings = CaptureSettings.get(appContext)
        val marker = settings.sessionMarker ?: return null
        settings.sessionMarker = null
        val file = File(appContext.cacheDir, CaptureCoordinator.RECORDER_FILE_NAME)
        if (!file.isFile) return null
        if (!PartialRecording.isLeftOver(marker.startedAtWallMillis, file.length(), file.lastModified())) return null
        val dir = CaptureCoordinator.stagingDir(appContext).apply { mkdirs() }
        val target = File(dir, "${UUID.randomUUID()}.wav")
        if (!file.renameTo(target)) return null
        Log.i(TAG, "Recovered a recording interrupted by a process death")
        return target to Instant.ofEpochMilli(marker.startedAtWallMillis)
    }

    /** Writes the header upstream's recorder had no time to write, from the file's own length. */
    private fun repairHeader(file: File) {
        RandomAccessFile(file, "rw").use { raf ->
            val first = ByteArray(4)
            val read = raf.read(first)
            if (read == 4 && !PartialRecording.needsHeader(first)) return
            val data = PartialRecording.dataLength(raf.length()) ?: return
            raf.seek(0L)
            raf.write(AudioWav.header(SAMPLE_RATE, CHANNELS, BITS_PER_SAMPLE, data))
        }
    }

    // Upstream's RecordingController format.
    private const val SAMPLE_RATE = 16_000
    private const val CHANNELS = 1
    private const val BITS_PER_SAMPLE = 16
}
