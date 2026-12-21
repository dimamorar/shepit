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
import dev.patrickgold.florisboard.dictate.capture.recording.StagedRecordings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.time.Instant

/**
 * Recordings a dead process left behind (spec, "No audio is lost"), handed to the queue at the next start:
 *
 * - the recording that was running when the process died: upstream's recorder file, if the session marker
 *   says a capture session was running, is moved out of the cache and given the header the recorder never
 *   wrote ([PartialRecording]);
 * - finished recordings that were staged but not yet queued. A temporary copy a crash left behind, and a
 *   recording under a second, are removed instead ([StagedRecordings.recovery]).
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
     * preference read and, only after a process died mid-recording, one rename and one marker write.
     */
    @JvmStatic
    fun claimBeforeCacheWipe(context: Context) {
        val appContext = context.applicationContext
        claimed = runCatching { claimInterrupted(appContext) }
            .onFailure { Log.w(TAG, "Cannot recover an interrupted recording", it) }
            .getOrNull()
    }

    /** Hands every staged recording, the one claimed at this start included, to the queue. Off the main thread. */
    fun onAppStart(context: Context) {
        val appContext = context.applicationContext
        val recovered = claimed
        claimed = null
        scope.launch {
            val staged = CaptureCoordinator.stagingDir(appContext).listFiles().orEmpty().filter { it.isFile }
            for (file in staged) {
                if (!file.name.endsWith(StagedRecordings.TEMP_SUFFIX)) runCatching { repairHeader(file) }
                when (StagedRecordings.recovery(file.name, file.length())) {
                    StagedRecordings.Recovery.DELETE -> {
                        Log.i(TAG, "Removing a staged file that is no recording: ${file.name}")
                        file.delete()
                    }
                    StagedRecordings.Recovery.QUEUE -> {
                        val capturedAt = recovered?.takeIf { it.first == file }?.second
                            ?: Instant.ofEpochMilli(file.lastModified())
                        CaptureCoordinator.enqueueStaged(appContext, file, capturedAt)
                    }
                }
            }
        }
    }

    /**
     * Moves the recording of a session that was running when the process died into the staging folder.
     *
     * The marker is cleared only once the recording is safe in the staging folder, or once it is clear that
     * there is nothing of the session's to save. A process that dies in between finds the marker again at
     * its next start: the recorder file is then either still in the cache (claimed again) or already staged
     * (queued by [onAppStart]).
     */
    private fun claimInterrupted(appContext: Context): Pair<File, Instant>? {
        val settings = CaptureSettings.get(appContext)
        val marker = settings.sessionMarker ?: return null
        val file = File(appContext.cacheDir, CaptureCoordinator.RECORDER_FILE_NAME)
        if (!file.isFile ||
            !PartialRecording.isLeftOver(marker.startedAtWallMillis, file.length(), file.lastModified())
        ) {
            settings.sessionMarker = null
            return null
        }
        val staged = CaptureCoordinator.stage(appContext, file)
        if (staged == null) {
            // Kept, so the next start tries again if the file survives; upstream's cache wipe that follows
            // this call is out of reach here.
            Log.e(TAG, "Cannot move an interrupted recording out of the cache; the session marker is kept")
            return null
        }
        settings.sessionMarker = null
        Log.i(TAG, "Recovered a recording interrupted by a process death")
        return staged to Instant.ofEpochMilli(marker.startedAtWallMillis)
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
