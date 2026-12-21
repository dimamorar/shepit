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
import android.util.Log
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.dictate.capture.VoiceNotes
import dev.patrickgold.florisboard.dictate.capture.ui.home.ShepitHomeRoutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.reflect.KClass

/**
 * Where the app starts, and the stored first-run state. Upstream's `FlorisAppActivity` calls [resolve] once
 * the preferences are loaded, before it sets its content, and [startDestination] for its navigation graph;
 * see docs/shepit/upstream.md.
 *
 * The state lives in Shepit's own preferences file, as the progress text of [FirstRunProgress.encode]: no
 * entry means the question was never decided; `finished` is final. [resolve] reads it once per process, off
 * the main thread, and keeps it in memory: composition reads that copy and opens no file. Every move is
 * written at once with `commit`, off the main thread and one write at a time, so the step on screen survives
 * rotation and a process death, and a later move is never overwritten by an earlier one.
 */
object FirstRunGate {

    private const val TAG = "FirstRunGate"
    private const val FILE = "shepit_first_run"
    private const val KEY_PROGRESS = "progress"

    /** One write at a time, in the order they were asked for. */
    private val disk = Dispatchers.IO.limitedParallelism(1)
    private val writes = CoroutineScope(SupervisorJob() + disk)

    /** The progress as [resolve] found it and the moves since; null until [resolve] has run in this process. */
    @Volatile
    private var current: FirstRunProgress? = null

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /**
     * Decides, once per install, whether this app needs the first run, and returns whether the first run is
     * over. Must run before upstream's Android 13 reset in `FlorisAppActivity`, which clears `isImeSetUp`
     * while the notification permission was never answered: read after it, an app that was set up would look
     * new. The reset is skipped once this returns true, so an app that was set up is not sent back to setup.
     * Reads and writes on the disk dispatcher; later calls in the same process answer from memory.
     */
    suspend fun resolve(context: Context): Boolean {
        current?.let { return it.finished }
        val resolved = withContext(disk) {
            current ?: run {
                val prefs = prefs(context)
                val stored = FirstRunProgress.decode(prefs.getString(KEY_PROGRESS, null))
                val decided = FirstRun.resolve(stored) {
                    val floris by FlorisPreferenceStore
                    LegacySetup(
                        imeSetUp = floris.internal.isImeSetUp.get(),
                        folderChosen = VoiceNotes.settings(context).notesFolder != null,
                        providerKeySaved = floris.dictate.providerAccounts.get().accounts.values.any { it.hasKey },
                    )
                }
                // commit, not apply: the decision must be on disk before anything is set up, or a process
                // death in the first step would read a chosen folder as an app that was already set up.
                if (stored == null) prefs.edit().putString(KEY_PROGRESS, decided.encode()).commit()
                decided.also { current = it }
            }
        }
        return resolved.finished
    }

    /** The navigation graph's start: the first run until it is over, then the home screen. Needs [resolve]. */
    fun startDestination(): KClass<*> =
        if (progress().finished) ShepitHomeRoutes.Home::class else FirstRunRoutes.Screen::class

    /** The progress in memory. Needs [resolve], which `FlorisAppActivity` awaits before it sets its content. */
    fun progress(): FirstRunProgress =
        checkNotNull(current) { "FirstRunGate.resolve must finish before the first-run state is read" }

    /** Keeps [progress] in memory and writes it in the background. */
    fun store(context: Context, progress: FirstRunProgress) {
        current = progress
        val appContext = context.applicationContext
        writes.launch { write(appContext) }
    }

    /**
     * Ends the first run: stored as finished, and upstream's `isImeSetUp` set as its own setup sets it when it
     * ends, so upstream's "What's new" and its other checks for a finished setup hold. A write that fails is
     * logged; the first run is over in memory either way.
     */
    suspend fun finish(context: Context, progress: FirstRunProgress) {
        current = progress.copy(at = null, finished = true)
        withContext(disk) { write(context.applicationContext) }
        val floris by FlorisPreferenceStore
        floris.internal.isImeSetUp.set(true)
    }

    /** Writes what is in memory now, so a write that runs late never puts back an older move. */
    private fun write(context: Context) {
        val progress = current ?: return
        try {
            if (!prefs(context).edit().putString(KEY_PROGRESS, progress.encode()).commit()) {
                Log.w(TAG, "The first-run state was not written")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Writing the first-run state failed: ${e.javaClass.simpleName}")
        }
    }
}
