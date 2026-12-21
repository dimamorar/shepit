/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.widget

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Each placed widget's editor settings, by widget id, in Shepit's own preferences file: they survive a reboot
 * and an app update, and [remove] drops them when the widget is removed.
 */
class WidgetSettings private constructor(private val prefs: SharedPreferences) {

    fun of(widgetId: Int): WidgetChoice = WidgetChoice(
        look = WidgetLook.parse(prefs.getString(lookKey(widgetId), null)),
        content = WidgetContent.parse(prefs.getString(contentKey(widgetId), null)),
    )

    fun set(widgetId: Int, choice: WidgetChoice) {
        prefs.edit()
            .putString(lookKey(widgetId), choice.look.name)
            .putString(contentKey(widgetId), choice.content.name)
            .apply()
    }

    fun remove(widgetIds: IntArray) {
        val edit = prefs.edit()
        for (id in widgetIds) edit.remove(lookKey(id)).remove(contentKey(id))
        edit.apply()
    }

    /** After a restore from a backup the launcher gives the widgets new ids; the settings move with them. */
    fun move(oldIds: IntArray, newIds: IntArray) {
        val moved = oldIds.zip(newIds).map { (old, new) -> new to of(old) }
        remove(oldIds)
        for ((id, choice) in moved) set(id, choice)
    }

    /** Emits whenever any widget's settings change. */
    fun observeChanges(): Flow<Unit> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun lookKey(id: Int) = "look_$id"

    private fun contentKey(id: Int) = "content_$id"

    companion object {
        private const val FILE = "shepit_widget"

        @Volatile private var instance: WidgetSettings? = null

        fun get(context: Context): WidgetSettings = instance ?: synchronized(this) {
            instance ?: WidgetSettings(
                context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE),
            ).also { instance = it }
        }
    }
}
