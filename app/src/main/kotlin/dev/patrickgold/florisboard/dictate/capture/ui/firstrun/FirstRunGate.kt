/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui.firstrun

import android.content.Context
import android.content.SharedPreferences
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.dictate.capture.VoiceNotes
import dev.patrickgold.florisboard.dictate.capture.ui.home.ShepitHomeRoutes
import kotlin.reflect.KClass

/**
 * Where the app starts, and the stored first-run state. Upstream's `FlorisAppActivity` calls [resolve] once
 * the preferences are loaded and [startDestination] for its navigation graph; see docs/shepit/upstream.md.
 *
 * The state lives in Shepit's own preferences file, as the progress text of [FirstRunProgress.encode]: no
 * entry means the question was never decided; `finished` is final. Every move is written at once, so the
 * step on screen survives rotation and a process death.
 */
object FirstRunGate {

    private const val FILE = "shepit_first_run"
    private const val KEY_PROGRESS = "progress"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /**
     * Decides, once per install, whether this app needs the first run, and returns whether the first run is
     * over. Must run before upstream's Android 13 reset in `FlorisAppActivity`, which clears `isImeSetUp`
     * while the notification permission was never answered: read after it, an app that was set up would look
     * new. The reset is skipped once this returns true, so an app that was set up is not sent back to setup.
     */
    fun resolve(context: Context): Boolean {
        val prefs = prefs(context)
        val stored = FirstRunProgress.decode(prefs.getString(KEY_PROGRESS, null))
        if (stored != null) return stored.finished
        val floris by FlorisPreferenceStore
        val legacy = LegacySetup(
            imeSetUp = floris.internal.isImeSetUp.get(),
            folderChosen = VoiceNotes.settings(context).notesFolder != null,
            providerKeySaved = floris.dictate.providerAccounts.get().accounts.values.any { it.hasKey },
        )
        val decided = if (FirstRun.needsFirstRun(stored = null, legacy)) {
            FirstRunProgress()
        } else {
            FirstRunProgress(finished = true)
        }
        // commit, not apply: the decision must be on disk before anything is set up, or a process death
        // in the first step would read a chosen folder as an app that was already set up.
        prefs.edit().putString(KEY_PROGRESS, decided.encode()).commit()
        return decided.finished
    }

    /** The navigation graph's start: the first run until it is over, then the home screen. */
    fun startDestination(context: Context): KClass<*> =
        if (progress(context).finished) ShepitHomeRoutes.Home::class else FirstRunRoutes.Screen::class

    /** The stored progress; the welcome screen when nothing is stored. */
    fun progress(context: Context): FirstRunProgress =
        FirstRunProgress.decode(prefs(context).getString(KEY_PROGRESS, null)) ?: FirstRunProgress()

    /** Stores [progress]. */
    fun store(context: Context, progress: FirstRunProgress) {
        prefs(context).edit().putString(KEY_PROGRESS, progress.encode()).apply()
    }

    /**
     * Ends the first run: stored as finished, and upstream's `isImeSetUp` set as its own setup sets it when it
     * ends, so upstream's "What's new" and its other checks for a finished setup hold.
     */
    suspend fun finish(context: Context, progress: FirstRunProgress) {
        prefs(context).edit().putString(KEY_PROGRESS, progress.copy(at = null, finished = true).encode()).commit()
        val floris by FlorisPreferenceStore
        floris.internal.isImeSetUp.set(true)
    }
}
