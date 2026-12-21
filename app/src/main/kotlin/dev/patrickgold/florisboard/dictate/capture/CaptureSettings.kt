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
import android.content.SharedPreferences
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * The capture service's settings and its crash marker, in Shepit's own preferences file rather than
 * upstream's `AppPrefs`, so the setting adds no hook to an upstream file.
 *
 * Read synchronously from the keyboard's record button, so the file is opened once and kept.
 */
class CaptureSettings private constructor(private val prefs: SharedPreferences) {

    /** "Background recording": off by default; with it off the keyboard records as upstream does. */
    var backgroundRecording: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND, false)
        set(value) {
            prefs.edit().putBoolean(KEY_BACKGROUND, value).apply()
        }

    fun observeBackgroundRecording(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_BACKGROUND || key == null) trySend(backgroundRecording)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(backgroundRecording)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /**
     * Whether the Quick Settings tile is in the shade, as far as the app can know (`shepit-cf8.3`): set when
     * the system reports the tile added, listening, or already added, cleared when it reports it removed.
     * Android offers no query for it, so after the app's data is cleared it reads false until the tile is
     * next seen by the system.
     */
    var tileAdded: Boolean
        get() = prefs.getBoolean(KEY_TILE_ADDED, false)
        set(value) {
            if (prefs.getBoolean(KEY_TILE_ADDED, false) != value || !prefs.contains(KEY_TILE_ADDED)) {
                prefs.edit().putBoolean(KEY_TILE_ADDED, value).apply()
            }
        }

    fun observeTileAdded(): Flow<Boolean> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_TILE_ADDED || key == null) trySend(tileAdded)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(tileAdded)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /** The running session, written when its recorder runs and removed when it ends. */
    data class SessionMarker(val startedAtWallMillis: Long, val mode: CaptureMode)

    /**
     * Present at a process start only when the previous process died while recording: every ordinary end
     * removes it. Written with `commit`, so a write is on disk once it returns; the coordinator makes its
     * writes on a single background thread, in order, never on the main thread. Read on the main thread
     * once per process start, before upstream's cache wipe, which is one read of an already small file.
     */
    var sessionMarker: SessionMarker?
        get() {
            val started = prefs.getLong(KEY_SESSION_STARTED, 0L).takeIf { it > 0L } ?: return null
            val mode = runCatching { CaptureMode.valueOf(prefs.getString(KEY_SESSION_MODE, null) ?: "") }
                .getOrDefault(CaptureMode.NOTE)
            return SessionMarker(started, mode)
        }
        set(value) {
            val edit = prefs.edit()
            if (value == null) {
                edit.remove(KEY_SESSION_STARTED).remove(KEY_SESSION_MODE)
            } else {
                edit.putLong(KEY_SESSION_STARTED, value.startedAtWallMillis).putString(KEY_SESSION_MODE, value.mode.name)
            }
            edit.commit()
        }

    companion object {
        private const val FILE = "shepit_capture"
        private const val KEY_BACKGROUND = "background_recording"
        private const val KEY_TILE_ADDED = "tile_added"
        private const val KEY_SESSION_STARTED = "session_started_at"
        private const val KEY_SESSION_MODE = "session_mode"

        @Volatile private var instance: CaptureSettings? = null

        fun get(context: Context): CaptureSettings = instance ?: synchronized(this) {
            instance ?: CaptureSettings(
                context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE),
            ).also { instance = it }
        }
    }
}
